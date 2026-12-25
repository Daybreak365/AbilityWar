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
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Set;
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
		observers.get(observer.eventPriority).register(observer);
	}

	public void unregister(final EventObserver observer) {
		observers.get(observer.eventPriority).unregister(observer);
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

	// Existing diagnostic plugins inspect the per-priority Map of multimaps.
	// It remains the single source of truth for registration and ordering.
	private class Observers extends HashMap<Class<? extends Event>, SetMultimap<Integer, EventObserver>> implements EventExecutor {
		private final Map<Class<? extends Event>, EventObserver[]> snapshots = new HashMap<>();
		private final EventPriority eventPriority;

		private Observers(final EventPriority eventPriority) {
			this.eventPriority = eventPriority;
		}

		private int iterations = 0;
		private final List<EventObserver> toRegister = new LinkedList<>(), toUnregister = new LinkedList<>();
		private final Set<Class<? extends Event>> registeredEvents = new HashSet<>();

		@NotNull
		public SetMultimap<Integer, EventObserver> getNotNull(final Class<? extends Event> key) {
			return computeIfAbsent(key, type -> MultimapBuilder.treeKeys().hashSetValues().build());
		}

		// Async chat and synchronous dispatch can overlap. Never hold this
		// lock while invoking an addon. Nested events see the original routes.
		private synchronized EventObserver[] begin(Class<? extends Event> type) {
			EventObserver[] snapshot = snapshots.get(type);
			if (snapshot == null) {
				final SetMultimap<Integer, EventObserver> entries = get(type);
				if (entries == null) return null;
				snapshot = entries.values().toArray(new EventObserver[entries.size()]);
				snapshots.put(type, snapshot);
			}
			iterations++;
			return snapshot;
		}

		private synchronized void iterationEnded() {
			if (--iterations == 0 && (!toUnregister.isEmpty() || !toRegister.isEmpty())) {
				for (final Iterator<EventObserver> iterator = toUnregister.iterator(); iterator.hasNext();) {
					unregister0(iterator.next());
					iterator.remove();
				}
				for (final Iterator<EventObserver> iterator = toRegister.iterator(); iterator.hasNext();) {
					register0(iterator.next());
					iterator.remove();
				}
			}
		}

		private synchronized void register(final EventObserver observer) {
			if (iterations != 0) {
				toRegister.add(observer);
				return;
			}
			register0(observer);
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
			if (getNotNull(eventClass).put(observer.priority, observer)) snapshots.remove(eventClass);
		}

		private synchronized void unregister(final EventObserver observer) {
			if (iterations != 0) {
				toUnregister.add(observer);
				return;
			}
			unregister0(observer);
		}

		private void unregister0(final EventObserver observer) {
			unregister1(observer.eventClass, observer);
			for (Class<? extends Event> child : observer.childs) {
				unregister1(child, observer);
			}
		}

		private void unregister1(final Class<? extends Event> eventClass, final EventObserver observer) {
			final SetMultimap<Integer, EventObserver> entries = get(eventClass);
			if (entries != null && entries.remove(observer.priority, observer)) snapshots.remove(eventClass);
		}

		@Override
		public void execute(@NotNull Listener listener, @NotNull Event event) {
			final EventObserver[] snapshot = begin(event.getClass());
			if (snapshot == null) return;
			try {
				for (EventObserver observer : snapshot) observer.onEvent(event);
			} finally {
				iterationEnded();
			}
		}

	}

}
