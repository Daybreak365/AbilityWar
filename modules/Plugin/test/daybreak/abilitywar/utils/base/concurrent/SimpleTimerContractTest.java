package daybreak.abilitywar.utils.base.concurrent;

import daybreak.abilitywar.utils.base.concurrent.SimpleTimer.TaskType;
import org.bukkit.scheduler.BukkitTask;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class SimpleTimerContractTest {
	private final List<String> trace = new ArrayList<>();
	private final Clock clock = new Clock();

	private static final class Clock implements TimerDriver {
		private final List<Runnable> scheduled = new ArrayList<>();
		private int tick;

		@Override
		public BukkitTask schedule(Runnable task, int delay, int period) {
			int first = tick + delay;
			boolean[] active = {true};
			scheduled.add(() -> {
				if (active[0] && tick >= first && (tick - first) % period == 0) task.run();
			});
			return (BukkitTask) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{BukkitTask.class},
					(proxy, method, args) -> {
						if (!method.getName().equals("cancel")) throw new AssertionError(method);
						active[0] = false;
						return null;
					});
		}

		void advance(int ticks) {
			for (int i = 0; i < ticks; i++, tick++) new ArrayList<>(scheduled).forEach(Runnable::run);
		}
	}

	private SimpleTimer timer(TaskType type, int maximum) {
		return new SimpleTimer(type, maximum, clock) {
			@Override protected void run(int count) { trace.add(clock.tick + ":" + count); }
			@Override protected void onEnd() { trace.add(clock.tick + ":end"); }
			@Override protected void onSilentEnd() { trace.add(clock.tick + ":silent"); }
			@Override protected void onCountSet() { trace.add("set"); }
		}.setPeriod(TimeUnit.TICKS, 2);
	}

	@Test public void directionalTimersEndOnTheNextPeriod() {
		SimpleTimer forward = timer(TaskType.NORMAL, 3), reverse = timer(TaskType.REVERSE, 3);
		forward.start();
		assertFalse(forward.start());
		clock.schedule(() -> trace.add("between"), 0, 2);
		reverse.start();
		clock.advance(7);
		assertEquals(Arrays.asList("0:1", "between", "0:3", "2:2", "between", "2:2",
				"4:3", "between", "4:1", "6:end", "between", "6:end"), trace);
		assertEquals(-1, forward.getCount());
		assertFalse(reverse.isRunning());
	}

	@Test public void pauseAndResumeUseNewPeriodButKeepCountAndSkipDelay() {
		SimpleTimer timer = timer(TaskType.INFINITE, 99).setInitialDelay(TimeUnit.TICKS, 3);
		timer.start();
		timer.setPeriod(TimeUnit.TICKS, 1);
		clock.advance(6);
		assertTrue(timer.pause());
		timer.setCount(9);
		clock.advance(3);
		assertTrue(timer.isPaused());
		assertTrue(timer.resume());
		clock.advance(2);
		assertTrue(timer.stop(true));
		assertFalse(timer.stop(false));
		assertEquals(Arrays.asList("3:1", "5:2", "set", "9:10", "10:11", "11:silent"), trace);
	}

	@Test public void inheritedObserverCanRestartDuringRunAndDetachItself() {
		SimpleTimer timer = timer(TaskType.NORMAL, 1);
		class Parent implements SimpleTimer.Observer {
			@Override public void run(int count) {
				trace.add("observer");
				timer.detachObserver(this);
				timer.stop(false);
				timer.start();
			}
		}
		timer.attachObserver(new Parent() {});
		timer.start();
		clock.advance(5);
		assertEquals(Arrays.asList("observer", "0:end", "0:1", "2:1", "4:end"), trace);
	}

	@Test public void lifecycleOnlyObserverCanInstallATickCallback() {
		SimpleTimer timer = timer(TaskType.NORMAL, 0);
		timer.attachObserver(new SimpleTimer.Observer() {
			@Override public void onStart() { trace.add("start"); }
			@Override public void onEnd() {
				trace.add("observerEnd");
				timer.attachObserver(new SimpleTimer.Observer() {
					@Override public void run(int count) { trace.add("observer"); }
				});
			}
		});
		timer.start();
		timer.setMaximumCount(1);
		clock.advance(1);
		timer.start();
		clock.advance(1);
		assertEquals(Arrays.asList("start", "observerEnd", "0:end", "start", "observer", "1:1"), trace);
	}
}
