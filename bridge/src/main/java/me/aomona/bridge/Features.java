package me.aomona.bridge;

import com.velocitypowered.api.proxy.*;
import net.dv8tion.jda.api.*;
import net.dv8tion.jda.api.hooks.EventListener;
import org.slf4j.Logger;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.function.BiConsumer;

/** Stable boundary. Implementations must not register directly with Velocity. */
public interface Features extends EventListener {
    void prepare(Properties config, Links links, BiConsumer<String,String> receive, Path dir,
                 Logger log, ProxyServer proxy, JDA bot);
    void activate();
    boolean ready();
    void updatePlayers(Map<String,List<String>> groups);
    void send(String text);
    void tick() throws IOException;
    void vote(Player player, String nonce);
    void leave(UUID id);
    boolean busy();
    boolean closing(String server);
    void close();
}
