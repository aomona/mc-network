package me.aomona.bridge;

import com.velocitypowered.api.proxy.*;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.*;
import net.kyori.adventure.text.format.NamedTextColor;
import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;

final class Maintenance {
    private final ProxyServer proxy;
    private final Path request, response;
    private RestartVote vote;
    private String completed;
    private long closingUntil;
    private String closing;
    private String drainId;
    private long drainDeadline;

    // Never block the proxy scheduler or hold the lock while waiting for preConnect.
    private boolean drain(String id, String target) {
        boolean start = !id.equals(drainId);
        if (start) {
            drainId = id;
            drainDeadline = System.nanoTime() + 8_000_000_000L;
        }
        closing = target;
        closingUntil = System.nanoTime() + 10_000_000_000L;
        var lobby = proxy.getServer("lobby");
        boolean waiting = false;
        for (var player : proxy.getAllPlayers()) {
            if (!player.isActive()) continue;
            if (!target.equals("proxy") && player.getCurrentServer()
                    .map(c -> !target.equals(c.getServerInfo().getName())).orElse(true)) continue;
            if (target.equals("proxy") || target.equals("lobby") || lobby.isEmpty()
                    || System.nanoTime() >= drainDeadline) {
                player.disconnect(Bridge.RESTART);
            } else {
                if (start) {
                    player.sendMessage(Component.text("サーバーの再起動のためロビーへ移動します。", NamedTextColor.YELLOW));
                    player.createConnectionRequest(lobby.get()).connect();
                }
                waiting = true;
            }
        }
        return !waiting;
    }

    Maintenance(ProxyServer proxy, Path dir) {
        this.proxy = proxy;
        request = dir.resolve("maintenance.request");
        response = dir.resolve("maintenance.response");
    }

    private static Component notice(RestartVote vote, int seconds) {
        String time = seconds % 60 == 0 ? seconds / 60 + "分" : seconds + "秒";
        return Component.text("【再起動】" + time + "後に順次再起動します。対象 " + vote.targets +
                "\n全員の賛成で前倒しできます。", NamedTextColor.GOLD)
            .append(Component.text(" [今すぐ再起動] ", NamedTextColor.GREEN)
                .hoverEvent(HoverEvent.showText(Component.text("クリックして前倒しに賛成")))
                .clickEvent(ClickEvent.runCommand("/restartvote " + vote.id)))
            .append(Component.text("賛成 " + vote.tally(), NamedTextColor.AQUA));
    }

    synchronized void vote(Player player, String id) {
        if (vote == null || !vote.id.equals(id)) {
            player.sendMessage(Component.text("この投票は終了しました。"));
        } else if (vote.vote(id, player.getUniqueId())) {
            proxy.sendMessage(Component.text("【再起動】前倒しに賛成 " + vote.tally(), NamedTextColor.AQUA));
        } else {
            player.sendMessage(Component.text("投票済み、または投票対象外です。"));
        }
    }

    synchronized void leave(UUID uuid) { if (vote != null) vote.leave(uuid); }

    synchronized boolean busy() { return vote != null || Files.exists(request); }

    synchronized boolean closing(String server) {
        return System.nanoTime() < closingUntil && ("proxy".equals(closing) || server.equals(closing));
    }

    synchronized void poll() throws IOException {
        if (!Files.isRegularFile(request) ||
                Files.getLastModifiedTime(request).toMillis() < System.currentTimeMillis() - 10000) {
            if (vote != null) proxy.sendMessage(Component.text("再起動のカウントダウンを取り消しました。"));
            vote = null;
            return;
        }
        String[] args = Files.readString(request).strip().split(" ", 3);
        if (args.length != 3 || !args[0].matches("[a-f0-9]{32}") || args[0].equals(completed)) return;
        long now = System.nanoTime() / 1_000_000_000L;
        if (args[1].equals("drain")) {
            if (!drain(args[0], args[2])) return;
        } else if (args[1].equals("wait")) {
            if (vote == null || !vote.id.equals(args[0])) vote = new RestartVote(args[0], args[2], now);
            Map<UUID,Player> players = new HashMap<>();
            for (Player player : proxy.getAllPlayers())
                if (player.isActive()) players.put(player.getUniqueId(), player);
            var update = vote.tick(now, players.keySet());
            switch (update.action()) {
                case NONE, NOTICE -> {
                    if (update.action() == RestartVote.Action.NOTICE || !update.newcomers().isEmpty()) {
                        var line = notice(vote, update.seconds());
                        for (var player : players.values())
                            if (update.action() == RestartVote.Action.NOTICE || update.newcomers().contains(player.getUniqueId()))
                                player.sendMessage(line);
                    }
                    return;
                }
                case AGREED -> proxy.sendMessage(Component.text("全員が賛成しました。再起動を開始します。", NamedTextColor.GREEN));
                case TIME -> proxy.sendMessage(Component.text("予定時刻になりました。再起動を開始します。", NamedTextColor.YELLOW));
                case EMPTY -> {}
            }
            vote = null;
        } else return;
        Files.writeString(response, args[0]);
        completed = args[0];
    }
}
