package daybreak.abilitywar.game;

import daybreak.abilitywar.game.AbstractGame.GameUpdate;
import daybreak.abilitywar.game.module.Module;
import daybreak.abilitywar.game.module.ModuleBase;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class GameSessionTest {
	private final GameSession session = new GameSession();
	private final List<String> trace = new ArrayList<>();

	@ModuleBase(Probe.class)
	private class Probe implements Module {
		@Override public void register() {
			assertSame(this, session.getModule(Probe.class));
			trace.add("register");
		}
		@Override public void unregister() {
			assertSame(this, session.getModule(Probe.class));
			trace.add("unregister");
		}
	}

	@Test public void moduleIsVisibleToBothHooksAndRemovedAfterUnregister() {
		Probe probe = new Probe();
		assertSame(probe, session.addModule(probe));
		assertThrows(IllegalStateException.class, () -> session.addModule(new Probe()));
		assertTrue(session.hasModule(Probe.class));
		session.unregisterModules();
		session.unregisterModules();
		assertFalse(session.hasModule(Probe.class));
		assertEquals(Arrays.asList("register", "unregister"), trace);
	}

	@Test public void eachSessionIsIndependentEvenAfterDeferredDetach() {
		GameSession next = new GameSession();
		session.attach(new AbstractGame.Observer() {
			@Override public void update(GameUpdate update) {
				trace.add(update.name());
				session.detach(this);
				session.attach(later -> trace.add("next " + later));
			}
		});
		session.started = true;
		session.restricted = false;
		session.notifyObservers(GameUpdate.START);
		session.notifyObservers(GameUpdate.END);
		next.notifyObservers(GameUpdate.START);
		assertTrue(next.restricted);
		assertFalse(next.started);
		assertEquals(Arrays.asList("START", "next END"), trace);
	}

	@Test public void inputThresholdUsesElapsedMillisecondsAcrossBothPaths() {
		assertFalse(ParticipantInput.ready(1000, 1249));
		assertTrue(ParticipantInput.ready(1000, 1250));
		assertFalse(ParticipantInput.ready(1000, 999));
	}
}
