package me.aomona.bridge;

import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import net.dv8tion.jda.api.JDA;
import com.velocitypowered.api.proxy.*;
import org.slf4j.LoggerFactory;

// Runs without main/classes on the classpath, enforcing the actual jar boundary.
public class PackagingSmoke {
    static <T> T mock(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            (o,m,a) -> switch(m.getName()) {
                case "getAllPlayers" -> List.of();
                case "getStatus" -> JDA.Status.INITIALIZING;
                default -> null;
            }));
    }

    public static void main(String[] args) throws Exception {
        Path dir = Files.createTempDirectory("bridge-test");
        Bridge resident = new Bridge(mock(ProxyServer.class), LoggerFactory.getLogger("test"),dir);
        Field settings = Bridge.class.getDeclaredField("settings");
        settings.setAccessible(true);
        ((Properties)settings.get(resident)).putAll(Map.of("token","dummy","guild","123456789012345678","channel","123456789012345679"));
        Field bot = Bridge.class.getDeclaredField("bot");
        bot.setAccessible(true);
        bot.set(resident, mock(JDA.class));
        Field active = Bridge.class.getDeclaredField("discord");
        active.setAccessible(true);
        Method install = Bridge.class.getDeclaredMethod("install",byte[].class,boolean.class);
        install.setAccessible(true);
        byte[] jar = Files.readAllBytes(Path.of(args[0]));
        install.invoke(resident,jar,false);
        Features old = (Features)active.get(resident);
        assert old.getClass().getClassLoader() instanceof FeatureLoader;
        old.updatePlayers(Map.of("lobby",List.of("Sample")));
        old.tick();
        try { install.invoke(resident,new byte[0],true); throw new AssertionError(); }
        catch (InvocationTargetException expected) { assert active.get(resident) == old; }
        Files.write(dir.resolve("features.next"), jar);
        install.invoke(resident,jar,true);
        Features next = (Features)active.get(resident);
        assert old.getClass().getClassLoader() != next.getClass().getClassLoader();
        String nonce = "a".repeat(32);
        Files.writeString(dir.resolve("maintenance.request"),nonce + " wait proxy");
        next.tick();
        assert Files.readString(dir.resolve("maintenance.response")).equals(nonce);
        assert Files.readString(dir.resolve("features.active")).equals(FeatureLoader.digest(jar));
        next.close();
    }
}
