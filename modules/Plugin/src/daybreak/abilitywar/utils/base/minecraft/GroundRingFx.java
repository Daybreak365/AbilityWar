package daybreak.abilitywar.utils.base.minecraft;

import daybreak.abilitywar.config.Configuration;
import daybreak.abilitywar.utils.base.color.RGB;
import daybreak.abilitywar.utils.base.minecraft.version.NMSVersion;
import daybreak.abilitywar.utils.base.minecraft.version.ServerVersion;
import daybreak.abilitywar.utils.library.ParticleLib;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.nio.ByteBuffer;

/** Owner-only Showmanship / Show Time ring. Never replace a world broadcast here. */
public final class GroundRingFx {
    static final String CHANNEL = "abilitywar:ring_v1";
    private static final int POINTS = 101; // Circle.of(radius, 100) includes a closing point.
    private static Plugin sender;

    private GroundRingFx() {}

    public static void register(Plugin plugin) {
        sender = null;
        if (!ServerVersion.isAboveOrEqual(NMSVersion.v26_3)) return;
        try {
            plugin.getServer().getMessenger().registerOutgoingPluginChannel(plugin, CHANNEL);
            sender = plugin;
        } catch (RuntimeException unavailable) {
            plugin.getLogger().warning("Ring channel unavailable, using vanilla particles: " + unavailable);
        }
    }

    public static void show(Player owner, Location center, int radius, RGB color, Location[] points) {
        if (sender != null && trySend(sender, owner, center, radius, color, points)) return;
        final ParticleLib.ColouredParticle.Frame frame = ParticleLib.REDSTONE.frame();
        for (Location point : points) frame.spawnParticle(owner, point, color);
    }

    static boolean trySend(Plugin plugin, Player owner, Location center, int radius, RGB color, Location[] points) {
        if (points.length != POINTS || (radius != 7 && radius != 10)) return false;
        try {
            if (!owner.getListeningPluginChannels().contains(CHANNEL)) return false;
        } catch (RuntimeException unsupported) {
            // Older Player wrappers from addons may not expose plugin channels.
            return false;
        }
        if (!Configuration.Settings.getVisualEffect()) return true;
        byte[] message = encode(center, radius, color, points);
        if (message == null) return false;
        try {
            owner.sendPluginMessage(plugin, CHANNEL, message);
            return true;
        } catch (RuntimeException unavailable) {
            // A proxy may unregister the channel during a transfer. Retry next frame.
            return false;
        }
    }

    // Big-endian. The client recreates the two fixed 100-segment circles. GroundRing
    // uses integral Y + 0.1, so a signed short per sample preserves negative heights.
    static byte[] encode(Location center, int radius, RGB color, Location[] points) {
        final ByteBuffer data = ByteBuffer.allocate(20 + 2 * POINTS);
        data.putDouble(center.getX()).putDouble(center.getZ()).put((byte) radius);
        data.put((byte) color.red).put((byte) color.green).put((byte) color.blue);
        for (Location point : points) {
            int y = point.getBlockY();
            if (y < Short.MIN_VALUE || y > Short.MAX_VALUE) return null;
            data.putShort((short) y);
        }
        return data.array();
    }
}
