package me.aomona.map;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;

// Run against the actual client jars. No Xaero code is bundled in either adapter.
public final class CompatibilityTest {
    public static void main(String[] args) throws Exception {
        Class.forName("me.aomona.map.FabricMapId");
        for (int id : new int[]{-434443887,403316886,42}) {
            var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(MapId.packet(id)));
            assert buf.readByte() == 0;
            assert xaero.map.server.level.LevelMapProperties.read(buf).getId() == id;
            assert !buf.isReadable();
            buf.readerIndex(1);
            assert xaero.common.server.level.LevelMapProperties.read(buf).getId() == id;
            assert !buf.isReadable();
            buf.release();
        }
    }
}
