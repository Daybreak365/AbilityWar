package daybreak.abilitywar.utils.base.concurrent;

import daybreak.abilitywar.AbilityWar;
import org.bukkit.Bukkit;
import org.bukkit.scheduler.BukkitTask;

/** Each scheduling request retains its own slot in Bukkit's task queue. */
interface TimerDriver {
	TimerDriver BUKKIT = (task, delay, period) ->
			Bukkit.getScheduler().runTaskTimer(AbilityWar.getPlugin(), task, delay, period);

	BukkitTask schedule(Runnable task, int delay, int period);
}
