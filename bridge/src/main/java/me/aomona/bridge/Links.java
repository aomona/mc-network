package me.aomona.bridge;

import java.io.IOException;
import java.nio.file.*;
import java.security.SecureRandom;
import java.time.*;
import java.util.*;

public final class Links {
    private record Pending(UUID player, Instant until) {}
    private final Map<String, Pending> codes = new HashMap<>();
    private final Map<String, Instant> cooldown = new HashMap<>();
    private final Properties accounts = new Properties();
    private final SecureRandom random = new SecureRandom();
    private final Path file;
    private final Clock clock;

    Links(Path file, Clock clock) throws IOException {
        this.file = file;
        this.clock = clock;
        if (Files.exists(file)) try (var in = Files.newInputStream(file)) { accounts.load(in); }
    }

    synchronized boolean allowed(UUID id) { return accounts.containsValue(id.toString()); }

    synchronized String issue(UUID id) {
        Instant now = clock.instant();
        codes.values().removeIf(p -> !now.isBefore(p.until));
        for (var entry : codes.entrySet())
            if (entry.getValue().player.equals(id)) return entry.getKey();
        if (codes.size() >= 500) return null;
        String code;
        do { code = Integer.toString(10000 + random.nextInt(90000)); }
        while (codes.containsKey(code));
        codes.put(code, new Pending(id, now.plusSeconds(300)));
        return code;
    }

    public synchronized String redeem(String user, String code) throws IOException {
        if (accounts.containsKey(user)) return "このDiscordアカウントは登録済みです。";
        Instant now = clock.instant();
        cooldown.values().removeIf(end -> !now.isBefore(end));
        if (cooldown.containsKey(user)) return "30秒待ってから再試行してください。";
        cooldown.put(user, now.plusSeconds(30));
        Pending pending = codes.get(code);
        if (pending == null || !now.isBefore(pending.until))
            return "コードが無効か期限切れです。Minecraftで再接続して確認してください。";
        Properties next = new Properties();
        next.putAll(accounts);
        next.setProperty(user, pending.player.toString());
        Path tmp = Files.createTempFile(file.getParent(), "links-", ".tmp");
        try {
            try (var out = Files.newOutputStream(tmp)) { next.store(out, "Discord ID = Minecraft UUID"); }
            Files.move(tmp, file, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally { Files.deleteIfExists(tmp); }
        accounts.putAll(next);
        codes.remove(code);
        return "登録しました。Minecraftで再接続してください！";
    }
}
