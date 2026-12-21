package me.aomona.bridge;

import net.dv8tion.jda.api.*;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.requests.GatewayIntent;
import org.slf4j.Logger;
import java.io.IOException;
import java.util.*;
import java.util.function.BiConsumer;

final class Discord extends ListenerAdapter {
    private final String guild, channel, role;
    private final Links links;
    private final BiConsumer<String,String> receive;
    private final Logger log;
    private final JDA bot;
    private volatile boolean registered;

    Discord(Properties config, Links links, BiConsumer<String,String> receive, Logger log) {
        guild = config.getProperty("guild");
        channel = config.getProperty("channel");
        role = config.getProperty("role", "");
        if (!guild.matches("[0-9]{16,20}") || !channel.matches("[0-9]{16,20}")
                || !(role.isEmpty() || role.matches("[0-9]{16,20}"))) throw new IllegalArgumentException();
        this.links = links;
        this.receive = receive;
        this.log = log;
        bot = JDABuilder.createLight(config.getProperty("token"), GatewayIntent.GUILD_MESSAGES,
            GatewayIntent.MESSAGE_CONTENT).addEventListeners(this).build();
    }

    @Override public void onReady(ReadyEvent e) {
        var server = e.getJDA().getGuildById(guild);
        if (server == null || server.getTextChannelById(channel) == null) {
            log.error("Discord guild or text channel unavailable");
            return;
        }
        server.upsertCommand("whitelist", "Minecraftアカウントを登録します")
            .addOption(OptionType.STRING, "code", "Minecraftに表示された5桁のコード", true)
            .queue(ok -> { registered = true; log.info("Discord bridge ready"); },
                   err -> log.error("Could not register /whitelist"));
    }

    boolean ready() { return registered && bot.getStatus() == JDA.Status.CONNECTED; }

    @Override public void onSlashCommandInteraction(SlashCommandInteractionEvent e) {
        if (!e.getName().equals("whitelist") || e.getGuild() == null || !guild.equals(e.getGuild().getId())) return;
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
        if (text.isEmpty() || text.startsWith("/whitelist")) return;
        if (text.codePointCount(0,text.length()) > 500) text = text.substring(0,text.offsetByCodePoints(0,500)) + "…";
        receive.accept(e.getAuthor().getName(), text);
    }

    void send(String text) {
        if (!ready()) return;
        var server = bot.getGuildById(guild);
        var target = server == null ? null : server.getTextChannelById(channel);
        if (target != null) target.sendMessage(text).setAllowedMentions(Collections.emptySet())
            .setSuppressEmbeds(true).queue(ok -> {}, err -> log.warn("Discord relay failed"));
    }

    void close() { bot.shutdownNow(); }
}
