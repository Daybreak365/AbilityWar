import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.config.Configuration;
import daybreak.abilitywar.config.enums.ConfigNodes;
import daybreak.abilitywar.utils.base.color.RGB;
import daybreak.abilitywar.utils.base.minecraft.GroundRingFx;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.messaging.ChannelNotRegisteredException;

import java.lang.reflect.Proxy;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.util.Collections;

/** Test fixture only. Exercise the Paper plugin on an empty, disposable server. */
public final class RingSmoke extends JavaPlugin {
    private static final String CHANNEL = "abilitywar:ring_v1";
    private final Location center = new Location(null, -3.25, 73, 5999.125);
    private final RGB color = new RGB(255, 184, 150);
    private final Location[] points = new Location[101];
    private int packets, particles;
    private byte[] last;

    @Override public void onEnable() {
        if (!Boolean.getBoolean("abilitywar.gameplaySmoke")) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!Bukkit.getOnlinePlayers().isEmpty()) return;
            try {
                require(Bukkit.getMessenger().isOutgoingChannelRegistered(AbilityWar.getPlugin(), CHANNEL));
                for (int i = 0; i < points.length; i++)
                    points[i] = new Location(null, 1, -63.9 + i, 2);
                boolean saved = Configuration.Settings.getVisualEffect();
                try {
                    check(false, false, true, 0, 101);
                    check(true, false, true, 1, 0);
                    check(true, true, true, 0, 101);
                    check(null, false, true, 0, 101);
                    check(null, false, false, 0, 0);
                    check(true, false, false, 0, 0);
                    check(false, false, false, 0, 0);
                    check(false, false, true, 0, 101);
                } finally {
                    Configuration.modifyProperty(ConfigNodes.GAME_VISUAL_EFFECT, saved);
                }
                ByteBuffer data = ByteBuffer.wrap(last);
                require(last.length == 222 && data.getDouble() == center.getX() && data.getDouble() == center.getZ());
                require(data.get() == 10 && data.get() == (byte) 254 && data.get() == (byte) 184 && data.get() == (byte) 150);
                for (int i = 0; i < 101; i++) require(data.getShort() == i - 64);
                Files.write(getDataFolder().toPath().resolveSibling("ring.bin"), last);
                getLogger().info("RING RESULT ok cases=8 vanilla=101 custom=1 bytes=" + last.length);
            } catch (Throwable error) {
                error.printStackTrace();
                getLogger().severe("RING FAILED");
            } finally {
                Bukkit.shutdown();
            }
        }, 40);
    }

    private static void require(boolean valid) { if (!valid) throw new AssertionError(); }

    private void check(Boolean subscribed, boolean failSend, boolean visible, int expectedPackets, int expectedParticles) {
        Configuration.modifyProperty(ConfigNodes.GAME_VISUAL_EFFECT, visible);
        packets = particles = 0;
        Player owner = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
            (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getListeningPluginChannels":
                        if (subscribed == null) throw new UnsupportedOperationException();
                        return subscribed ? Collections.singleton(CHANNEL) : Collections.emptySet();
                    case "sendPluginMessage":
                        if (failSend) throw new ChannelNotRegisteredException();
                        require(args[0] == AbilityWar.getPlugin() && CHANNEL.equals(args[1]));
                        last = (byte[]) args[2];
                        packets++;
                        return null;
                    case "spawnParticle":
                        require(args[1] == points[particles++]);
                        return null;
                    default:
                        throw new AssertionError(method);
                }
            });
        GroundRingFx.show(owner, center, 10, color, points);
        require(packets == expectedPackets && particles == expectedParticles);
    }
}
