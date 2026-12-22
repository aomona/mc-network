package me.aomona.bridge;

import java.io.*;
import java.net.*;
import java.nio.*;
import java.security.*;
import java.util.*;
import static java.nio.charset.StandardCharsets.UTF_8;

final class Console {
    static final List<String> SERVERS = List.of("lobby", "survival", "creative_flat", "creative_seed");
    private final Map<String,String> passwords = new HashMap<>();

    Console(String token) {
        try {
            var sha = MessageDigest.getInstance("SHA-256");
            for (String server : SERVERS)
                passwords.put(server, HexFormat.of().formatHex(sha.digest(("mc-console/" + server + "/" + token).getBytes(UTF_8))));
        } catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    static String command(String input) {
        if (input.codePoints().anyMatch(Character::isISOControl)) throw new IllegalArgumentException();
        String line = input.strip().replaceFirst("^/", "").strip();
        if (line.isEmpty() || line.getBytes(UTF_8).length > 1400) throw new IllegalArgumentException();
        return line;
    }

    String run(String server, String input) throws IOException {
        String line = command(input);
        if (!SERVERS.contains(server)) throw new IllegalArgumentException();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", 26571 + SERVERS.indexOf(server)), 2000);
            socket.setSoTimeout(5000);
            var in = new DataInputStream(socket.getInputStream());
            var out = socket.getOutputStream();
            exchange(in, out, 1, 3, passwords.get(server));
            return exchange(in, out, 2, 2, line);
        }
    }

    static String exchange(DataInputStream in, OutputStream out, int id, int type, String text) throws IOException {
        byte[] bytes = text.getBytes(UTF_8);
        out.write(ByteBuffer.allocate(14 + bytes.length).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(10 + bytes.length).putInt(id).putInt(type).put(bytes).putShort((short)0).array());
        int size = Integer.reverseBytes(in.readInt());
        if (size < 10 || size > 65536 || Integer.reverseBytes(in.readInt()) != id
                || Integer.reverseBytes(in.readInt()) != (type == 3 ? 2 : 0)) throw new IOException();
        byte[] body = new byte[size - 10];
        in.readFully(body);
        if (in.readShort() != 0) throw new IOException();
        return new String(body, UTF_8);
    }
}
