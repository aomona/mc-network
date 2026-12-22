package me.aomona.map;

import java.io.IOException;
import java.nio.file.*;
import java.util.Arrays;

public final class MapIdTest {
    public static void main(String[] args) throws IOException {
        Path root = Path.of(args[0]);
        int fresh = MapId.load(root);
        assert fresh > 0 && MapId.load(root) == fresh;
        Path file = root.resolve("xaeromap.txt");
        Files.writeString(file, "id:-434443887");
        assert MapId.load(root) == -434443887;
        assert Arrays.equals(MapId.packet(-2), new byte[]{0,-1,-1,-1,-2});
        assert Arrays.equals(MapId.packet(0x12345678), new byte[]{0,18,52,86,120});
        Files.writeString(file, "id:broken");
        try { MapId.load(root); throw new AssertionError(); }
        catch (IOException expected) { assert Files.readString(file).equals("id:broken"); }
    }
}
