package daybreak.abilitywar.game.list.changeability;

import org.junit.Test;

import static org.junit.Assert.*;

public class ChangeAbilityTitleTest {

	@Test
	public void normalFramesHaveTheOriginalColorCodesAndAreReused() {
		for (int count = 11; count > 0; count--) {
			final String frame = ChangeAbilityTitle.frame(count);
			assertEquals("count " + count, original(count), frame);
			assertSame(frame, ChangeAbilityTitle.frame(count));
		}
	}

	@Test
	public void arbitraryAddonCountsAreNeitherClampedNorUsedAsIndexes() {
		for (int count : new int[]{Integer.MIN_VALUE, -1, 0, 12, 13, 14, 1000, Integer.MAX_VALUE}) {
			assertEquals("count " + count, original(count), ChangeAbilityTitle.frame(count));
		}
	}

	private static String original(int count) {
		final String[] letters = {"", "", "능", "력", " ", "체", "인", "지", "!", "", ""};
		final StringBuilder title = new StringBuilder();
		for (int i = 0; i < letters.length; i++) {
			title.append(i >= 11 - count && i <= 13 - count ? "§d" : "§f").append(letters[i]);
		}
		return title.toString();
	}
}
