package daybreak.abilitywar.game.module;

import com.google.common.collect.MultimapBuilder;
import com.google.common.collect.SetMultimap;
import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.utils.base.reflect.ReflectionUtil.FieldUtil;
import org.bukkit.Bukkit;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.EventExecutor;
import org.jetbrains.annotations.NotNull;

import java.lang.reflect.Field;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

@ModuleBase(EventManager.class)
public final class EventManager implements ListenerModule {

	private final Map<EventPriority, Observers> observers = new EnumMap<>(EventPriority.class);

	public EventManager() {
		for (EventPriority priority : EventPriority.values()) {
			observers.put(priority, new Observers(priority));
		}
	}

	private static final ClassValue<Class<? extends Event>> HANDLER_OWNER = new ClassValue<Class<? extends Event>>() {
		@Override
		protected Class<? extends Event> computeValue(Class<?> type) {
			for (Field field : FieldUtil.getAllFields(type, HandlerList.class)) {
				return field.getDeclaringClass().asSubclass(Event.class);
			}
			return null;
		}
	};

	public void register(final EventObserver observer) {
		observers.get(observer.eventPriority).change(observer, true);
	}

	public void unregister(final EventObserver observer) {
		observers.get(observer.eventPriority).change(observer, false);
	}

	public abstract static class EventObserver {

		protected final Class<? extends Event> eventClass;
		protected final EventPriority eventPriority;
		protected final int priority;
		protected final List<Class<? extends Event>> childs;

		public EventObserver(final Class<? extends Event> eventClass, final EventPriority eventPriority, final int priority, final List<Class<? extends Event>> childs) {
			this.eventClass = eventClass;
			this.eventPriority = eventPriority;
			this.priority = priority;
			this.childs = childs.isEmpty() ? childs : childs.stream().filter(eventClass::isAssignableFrom).distinct().collect(Collectors.toList());
		}

		public EventObserver(final Class<? extends Event> eventClass, final EventPriority eventPriority, final int priority) {
			this(eventClass, eventPriority, priority, Collections.emptyList());
		}

		protected abstract void onEvent(Event event);

	}

	// Absent means no listeners. STALE means the first dispatch should
	// copy all subscriptions accumulated since the last snapshot.
	private static final EventObserver[] STALE = new EventObserver[0];

	// Existing diagnostic plugins inspect the per-priority Map of multimaps.
	// It remains the single source of truth for registration and ordering.
	private class Observers extends HashMap<Class<? extends Event>, SetMultimap<Integer, EventObserver>> implements EventExecutor {
		private final Map<Class<? extends Event>, EventObserver[]> snapshots = new ConcurrentHashMap<>();
		private final EventPriority eventPriority;

		private Observers(final EventPriority eventPriority) {
			this.eventPriority = eventPriority;
		}

		// The usual case is one synchronous event and no subscription changes.
		// The first overlapping dispatch or change adopts that reader under
		// this monitor. All readers then stay in SHARED until the last exits.
		private static final int SINGLE = -1, SHARED = -2;
		private final AtomicLong mode = new AtomicLong();
		private long generation;
		private int iterations, changes;
		private final List<EventObserver> toRegister = new LinkedList<>(), toUnregister = new LinkedList<>();
		private final Set<Class<? extends Event>> registeredEvents = new HashSet<>();

		@NotNull
		public SetMultimap<Integer, EventObserver> getNotNull(final Class<? extends Event> key) {
			return computeIfAbsent(key, type -> MultimapBuilder.treeKeys().hashSetValues().build());
		}

		private synchronized EventObserver[] refresh(Class<? extends Event> type) {
			final EventObserver[] current = snapshots.get(type);
			if (current != STALE) return current;
			final SetMultimap<Integer, EventObserver> entries = get(type);
			final EventObserver[] snapshot = entries.values().toArray(new EventObserver[entries.size()]);
			snapshots.put(type, snapshot);
			return snapshot;
		}

		// Only called under the monitor. Racing the single reader's exit
		// either adopts it here or observes it already completed.
		private void share() {
			if (mode.getAndSet(SHARED) == SINGLE) iterations++;
		}

		private synchronized void beginShared() {
			share();
			iterations++;
		}

		private synchronized void endShared() {
			if (--iterations == 0 && changes == 0) publish();
		}

		// Only the outermost mutation may publish an idle generation.
		// Registering with Bukkit or hashing addon observers can re-enter us.
		private void publish() {
			changes++;
			try {
				while (!toUnregister.isEmpty() || !toRegister.isEmpty()) {
					while (!toUnregister.isEmpty()) {
						unregister0(toUnregister.get(0));
						toUnregister.remove(0);
					}
					while (!toRegister.isEmpty()) {
						register0(toRegister.get(0));
						toRegister.remove(0);
					}
				}
				// A failed update stays queued for the next shared dispatch.
				mode.set(++generation & Long.MAX_VALUE);
			} finally {
				changes--;
			}
		}

		private synchronized void change(final EventObserver observer, boolean add) {
			share();
			if (iterations != 0) {
				(add ? toRegister : toUnregister).add(observer);
				return;
			}
			changes++;
			try {
				if (add) register0(observer);
				else unregister0(observer);
			} finally {
				if (--changes == 0) publish();
			}
		}

		private void register0(final EventObserver observer) {
			register1(observer.eventClass, observer);
			for (Class<? extends Event> child : observer.childs) {
				register1(child, observer);
			}
		}

		private void register1(final Class<? extends Event> eventClass, final EventObserver observer) {
			final Class<? extends Event> handlerDeclaringClass = HANDLER_OWNER.get(eventClass);
			if (handlerDeclaringClass != null && registeredEvents.add(handlerDeclaringClass)) {
				Bukkit.getPluginManager().registerEvent(handlerDeclaringClass, EventManager.this, this.eventPriority, this, AbilityWar.getPlugin());
			}
			if (getNotNull(eventClass).put(observer.priority, observer)) snapshots.put(eventClass, STALE);
		}

		private void unregister0(final EventObserver observer) {
			unregister1(observer.eventClass, observer);
			for (Class<? extends Event> child : observer.childs) {
				unregister1(child, observer);
			}
		}

		private void unregister1(final Class<? extends Event> eventClass, final EventObserver observer) {
			final SetMultimap<Integer, EventObserver> entries = get(eventClass);
			if (entries != null && entries.remove(observer.priority, observer)) {
				if (entries.isEmpty()) snapshots.remove(eventClass);
				else snapshots.put(eventClass, STALE);
			}
		}

		@Override
		public void execute(@NotNull Listener listener, @NotNull Event event) {
			final Class<? extends Event> type = event.getClass();
			final long stamp = mode.get();
			EventObserver[] snapshot = snapshots.get(type);
			// A nonnegative stamp identifies an idle generation. If it has
			// changed, a writer may have invalidated the optimistic lookup.
			if (stamp >= 0 && snapshot == null && mode.get() == stamp) return;
			final boolean single = stamp >= 0 && mode.compareAndSet(stamp, SINGLE);
			if (!single) beginShared();
			try {
				if (!single) snapshot = snapshots.get(type);
				if (snapshot == STALE) snapshot = refresh(type);
				if (snapshot != null) {
					for (EventObserver observer : snapshot) observer.onEvent(event);
				}
			} finally {
				if (!single || !mode.compareAndSet(SINGLE, stamp)) endShared();
			}
		}

	}

}
