package me.aomona.bridge;

import net.dv8tion.jda.api.*;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;

import org.slf4j.Logger;
import java.io.IOException;
import java.util.*;
import java.nio.file.*;
import java.util.concurrent.*;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import java.util.function.BiConsumer;

public final class Discord extends ListenerAdapter implements Features {
    private String guild, channel, role;
    private Links links;
    private BiConsumer<String,String> receive;
    private Logger log;
    private JDA bot;
    private volatile boolean registered;
    private String adminRole;
    private Console console;
    private Path messageFile;
    private String published, messageId;
    private volatile String players = "**オンライン 0人**";
    private final ScheduledExecutorService roster = Executors.newSingleThreadScheduledExecutor();
    private final ExecutorService commands = Executors.newSingleThreadExecutor();

    private Maintenance maintenance;
    private boolean started;

    @Override public void prepare(Properties config, Links links, BiConsumer<String,String> receive, Path dir,
                                  Logger log, com.velocitypowered.api.proxy.ProxyServer proxy, JDA bot) {
        maintenance = new Maintenance(proxy, dir);
        this.bot = bot;
        adminRole = config.getProperty("adminRole", "");
        console = new Console(config.getProperty("token"));
        messageFile = dir.resolve("players.id");
        guild = config.getProperty("guild");
        channel = config.getProperty("channel");
        role = config.getProperty("role", "");
        if (!guild.matches("[0-9]{16,20}") || !channel.matches("[0-9]{16,20}")
                || !(role.isEmpty() || role.matches("[0-9]{16,20}"))) throw new IllegalArgumentException();
        this.links = links;
        this.receive = receive;
        this.log = log;
    }

    static String formatPlayers(Map<String,List<String>> groups) {
        StringBuilder text = new StringBuilder("**オンライン " +
            groups.values().stream().mapToInt(List::size).sum() + "人**");
        groups.forEach((server, names) -> {
            text.append("\n`").append(server).append("` (").append(names.size()).append(") ");
            names.stream().sorted().forEach(name -> text.append("`").append(name).append("` "));
        });
        return limit(text.toString());
    }

    static String limit(String s) {
        return s.length() <= 1900 ? s : s.substring(0,1899) + "…";
    }

    @Override public void updatePlayers(Map<String,List<String>> groups) {
        players = formatPlayers(groups);
    }

    private void publish() {
        String snapshot = players;
        if (!ready() || snapshot.equals(published)) return;
        var target = bot.getTextChannelById(channel);
        if (target == null) return;
        try {
            if (messageId == null && Files.exists(messageFile)) messageId = Files.readString(messageFile).strip();
            if (messageId == null) {
                messageId = target.sendMessage(snapshot).complete().getId();
                Files.writeString(messageFile, messageId);
            } else {
                target.editMessageById(messageId, snapshot).complete();
            }
            published = snapshot;
        } catch (net.dv8tion.jda.api.exceptions.ErrorResponseException ex) {
            if (ex.getErrorCode() == 10008) {
                messageId = null;
                try { Files.deleteIfExists(messageFile); } catch (IOException ignored) {}
            }
            log.warn("Discord roster update failed: {}", ex.getErrorCode());
        } catch (Exception ex) { log.warn("Discord roster unavailable: {}", ex.getClass().getSimpleName()); }
    }

    static boolean authorized(String required, Collection<String> roles) {
        return required.matches("[0-9]{16,20}") && roles.contains(required);
    }

    private void execute(SlashCommandInteractionEvent e) {
        var member = e.getMember();
        if (member == null || !authorized(adminRole, member.getRoles().stream().map(r -> r.getId()).toList())) {
            e.reply("Adminロールが必要です。").setEphemeral(true).queue();
            return;
        }
        var target = e.getOption("server");
        var input = e.getOption("command");
        if (target == null || input == null || !Console.SERVERS.contains(target.getAsString())) {
            e.reply("サーバーとコマンドを指定してください。").setEphemeral(true).queue();
            return;
        }
        String server = target.getAsString();
        e.deferReply(true).queue(hook -> commands.execute(() -> {
            String response;
            try {
                String line = Console.command(input.getAsString());
                log.info("Discord console user={} server={} command={}", e.getUser().getId(), server, line.split(" ",2)[0]);
                String output = console.run(server, line);
                response = "[" + server + "] " + (output.isBlank() ? "実行完了（出力なし）" :
                    "\n```\n" + limit(output.replace('`','｀')) + "\n```");
            } catch (IllegalArgumentException ex) {
                response = "コマンドは空でない1行、UTF-8で1400バイト以内にしてください。";
            } catch (IOException ex) {
                response = "実行結果を確認できません。再実行前にサーバーログを確認してください。";
            }
            hook.editOriginal(response).setAllowedMentions(Set.of()).queue();
        }));
    }

    @Override public void onReady(ReadyEvent e) {
        activate();
    }

    @Override public synchronized void activate() {
        if (started || bot.getStatus() != JDA.Status.CONNECTED) return;
        started = true;
        var server = bot.getGuildById(guild);
        if (server == null || server.getTextChannelById(channel) == null) {
            log.error("Discord guild or text channel unavailable");
            return;
        }
        roster.scheduleWithFixedDelay(this::publish, 1, 5, TimeUnit.SECONDS);
        server.upsertCommand("players", "各サーバーのプレイヤー一覧を表示します")
            .queue(ok -> {}, err -> log.error("Could not register /players"));
        var servers = new OptionData(OptionType.STRING, "server", "対象サーバー", true);
        Console.SERVERS.forEach(name -> servers.addChoice(name,name));
        server.upsertCommand("mc", "Admin専用 Minecraftコンソール")
            .addOptions(servers).addOption(OptionType.STRING, "command", "実行するコマンド", true)
            .queue(ok -> {}, err -> log.error("Could not register /mc"));
        server.upsertCommand("whitelist", "Minecraftアカウントを登録します")
            .addOption(OptionType.STRING, "code", "Minecraftに表示された5桁のコード", true)
            .queue(ok -> { registered = true; log.info("Discord bridge ready"); },
                   err -> log.error("Could not register /whitelist"));
    }

    @Override public boolean ready() { return registered && bot.getStatus() == JDA.Status.CONNECTED; }

    @Override public void onSlashCommandInteraction(SlashCommandInteractionEvent e) {
        if (e.getGuild() == null || !guild.equals(e.getGuild().getId())) return;
        switch (e.getName()) {
            case "players" -> { e.reply(players).setEphemeral(true).queue(); return; }
            case "mc" -> { execute(e); return; }
            case "whitelist" -> {}
            default -> { return; }
        }
        var member = e.getMember();
        if (member == null || (!role.isEmpty() && member.getRoles().stream().noneMatch(r -> role.equals(r.getId())))) {
            e.reply("登録に必要なロールがありません。").setEphemeral(true).queue();
            return;
        }
        var option = e.getOption("code");
        if (option == null) return;
        e.deferReply(true).queue(hook -> {
            try { hook.editOriginal(links.redeem(e.getUser().getId(), option.getAsString())).queue(); }
            catch (IOException ex) {
                log.error("Could not persist Minecraft link");
                hook.editOriginal("登録を保存できませんでした。管理者に連絡してください。").queue();
            }
        });
    }

    @Override public void onMessageReceived(MessageReceivedEvent e) {
        if (!e.isFromGuild() || !guild.equals(e.getGuild().getId()) || !channel.equals(e.getChannel().getId())
                || e.getAuthor().isBot() || e.isWebhookMessage()) return;
        String text = Bridge.clean(e.getMessage().getContentDisplay());
        if (text.isEmpty() || text.startsWith("/whitelist") || text.startsWith("/mc")) return;
        if (text.codePointCount(0,text.length()) > 500) text = text.substring(0,text.offsetByCodePoints(0,500)) + "…";
        receive.accept(e.getAuthor().getName(), text);
    }

    @Override public void send(String text) {
        if (!ready()) return;
        var server = bot.getGuildById(guild);
        var target = server == null ? null : server.getTextChannelById(channel);
        if (target != null) target.sendMessage(text).setAllowedMentions(Collections.emptySet())
            .setSuppressEmbeds(true).queue(ok -> {}, err -> log.warn("Discord relay failed"));
    }

    @Override public void tick() throws IOException { maintenance.poll(); }
    @Override public void vote(com.velocitypowered.api.proxy.Player p, String nonce) { maintenance.vote(p,nonce); }
    @Override public void leave(UUID id) { maintenance.leave(id); }
    @Override public boolean busy() { return maintenance.busy(); }
    @Override public boolean closing(String server) { return maintenance.closing(server); }
    @Override public void close() { roster.shutdownNow(); commands.shutdown(); }
}
