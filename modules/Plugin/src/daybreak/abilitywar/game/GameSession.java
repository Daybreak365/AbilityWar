package daybreak.abilitywar.game;

import daybreak.abilitywar.game.AbstractGame.GameTimer;
import daybreak.abilitywar.game.AbstractGame.GameUpdate;
import daybreak.abilitywar.game.AbstractGame.Observer;
import daybreak.abilitywar.game.module.Module;
import daybreak.abilitywar.game.module.ModuleBase;
import daybreak.abilitywar.utils.base.collect.ManagedIterationHashSet;

import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;

/**
 * One owner for the resources of a single game. The public game, participants
 * and timers retain their identity. Never publish this object as currentGame.
 */
final class GameSession {
	private final Map<Class<? extends Module>, Module> modules = new HashMap<>();
	private final Set<Observer> observers = new ManagedIterationHashSet<>();
	private final Set<GameTimer> timers = new ManagedIterationHashSet<>();
	private final Set<GameTimer> liveTimers = Collections.unmodifiableSet(timers);

	boolean started;
	boolean restricted = true;

	void attach(Observer observer) {
		observers.add(observer);
	}

	void detach(Observer observer) {
		observers.remove(observer);
	}

	void notifyObservers(GameUpdate update) {
		// Inventory close handlers may detach themselves during END.
		observers.forEach(observer -> observer.update(update));
	}

	<M extends Module> M addModule(M module) {
		final Class<? extends Module> type = module.getClass();
		final ModuleBase base = type.getAnnotation(ModuleBase.class);
		if (base == null || base.value() == Module.class) throw new IllegalStateException("There is no valid @ModuleBase for " + type.getName() + " module.");
		if (modules.containsKey(base.value())) throw new IllegalStateException("Module with " + base.value().getName() + " base is already registered.");
		// Modules can look themselves up from register().
		modules.put(base.value(), module);
		module.register();
		return module;
	}

	boolean hasModule(Class<? extends Module> type) {
		return modules.containsKey(type);
	}

	<M extends Module> M getModule(Class<M> type) {
		final Module module = modules.get(type);
		return module == null ? null : type.cast(module);
	}

	void unregisterModules() {
		for (final Iterator<Module> it = modules.values().iterator(); it.hasNext();) {
			it.next().unregister();
			it.remove();
		}
	}

	Set<GameTimer> getRunningTimers() {
		return liveTimers;
	}

	void track(GameTimer timer) {
		timers.add(timer);
	}

	void untrack(GameTimer timer) {
		timers.remove(timer);
	}

	void stopTimers(Class<? extends GameTimer> type) {
		timers.forEach(timer -> {
			if (type.isAssignableFrom(timer.getClass())) timer.stop(false);
		});
	}

	void stopTimers() {
		timers.forEach(timer -> timer.stop(true));
	}
}
