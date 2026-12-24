package me.aomona.litematicafix.mixin;

import fi.dy.masa.litematica.network.ServuxLitematicaHandler;
import fi.dy.masa.malilib.network.status.NetworkStateTracker;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Litematica only clears its failure lock if Servux was connected before. A server
// without Servux (our Paper lobby) therefore disables Servux until the game restarts.
// Clear the lock on every reset, as MiniHUD does.
@Mixin(value = ServuxLitematicaHandler.class, remap = false)
abstract class ServuxLitematicaHandlerMixin {
    @Shadow public abstract NetworkStateTracker tracker();
    @Shadow public abstract Identifier getPayloadChannel();

    @Inject(method = "reset", at = @At("HEAD"))
    private void aomona$alwaysUnlock(Identifier channel, CallbackInfo ci) {
        if (channel.equals(getPayloadChannel())) tracker().reset();
    }
}
