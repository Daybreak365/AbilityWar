package fixture.checks;

import daybreak.abilitywar.utils.base.concurrent.SimpleTimer;
import daybreak.abilitywar.utils.base.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitRunnable;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static fixture.checks.Checks.require;

/** Tick zero is the first callback, independent of the server's initial delay convention. */
final class TimerOrder {
    private final World world;
    private final List<String> trace = new ArrayList<>();
    private long firstTick;

    private void record(String event) {
        long tick = world.getFullTime();
        if (trace.isEmpty()) firstTick = tick;
        trace.add((tick - firstTick) + "/" + event);
    }

    private class Watch implements SimpleTimer.Observer {
        @Override public void run(int count) { record("O" + count); }
        @Override public void onEnd() { record("OE"); }
    }

    TimerOrder(World world) {
        this.world = world;
        SimpleTimer normal = new SimpleTimer(SimpleTimer.TaskType.NORMAL, 3) {
            @Override protected void run(int count) { record("N" + count); }
            @Override protected void onEnd() { record("NE"); }
        };
        normal.attachObserver(new Watch() {}); // Inherited run(int) must still be invoked.
        normal.setPeriod(TimeUnit.TICKS, 2).start();
        Plugin driver = Bukkit.getPluginManager().getPlugin("EngineSmoke");
        new BukkitRunnable() {
            int calls;
            @Override public void run() {
                record("B");
                if (++calls == 4) cancel();
            }
        }.runTaskTimer(driver, 0, 2);
        new SimpleTimer(SimpleTimer.TaskType.REVERSE, 3) {
            @Override protected void run(int count) { record("R" + count); }
            @Override protected void onEnd() { record("RE"); }
        }.setPeriod(TimeUnit.TICKS, 2).start();
    }

    void verify() {
        Bukkit.getLogger().info("ENGINE TRACE timers " + trace);
        require(trace.equals(Arrays.asList("0/O1", "0/N1", "0/B", "0/R3",
                "2/O2", "2/N2", "2/B", "2/R2", "4/O3", "4/N3", "4/B", "4/R1",
                "6/OE", "6/NE", "6/B", "6/RE")), "timer order");
    }
}
