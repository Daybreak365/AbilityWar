package daybreak.abilitywar.game.module;

import org.bukkit.event.Event;
import org.bukkit.event.EventException;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.plugin.EventExecutor;
import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class EventManagerTest {

	// No static HandlerList: these synthetic events exercise internal dispatch
	// without registering anything with a running Bukkit server.
	public static class ParentEvent extends Event {
		@Override
		public HandlerList getHandlers() {
			return null;
		}
	}

	public static class ChildEvent extends ParentEvent {}

	private static EventExecutor executor(EventManager manager) throws Exception {
		Field field = EventManager.class.getDeclaredField("observers");
		field.setAccessible(true);
		return (EventExecutor) ((Map<?, ?>) field.get(manager)).get(EventPriority.NORMAL);
	}

	@Test
	public void unregisterRemovesParentAndAllChildSubscriptions() throws Exception {
		EventManager manager = new EventManager();
		AtomicInteger calls = new AtomicInteger();
		EventManager.EventObserver observer = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 0,
				Arrays.asList(ChildEvent.class, ChildEvent.class)) {
			@Override
			protected void onEvent(Event event) {
				calls.incrementAndGet();
			}
		};
		manager.register(observer);
		EventExecutor executor = executor(manager);
		executor.execute(manager, new ParentEvent());
		executor.execute(manager, new ChildEvent());
		assertEquals(2, calls.get());
		manager.unregister(observer);
		executor.execute(manager, new ParentEvent());
		executor.execute(manager, new ChildEvent());
		assertEquals(2, calls.get());
	}

	@Test
	public void exceptionStillAppliesPendingUnregistrationAndRegistration() throws Exception {
		EventManager manager = new EventManager();
		AtomicInteger calls = new AtomicInteger();
		EventManager.EventObserver replacement = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 1) {
			@Override
			protected void onEvent(Event event) {
				calls.incrementAndGet();
			}
		};
		RuntimeException failure = new RuntimeException("callback failed");
		EventManager.EventObserver original = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 0,
				Collections.singletonList(ChildEvent.class)) {
			@Override
			protected void onEvent(Event event) {
				manager.unregister(this);
				manager.register(replacement);
				throw failure;
			}
		};
		manager.register(original);
		EventExecutor executor = executor(manager);
		try {
			executor.execute(manager, new ParentEvent());
			fail("Expected callback failure");
		} catch (RuntimeException actual) {
			assertSame(failure, actual);
		}
		executor.execute(manager, new ParentEvent());
		executor.execute(manager, new ChildEvent());
		assertEquals(1, calls.get());
		manager.unregister(replacement);
		executor.execute(manager, new ParentEvent());
		assertEquals(1, calls.get());
	}

	@Test
	public void nestedDispatchPreservesPriorityAndDefersRemovalUntilOuterDispatchEnds() throws Exception {
		EventManager manager = new EventManager();
		EventExecutor executor = executor(manager);
		List<String> calls = new ArrayList<>();
		EventManager.EventObserver child = new EventManager.EventObserver(ChildEvent.class, EventPriority.NORMAL, 2) {
			@Override
			protected void onEvent(Event event) {
				calls.add("child");
			}
		};
		EventManager.EventObserver later = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 3) {
			@Override
			protected void onEvent(Event event) {
				calls.add("later");
			}
		};
		EventManager.EventObserver first = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 1) {
			@Override
			protected void onEvent(Event event) {
				calls.add("first");
				manager.unregister(child);
				manager.unregister(later);
				try {
					executor.execute(manager, new ChildEvent());
				} catch (EventException exception) {
					throw new AssertionError(exception);
				}
			}
		};
		manager.register(later);
		manager.register(first);
		manager.register(child);
		executor.execute(manager, new ParentEvent());
		assertEquals(Arrays.asList("first", "child", "later"), calls);
		calls.clear();
		executor.execute(manager, new ParentEvent());
		executor.execute(manager, new ChildEvent());
		assertEquals(Collections.singletonList("first"), calls);
	}

	@Test
	public void emptyRouteCanBeSubscribedAndInvalidatedRepeatedly() throws Exception {
		EventManager manager = new EventManager();
		EventExecutor executor = executor(manager);
		AtomicInteger calls = new AtomicInteger();
		EventManager.EventObserver observer = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 0) {
			@Override
			protected void onEvent(Event event) {
				calls.incrementAndGet();
			}
		};
		for (int i = 0; i < 3; i++) {
			executor.execute(manager, new ParentEvent());
			assertEquals(i, calls.get());
			manager.register(observer);
			manager.register(observer);
			executor.execute(manager, new ParentEvent());
			assertEquals(i + 1, calls.get());
			manager.unregister(observer);
		}
	}

	@Test
	public void failedDeferredRegistrationRetriesWithoutLosingTheRoute() throws Exception {
		EventManager manager = new EventManager();
		EventExecutor executor = executor(manager);
		AtomicInteger calls = new AtomicInteger();
		RuntimeException failure = new RuntimeException("temporary failure");
		EventManager.EventObserver replacement = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 0) {
			boolean failOnce = true;

			@Override
			public int hashCode() {
				if (failOnce) {
					failOnce = false;
					throw failure;
				}
				return super.hashCode();
			}

			@Override
			protected void onEvent(Event event) {
				calls.incrementAndGet();
			}
		};
		manager.register(new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 1) {
			@Override
			protected void onEvent(Event event) {
				manager.unregister(this);
				manager.register(replacement);
			}
		});
		try {
			executor.execute(manager, new ParentEvent());
			fail("Expected deferred registration failure");
		} catch (RuntimeException thrown) {
			assertSame(failure, thrown);
		}
		executor.execute(manager, new ParentEvent());
		assertEquals(0, calls.get());
		executor.execute(manager, new ParentEvent());
		assertEquals(1, calls.get());
	}

	@Test
	public void overlappingDispatchDefersChangesUntilBothReadersFinish() throws Exception {
		checkOverlap(0);
		checkOverlap(1);
	}

	private static void checkOverlap(int firstToFinish) throws Exception {
		EventManager manager = new EventManager();
		EventExecutor executor = executor(manager);
		AtomicInteger calls = new AtomicInteger(), replacements = new AtomicInteger();
		CountDownLatch[] entered = {new CountDownLatch(1), new CountDownLatch(1)};
		CountDownLatch[] release = {new CountDownLatch(1), new CountDownLatch(1)};
		EventManager.EventObserver original = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 0,
				Collections.singletonList(ChildEvent.class)) {
			@Override
			protected void onEvent(Event event) {
				int i = calls.getAndIncrement();
				if (i < 2) {
					entered[i].countDown();
					try {
						assertTrue(release[i].await(10, TimeUnit.SECONDS));
					} catch (InterruptedException e) {
						throw new AssertionError(e);
					}
				}
			}
		};
		EventManager.EventObserver replacement = new EventManager.EventObserver(ParentEvent.class, EventPriority.NORMAL, 0) {
			@Override
			protected void onEvent(Event event) {
				replacements.incrementAndGet();
			}
		};
		manager.register(original);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			List<Future<?>> readers = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				Event event = i == 0 ? new ParentEvent() : new ChildEvent();
				readers.add(pool.submit(() -> {
					executor.execute(manager, event);
					return null;
				}));
				assertTrue(entered[i].await(5, TimeUnit.SECONDS));
				// Exercise promotion by a writer as well as by a second reader.
				if (i == firstToFinish) {
					manager.unregister(original);
					// Historical ordering drains removals before additions.
					manager.register(replacement);
					manager.unregister(replacement);
				}
			}
			release[firstToFinish].countDown();
			readers.get(firstToFinish).get(5, TimeUnit.SECONDS);
			executor.execute(manager, new ParentEvent());
			assertEquals(3, calls.get());
			assertEquals(0, replacements.get());
			release[1 - firstToFinish].countDown();
			readers.get(1 - firstToFinish).get(5, TimeUnit.SECONDS);
			executor.execute(manager, new ParentEvent());
			executor.execute(manager, new ChildEvent());
			assertEquals(3, calls.get());
			assertEquals(1, replacements.get());
		} finally {
			for (CountDownLatch latch : release) latch.countDown();
			pool.shutdownNow();
		}
	}
}
