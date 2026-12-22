package me.aomona.map;

import java.io.IOException;
import java.util.List;
import net.fabricmc.api.DedicatedServerModInitializer;
import net.fabricmc.fabric.api.entity.event.v1.*;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.*;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;

public final class FabricMapId implements DedicatedServerModInitializer {
    private record LevelId(Type<LevelId> type, int id) implements CustomPacketPayload {}
    private static final List<CustomPacketPayload.Type<LevelId>> TYPES =
        MapId.CHANNELS.stream().map(name -> new CustomPacketPayload.Type<LevelId>(net.minecraft.resources.Identifier.parse(name))).toList();
    private Integer id;

    @Override public void onInitializeServer() {
        for (var type : TYPES) {
            PayloadTypeRegistry.clientboundPlay().register(type, CustomPacketPayload.codec(
                (payload, buf) -> buf.writeBytes(MapId.packet(payload.id())),
                buf -> { throw new UnsupportedOperationException("Outbound only"); }));
        }
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            try {
                id = MapId.load(server.getWorldPath(LevelResource.LEVEL_DATA_FILE).getParent());
                System.out.println("[MapId] Loaded level ID " + id);
            } catch (IOException e) {
                System.err.println("[MapId] Disabled: " + e.getMessage());
            }
        });
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> send(handler.getPlayer()));
        ClientboundPlayChannelEvents.REGISTER.register((handler, sender, server, channels) -> {
            if (TYPES.stream().anyMatch(t -> channels.contains(t.id())))
                server.execute(() -> send(handler.getPlayer()));
        });
        ServerPlayerEvents.AFTER_RESPAWN.register((before, after, alive) -> send(after));
        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((p, from, to) -> send(p));
    }

    private void send(ServerPlayer player) {
        if (id == null || player == null) return;
        for (var type : TYPES)
            if (ServerPlayNetworking.canSend(player, type))
                ServerPlayNetworking.send(player, new LevelId(type, id));
    }
}
