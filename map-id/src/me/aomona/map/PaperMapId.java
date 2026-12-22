package me.aomona.map;

import java.io.IOException;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.java.JavaPlugin;

public final class PaperMapId extends JavaPlugin implements Listener {
    private int id;

    @Override public void onEnable() {
        try {
            id = MapId.load(getServer().getWorlds().getFirst().getWorldFolder().toPath());
            getLogger().info("Loaded level ID " + id);
        } catch (IOException e) {
            getLogger().warning("Map ID disabled: " + e.getMessage());
            return;
        }
        for (String channel : MapId.CHANNELS)
            getServer().getMessenger().registerOutgoingPluginChannel(this, channel);
        getServer().getPluginManager().registerEvents(this, this);
    }

    private void send(Player player) {
        if (!player.isOnline()) return;
        for (String channel : MapId.CHANNELS)
            if (player.getListeningPluginChannels().contains(channel))
                player.sendPluginMessage(this, channel, MapId.packet(id));
    }

    @EventHandler public void joined(PlayerJoinEvent event) { send(event.getPlayer()); }
    @EventHandler public void moved(PlayerChangedWorldEvent event) { send(event.getPlayer()); }
    @EventHandler public void respawned(PlayerRespawnEvent event) {
        getServer().getScheduler().runTask(this, () -> send(event.getPlayer()));
    }
    @EventHandler public void registered(PlayerRegisterChannelEvent event) {
        if (MapId.CHANNELS.contains(event.getChannel())) send(event.getPlayer());
    }
}
