// The server proxy must live in a supported package for ServerVersion.resolve.
package org.bukkit.craftbukkit.v1_15_R1;

import com.sun.management.ThreadMXBean;
import daybreak.abilitywar.config.Configuration;
import daybreak.abilitywar.config.enums.ConfigNodes;
import daybreak.abilitywar.config.serializable.team.PresetContainer;
import daybreak.abilitywar.utils.base.color.RGB;
import daybreak.abilitywar.utils.base.collect.Pair;
import daybreak.abilitywar.utils.base.math.geometry.Wing;
import daybreak.abilitywar.utils.base.minecraft.version.ServerVersion;
import daybreak.abilitywar.utils.library.ParticleLib;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.Server;
import org.bukkit.World;
import org.bukkit.configuration.serialization.ConfigurationSerialization;
import org.bukkit.entity.Player;

import java.io.File;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.logging.Logger;

/** Isolated JVM only. Real YAML and filesystem, no server, client, transport or renderer. */
public class ParticleFrameBench {
    interface MockServer extends Server {}

    private static final ThreadMXBean THREAD = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final long TID = Thread.currentThread().getId();
    private static final Location[] POINTS = new Location[560];
    private static final RGB[] COLORS = {RGB.of(254, 69, 69), RGB.of(69, 122, 254)};
    private static long sends, fileChecks, hash;
    private static boolean toggle;
    private static World world;
    private static Player player;

    private static final class CountingFile extends File {
        CountingFile(String path) { super(path); }

        @Override public long lastModified() {
            fileChecks++;
            return super.lastModified();
        }
    }

    private static <T> T stub(Class<T> type) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
            switch (method.getName()) {
                case "getConsoleSender": return null;
                case "getName": return "Mock";
                case "getLogger": return Logger.getGlobal();
                case "getVersion":
                case "getBukkitVersion": return "1.15.2-R0.1-SNAPSHOT";
                case "getWorlds": return Collections.singletonList(world);
                case "getSpawnLocation": return new Location(world, 0, 64, 0);
                case "spawnParticle":
                    if (args.length != 7 || args[0] != Particle.REDSTONE || (Integer) args[2] != 0 ||
                            (Double) args[3] != 0 || (Double) args[4] != 0 || (Double) args[5] != 0)
                        throw new AssertionError(method);
                    final Particle.DustOptions dust = (Particle.DustOptions) args[6];
                    if (dust.getSize() != 1.0F) throw new AssertionError();
                    final Location at = (Location) args[1];
                    hash = 31L * hash + Double.doubleToLongBits(at.getX());
                    hash = 31L * hash + Double.doubleToLongBits(at.getY());
                    hash = 31L * hash + Double.doubleToLongBits(at.getZ());
                    hash = 31L * hash + dust.getColor().asRGB();
                    hash = 31L * hash + (proxy == player ? 1 : 0);
                    sends++;
                    if (toggle) {
                        toggle = false;
                        Configuration.modifyProperty(ConfigNodes.GAME_VISUAL_EFFECT, false);
                    }
                    return null;
                default: throw new AssertionError(method);
            }
        }));
    }

    private static void loop(int size, boolean useFrame) {
        if (useFrame) {
            final ParticleLib.ColouredParticle.Frame frame = ParticleLib.REDSTONE.frame();
            for (int i = 0; i < size; i++) {
                if (size == 101) frame.spawnParticle(player, POINTS[i], COLORS[0]);
                else frame.spawnParticle(POINTS[i], COLORS[size == 60 ? (i & 1) : 0]);
            }
        } else {
            for (int i = 0; i < size; i++) {
                if (size == 101) ParticleLib.REDSTONE.spawnParticle(player, POINTS[i], COLORS[0]);
                else ParticleLib.REDSTONE.spawnParticle(POINTS[i], COLORS[size == 60 ? (i & 1) : 0]);
            }
        }
    }

    private static void checkSettings(File file, boolean useFrame) throws Exception {
        // Check reload before the next group, and before a direct add-on call.
        final byte[] original = Files.readAllBytes(file.toPath());
        final String off = new String(original, StandardCharsets.UTF_8).replace("시각효과: true", "시각효과: false");
        Files.write(file.toPath(), off.getBytes(StandardCharsets.UTF_8));
        if (!file.setLastModified(1000)) throw new AssertionError("mtime");
        loop(60, useFrame);
        if (sends != 0) throw new AssertionError("disabled particles sent");
        Files.write(file.toPath(), original);
        if (!file.setLastModified(2000)) throw new AssertionError("mtime");
        ParticleLib.REDSTONE.spawnParticle(POINTS[0], COLORS[0]);
        if (sends != 1) throw new AssertionError("direct call missed config edit");
        // Simulate a plugin changing the setting from inside the first send.
        sends = 0;
        toggle = true;
        loop(60, useFrame);
        if (sends != 1) throw new AssertionError("live toggle lost");
        Configuration.modifyProperty(ConfigNodes.GAME_VISUAL_EFFECT, true);
    }

    private static void checkWings() {
        final Pair<Wing, Wing> pair = Wing.of(new boolean[][]{
                {false, true, false, true}, {true, false, true, false}, {true, true, true, false}
        });
        final Location center = new Location(null, -16.125, -3.5, 0, 123.4f, 89.9f);
        for (Wing wing : Arrays.asList(pair.getLeft(), pair.getRight())) {
            wing.rotateAroundAxisY(3.5);
            final Wing original = wing.clone();
            for (double angle : new double[]{0, 30, -30, 83.25, -270, 360, 450, -450, 0}) {
                final List<Location> expected = original.clone().rotateAroundAxisY(angle).toLocations(center);
                if (!expected.equals(Arrays.asList(wing.rotatedLocations(center, angle))) || !original.equals(wing))
                    throw new AssertionError("wing changed on rotation by " + angle);
            }
        }
    }

    public static void main(String[] args) throws Exception {
        if (new File("plugins").exists()) throw new AssertionError("use fresh empty working directory");
        world = stub(World.class);
        player = stub(Player.class);
        Bukkit.setServer(stub(MockServer.class));
        ConfigurationSerialization.registerClass(PresetContainer.class);
        if (ServerVersion.getVersion() != 15 || !Configuration.Settings.getVisualEffect()) throw new AssertionError();
        final Field field = Configuration.class.getDeclaredField("file");
        field.setAccessible(true);
        final File file = new CountingFile(((File) field.get(null)).getPath());
        field.set(null, file);
        for (int i = 0; i < POINTS.length; i++) POINTS[i] = new Location(world, i + .25, 64.1, -i - .5);
        final boolean useFrame = "frame".equals(args[0]);
        checkSettings(file, useFrame);
        for (int size : new int[]{60, 101, 560}) {
            final int loops = 50000 / size;
            for (int step = -4; step < 8; step++) {
                sends = fileChecks = hash = 0;
                final long startMem = THREAD.getThreadAllocatedBytes(TID);
                final long start = THREAD.getCurrentThreadCpuTime();
                for (int j = 0; j < loops; j++) loop(size, useFrame);
                final long cpu = THREAD.getCurrentThreadCpuTime() - start;
                final long mem = THREAD.getThreadAllocatedBytes(TID) - startMem;
                if (sends != loops * size || fileChecks != (useFrame ? loops : loops * size))
                    throw new AssertionError(sends + " / " + fileChecks);
                if (step >= 0) System.out.println(size + "\t" + step + "\t" + hash + "\t" + sends + "\t" + fileChecks
                        + "\t" + (cpu / (double) loops) + "\t" + (mem / (double) loops));
            }
        }
        // Outside the timing loop. FastMath writes its cache under the temporary working directory.
        if (useFrame) checkWings();
    }
}
