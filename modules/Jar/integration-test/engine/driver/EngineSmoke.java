package fixture.driver;

import daybreak.abilitywar.addon.Addon;
import daybreak.abilitywar.addon.AddonLoader;
import org.bukkit.Bukkit;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.function.Consumer;
import java.util.logging.Level;

/** Dedicated test server only. Use the same three fixture JARs on both runs. */
public final class EngineSmoke extends JavaPlugin {
    private boolean finished;

    @Override public void onEnable() {
        if (!Boolean.getBoolean("abilitywar.gameplaySmoke")) return;
        Bukkit.getScheduler().runTaskLater(this, () -> finish(new AssertionError("timeout")), 200);
        Bukkit.getScheduler().runTaskLater(this, () -> {
            try {
                Addon checks = AddonLoader.getAddon("EngineChecks");
                // Bukkit does not see add-on classes. Only the driver uses reflection.
                checks.getClass().getMethod("exercise", Consumer.class).invoke(checks, (Consumer<Throwable>) this::finish);
            } catch (Throwable error) {
                finish(error);
            }
        }, 10);
    }

    private void finish(Throwable error) {
        if (finished) return;
        finished = true;
        if (error != null) getLogger().log(Level.SEVERE, "Engine compatibility failure", error);
        getLogger().info("ENGINE RESULT failed=" + (error == null ? 0 : 1));
        Bukkit.shutdown();
    }
}
