package me.aomona.bridge;

import java.io.*;
import java.util.*;
import java.util.jar.*;
import java.security.*;

/** One class loader per release. Delayed callbacks can finish against their old classes. */
final class FeatureLoader extends ClassLoader {
    private final Map<String,byte[]> classes = new HashMap<>();

    FeatureLoader(byte[] jar) throws IOException {
        super(Features.class.getClassLoader());
        try (var in = new JarInputStream(new ByteArrayInputStream(jar))) {
            for (JarEntry e; (e = in.getNextJarEntry()) != null;) {
                String path = e.getName();
                if (path.startsWith("me/aomona/bridge/") && path.endsWith(".class"))
                    classes.put(path.substring(0, path.length()-6).replace('/', '.'), in.readAllBytes());
            }
        }
    }

    static String digest(byte[] jar) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(jar)); }
        catch (NoSuchAlgorithmException ex) { throw new IllegalStateException(ex); }
    }

    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
        byte[] code = classes.get(name);
        if (code == null) throw new ClassNotFoundException(name);
        return defineClass(name, code, 0, code.length);
    }

    Features load() throws ReflectiveOperationException {
        for (String name : List.of("Discord", "Console", "Maintenance", "RestartVote")) {
            Class<?> c = Class.forName("me.aomona.bridge." + name, true, this);
            if (c.getClassLoader() != this) throw new ClassNotFoundException("Invalid module packaging: " + name);
        }
        return loadClass("me.aomona.bridge.Discord").asSubclass(Features.class).getConstructor().newInstance();
    }
}
