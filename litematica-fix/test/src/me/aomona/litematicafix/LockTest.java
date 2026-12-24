package me.aomona.litematicafix;

import fi.dy.masa.litematica.network.ServuxLitematicaHandler;
import fi.dy.masa.malilib.network.status.NetworkState;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.resources.Identifier;

// Runs inside the real Fabric loader, so the mixin is applied to the real Litematica jar.
// Exits before Minecraft starts: no window, no login.
public final class LockTest implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() {
        int status = 1;
        try {
            var expectFixed = Boolean.getBoolean("aomona.expectFixed");
            var handler = ServuxLitematicaHandler.getInstance();
            // What a server without Servux does: failed requests, then the lock.
            for (int i = 0; i <= handler.maxFailures(); i++) handler.tracker().tickState(NetworkState.GENERAL_ERROR);
            handler.tracker().lock();
            check(handler.tracker().isLocked() && !handler.checkFailures(), "lock was not set up");

            handler.reset(Identifier.parse("aomona:other"));
            check(handler.tracker().isLocked(), "reset of another channel must not unlock");

            handler.reset(handler.getPayloadChannel());
            check(handler.tracker().isLocked() != expectFixed, "locked=" + handler.tracker().isLocked());
            check(handler.checkFailures() == expectFixed, "can send=" + handler.checkFailures());
            System.out.println("LockTest OK: " + (expectFixed ? "unlocked with fix" : "bug reproduced without fix"));
            status = 0;
        } catch (Throwable t) {
            t.printStackTrace();
        }
        System.out.flush();
        Runtime.getRuntime().halt(status);
    }

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
