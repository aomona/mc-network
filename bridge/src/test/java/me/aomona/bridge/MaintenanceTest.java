package me.aomona.bridge;

import com.velocitypowered.api.proxy.*;
import com.velocitypowered.api.proxy.server.*;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.nio.file.*;
import java.util.*;
import java.util.function.Function;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;

class MaintenanceTest {
    @TempDir Path dir;
    String current = "creative_flat";
    int moves, disconnects;
    boolean available = true;

    static <T> T stub(Class<T> type, Function<String,Object> method) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type},
            (o,m,a) -> method.apply(m.getName())));
    }

    Maintenance setup(String target) throws Exception {
        var lobby = stub(RegisteredServer.class, m -> null);
        var server = stub(ServerConnection.class, m -> new ServerInfo(current, new InetSocketAddress(25565)));
        var player = stub(Player.class, m -> switch (m) {
            case "getCurrentServer" -> Optional.of(server);
            case "isActive" -> true;
            case "createConnectionRequest" -> stub(ConnectionRequestBuilder.class, action -> {
                assertEquals("connect", action);
                moves++;
                return null;
            });
            case "disconnect" -> { disconnects++; yield null; }
            default -> null;
        });
        Files.writeString(dir.resolve("maintenance.request"), "a".repeat(32) + " drain " + target);
        return new Maintenance(stub(ProxyServer.class, m -> m.equals("getServer")
            ? available ? Optional.of(lobby) : Optional.empty() : List.of(player)), dir);
    }

    @Test void waitsForTransferBeforeAcknowledging() throws Exception {
        var maintenance = setup(current);
        maintenance.poll();
        maintenance.poll();
        assertEquals(1, moves);
        assertTrue(maintenance.closing(current));
        assertFalse(maintenance.closing("lobby"));
        assertFalse(Files.exists(dir.resolve("maintenance.response")));
        current = "lobby";
        maintenance.poll();
        assertEquals(0, disconnects);
        assertTrue(Files.exists(dir.resolve("maintenance.response")));
    }

    @Test void otherBackendIsUnaffected() throws Exception {
        setup("survival").poll();
        assertEquals(0, moves + disconnects);
    }

    @Test void unavailableLobbyAndProxyRestartDisconnect() throws Exception {
        setup("proxy").poll();
        available = false;
        setup(current).poll();
        assertEquals(2, disconnects);
        assertEquals(0, moves);
    }
}
