package daybreak.abilitywar.game;

import org.junit.Test;

import static daybreak.abilitywar.game.StartSequence.Step.*;
import static org.junit.Assert.assertEquals;

public class StartSequenceTest {

	@Test
	public void standardAndWarShareTheSameProgressSeconds() {
		for (StartSequence sequence : new StartSequence[]{StartSequence.STANDARD, StartSequence.WAR}) {
			assertSteps(sequence,
					IDLE, ROSTER, IDLE, CREDITS, IDLE, DRAW, CONFIRMATION, IDLE, NOTICE, IDLE,
					COUNTDOWN, COUNTDOWN, COUNTDOWN, COUNTDOWN, COUNTDOWN, START, IDLE);
		}
	}

	@Test
	public void mixSkipsConfirmationAndStartsTwoSecondsEarlier() {
		assertSteps(StartSequence.MIX,
				IDLE, ROSTER, IDLE, CREDITS, IDLE, DRAW, NOTICE, IDLE,
				COUNTDOWN, COUNTDOWN, COUNTDOWN, COUNTDOWN, COUNTDOWN, START, IDLE);
	}

	private static void assertSteps(StartSequence sequence, StartSequence.Step... expected) {
		for (int seconds = 0; seconds < expected.length; seconds++) {
			assertEquals(sequence + " at " + seconds, expected[seconds], sequence.stepAt(seconds));
		}
		assertEquals(IDLE, sequence.stepAt(3600));
	}
}
