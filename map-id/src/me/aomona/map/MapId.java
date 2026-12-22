package me.aomona.map;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.*;
import java.util.List;
import java.util.concurrent.ThreadLocalRandom;

final class MapId {
    static final List<String> CHANNELS = List.of("xaeroworldmap:main", "xaerominimap:main");

    // Preserve the ID already used by the player's local maps, including negative values.
    static int load(Path root) throws IOException {
        Path path = root.resolve("xaeromap.txt");
        if (Files.notExists(path)) {
            int id = ThreadLocalRandom.current().nextInt(1, Integer.MAX_VALUE);
            Files.writeString(path, "id:" + id, StandardOpenOption.CREATE_NEW);
            return id;
        }
        for (String line : Files.readAllLines(path)) {
            if (!line.startsWith("id:")) continue;
            try { return Integer.parseInt(line.substring(3).strip()); }
            catch (NumberFormatException e) { throw new IOException("Invalid map ID in " + path, e); }
        }
        throw new IOException("Missing map ID in " + path);
    }

    // Both Xaero channels use discriminator 0 and a big-endian signed level ID.
    static byte[] packet(int id) {
        return ByteBuffer.allocate(5).put((byte)0).putInt(id).array();
    }
}
