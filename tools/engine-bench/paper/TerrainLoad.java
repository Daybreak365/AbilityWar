import daybreak.abilitywar.utils.base.math.LocationUtil;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.management.ManagementFactory;
import java.util.Arrays;

/** Standalone Paper 1.12.2 build 1620 test. Never install on a live server. */
public final class TerrainLoad extends JavaPlugin implements Runnable {
    private final Location[] positions = new Location[30];
    private final int windows = Integer.getInteger("terrain.windows", 1);
    private final int size = windows * 100;
    private final long[] elapsed = new long[size], cpu = new long[size], allocated = new long[size];
    private final long[] ticks = new long[size];
    private final com.sun.management.ThreadMXBean bean =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private int tick = -Integer.getInteger("terrain.warmup", 80);
    private long checksum;
    private long[] serverTimes;

    @Override public void onEnable() {
        if (!Boolean.getBoolean("abilitywar.gameplaySmoke")) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                Class<?> server = Class.forName("net.minecraft.server.v1_12_R1.MinecraftServer");
                serverTimes = (long[]) server.getField("h").get(server.getMethod("getServer").invoke(null));
                if (serverTimes.length != 100 || !Bukkit.getOnlinePlayers().isEmpty()) throw new AssertionError();
                World world = Bukkit.getWorlds().get(0);
                for (int i = 0; i < positions.length; i++) {
                    positions[i] = new Location(world, (i % 6) * 2 + .5, 64, (i / 6) * 2 + .5);
                }
                for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) world.getChunkAt(x, z);
                Bukkit.getScheduler().runTaskTimer(this, this, 2, 1);
            } catch (Throwable t) {
                t.printStackTrace();
                Bukkit.shutdown();
            }
        }, 20);
    }

    @Override public void run() {
        // At the beginning of the next tick, the server's circular buffer
        // holds exactly the preceding 100 complete tick durations.
        if (tick > 0 && tick % 100 == 0) System.arraycopy(serverTimes, 0, ticks, tick - 100, 100);
        if (tick == size) {
            getLogger().info("TERRAIN RESULT hash=" + checksum + " msptNs=" + Arrays.toString(ticks));
            getLogger().info("TERRAIN workNs=" + Arrays.toString(elapsed));
            getLogger().info("TERRAIN cpuNs=" + Arrays.toString(cpu));
            getLogger().info("TERRAIN allocated=" + Arrays.toString(allocated));
            Bukkit.shutdown();
            return;
        }
        long tid = Thread.currentThread().getId();
        long bytes = bean.getThreadAllocatedBytes(tid), startCpu = bean.getCurrentThreadCpuTime(), start = System.nanoTime();
        for (int i = 0; i < positions.length; i++) {
            int radius = 1 + Math.floorMod(tick + i, 15);
            for (Block block : LocationUtil.getBlocks2D(positions[i], radius, true, true, true)) {
                checksum = 31L * checksum + block.getX() * 127 + block.getY() * 17 + block.getZ();
            }
        }
        if (tick >= 0) {
            elapsed[tick] = System.nanoTime() - start;
            cpu[tick] = bean.getCurrentThreadCpuTime() - startCpu;
            allocated[tick] = bean.getThreadAllocatedBytes(tid) - bytes;
        }
        tick++;
    }
}
