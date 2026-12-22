package me.aomona.bridge;

import com.google.inject.Inject;
import com.velocitypowered.api.command.SimpleCommand;
import com.velocitypowered.api.event.*;
import com.velocitypowered.api.event.connection.LoginEvent;
import com.velocitypowered.api.event.player.PlayerChatEvent;
import com.velocitypowered.api.event.proxy.*;
import com.velocitypowered.api.plugin.annotation.DataDirectory;
import com.velocitypowered.api.proxy.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.slf4j.Logger;
import java.nio.file.*;
import java.time.Clock;
import java.util.concurrent.TimeUnit;
import net.dv8tion.jda.api.*;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.hooks.EventListener;
import com.velocitypowered.api.event.player.ServerPreConnectEvent;
import java.util.*;
import com.velocitypowered.api.event.player.ServerPostConnectEvent;
import com.velocitypowered.api.event.connection.DisconnectEvent;

public final class Bridge {
    public static final Component RESTART = Component.text("サーバーを再起動しています。\nしばらくしてから、もう一度接続してください。", NamedTextColor.YELLOW);
    private final ProxyServer proxy;
    private final Logger log;
    private final Path dir;
    private volatile Links links;
    private volatile Features discord;
    private final Properties settings = new Properties();
    private JDA bot;
    private String activeHash;
    private long nextError;

    @Inject public Bridge(ProxyServer proxy, Logger log, @DataDirectory Path dir) {
        this.proxy = proxy;
        this.log = log;
        this.dir = dir;
    }

    static String destination(String alias, boolean lobby) {
        return switch (alias.toLowerCase(Locale.ROOT)) {
            case "s1" -> "survival";
            case "c1" -> "creative_flat";
            case "c2" -> "creative_seed";
            case "hub", "lobby" -> lobby ? "lobby" : "survival";
            default -> throw new IllegalArgumentException();
        };
    }

    @Subscribe public void start(ProxyInitializeEvent event) {
        var manager = proxy.getCommandManager();
        SimpleCommand move = invocation -> {
            if (!(invocation.source() instanceof Player player)) return;
            String name = destination(invocation.alias(), proxy.getServer("lobby").isPresent());
            proxy.getServer(name).ifPresentOrElse(target -> {
                if (player.getCurrentServer().map(c -> c.getServer().equals(target)).orElse(false))
                    player.sendMessage(Component.text("すでに " + name + " にいます。"));
                else player.createConnectionRequest(target).connectWithIndication();
            }, () -> player.sendMessage(Component.text("移動先が未設定です。")));
        };
        manager.register(manager.metaBuilder("s1").aliases("c1","c2","hub","lobby").plugin(this).build(), move);
        SimpleCommand vote = invocation -> {
            if (invocation.source() instanceof Player p && invocation.arguments().length == 1) {
                synchronized (this) {
                    if (discord != null) discord.vote(p, invocation.arguments()[0]);
                }
            }
        };
        manager.register(manager.metaBuilder("restartvote").plugin(this).build(), vote);
        try {
            Files.createDirectories(dir);

            try (var in = Files.newInputStream(dir.resolve("discord.properties"))) { settings.load(in); }
            settings.setProperty("token", Files.readString(dir.resolve("token")).strip());
            Links store = new Links(dir.resolve("links.properties"), Clock.systemUTC());
            bot = JDABuilder.createLight(settings.getProperty("token"), GatewayIntent.GUILD_MESSAGES,
                GatewayIntent.MESSAGE_CONTENT).addEventListeners((EventListener) e -> {
                    synchronized (this) { if (discord != null) discord.onEvent(e); }
                }).build();
            links = store;
            proxy.getScheduler().buildTask(this, this::poll).repeat(500, TimeUnit.MILLISECONDS).schedule();
            install(Files.readAllBytes(dir.resolve("features.jar")), false);
            log.info("AomonaBridge initialized");
        } catch (Exception | LinkageError e) {
            log.error("Check Discord configuration, links and features.jar ({})", e.getClass().getSimpleName());
        }
    }

    private synchronized void install(byte[] jar, boolean update) throws Exception {
        var next = new FeatureLoader(jar).load();
        var old = discord;
        try {
            next.prepare(settings, links, this::fromDiscord, dir, log, proxy, bot);
            next.updatePlayers(groups());
            next.activate();
            if (update) Files.move(dir.resolve("features.next"), dir.resolve("features.jar"),
                                   StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (Exception | LinkageError error) {
            next.close();
            throw error;
        }
        discord = next;
        activeHash = FeatureLoader.digest(jar);
        if (old != null) old.close();
        log.info("Bridge features active {}", activeHash);
        Files.writeString(dir.resolve("features.active"), activeHash);
    }

    private synchronized void poll() {
        try {
            if (discord != null) {
                discord.tick();
                discord.activate();
                if (discord.busy()) return;
            }
            Path request = dir.resolve("features.request");
            if (!Files.isRegularFile(request)) return;
            String digest = Files.readString(request).strip();
            if (!digest.equals(activeHash)) {
                byte[] jar = Files.readAllBytes(dir.resolve("features.next"));
                if (!FeatureLoader.digest(jar).equals(digest)) return;
                install(jar, true);
            }
            Files.writeString(dir.resolve("features.active"), activeHash);
            Files.deleteIfExists(request);
        } catch (Exception | LinkageError e) {
            if (System.currentTimeMillis() >= nextError) {
                log.error("Bridge maintenance failed", e);
                nextError = System.currentTimeMillis() + 30000;
            }
        }
    }

    @Subscribe public void preConnect(ServerPreConnectEvent event) {
        var current = discord;
        if (current != null && current.closing(event.getOriginalServer().getServerInfo().getName())) {
            event.setResult(ServerPreConnectEvent.ServerResult.denied());
            var p = event.getPlayer();
            if (p.getCurrentServer().isEmpty()) p.disconnect(RESTART);
            else p.sendMessage(RESTART);
        }
    }

    @Subscribe public void login(LoginEvent event) {
        if (!event.getResult().isAllowed()) return;
        var player = event.getPlayer();
        var store = links;
        if (store != null && player.isOnlineMode() && store.allowed(player.getUniqueId())) return;
        String code = store != null && player.isOnlineMode() && discord != null && discord.ready()
            ? store.issue(player.getUniqueId()) : null;
        String text = code == null ? "認証を利用できません。しばらくしてから再接続してください。"
            : "Discordで次のコマンドを実行して再接続してください。\n/whitelist code:" + code
              + "\n発行から5分間有効です。コードは他の人に教えないでください。";
        event.setResult(ResultedEvent.ComponentResult.denied(Component.text(text)));
    }

    private final Map<UUID,Player> online = new HashMap<>();

    private Map<String,List<String>> groups() {
        Map<String,List<String>> groups = new LinkedHashMap<>();
        List.of("lobby","survival","creative_flat","creative_seed").forEach(name -> groups.put(name, new ArrayList<>()));
        for (Player p : online.values()) p.getCurrentServer().ifPresent(c ->
            groups.computeIfAbsent(c.getServerInfo().getName(), k -> new ArrayList<>()).add(p.getUsername()));
        return groups;
    }

    @Subscribe public synchronized void connected(ServerPostConnectEvent event) {
        Player p = event.getPlayer();
        if (discord == null || !p.isActive()) return;
        p.getCurrentServer().ifPresent(c -> {
            String to = c.getServerInfo().getName();
            online.put(p.getUniqueId(), p);
            var old = event.getPreviousServer();
            if (old == null || !old.getServerInfo().getName().equals(to))
                discord.send("`" + p.getUsername() + "` " + (old == null ? "入室 → " : old.getServerInfo().getName() + " → ") + to);
            discord.updatePlayers(groups());
        });
    }

    @Subscribe public synchronized void disconnected(DisconnectEvent event) {
        Player p = event.getPlayer();
        if (online.get(p.getUniqueId()) != p) return;
        online.remove(p.getUniqueId());
        discord.leave(p.getUniqueId());
        discord.send("`" + p.getUsername() + "` 退室" +
            p.getCurrentServer().map(c -> " ← " + c.getServerInfo().getName()).orElse(""));
        discord.updatePlayers(groups());
    }

    public static String clean(String text) {
        return text.replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}§]", " ").strip();
    }

    private void fromDiscord(String name, String message) {
        Component line = Component.text("[Discord] ", NamedTextColor.BLUE)
            .append(Component.text("<" + clean(name) + "> " + clean(message), NamedTextColor.WHITE));
        for (var player : proxy.getAllPlayers()) player.sendMessage(line);
    }

    @Subscribe(order = PostOrder.LAST) public void chat(PlayerChatEvent event) {
        if (!event.getResult().isAllowed()) return;
        var player = event.getPlayer();
        player.getCurrentServer().ifPresent(origin -> {
            String server = origin.getServerInfo().getName();
            String body = "<" + player.getUsername() + "> " + clean(event.getResult().getMessage().orElse(event.getMessage()));
            Component line = Component.text("[" + server + "] ", NamedTextColor.AQUA)
                .append(Component.text(body, NamedTextColor.WHITE));
            for (var other : proxy.getAllPlayers())
                if (other.getCurrentServer().map(c -> !c.getServer().equals(origin.getServer())).orElse(false))
                    other.sendMessage(line);
            if (discord != null) discord.send("[" + server + "] " + body);
        });
    }

    @Subscribe public synchronized void stop(ProxyShutdownEvent event) {
        if (discord != null) discord.close();
        if (bot != null) bot.shutdownNow();
    }
}
