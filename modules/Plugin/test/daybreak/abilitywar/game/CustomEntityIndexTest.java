package daybreak.abilitywar.game;

import org.junit.Test;
import java.util.List;
import static org.junit.Assert.*;

public class CustomEntityIndexTest {
	@Test public void preserveTruncationBeforeBitShift() {
		assertEquals(CustomEntityIndex.key(-16, 0), CustomEntityIndex.key(-16.01, 0));
		assertEquals(CustomEntityIndex.key(0, 0), CustomEntityIndex.key(-0.5, 15.99));
		assertNotEquals(CustomEntityIndex.key(0, 0), CustomEntityIndex.key(16, 0));
	}

	@Test public void collisionsAndSnapshotMutationRetainLegacyVisibility() {
		CustomEntityIndex<String> index = new CustomEntityIndex<>();
		int first = index.add("a", 0, 31 * 16);
		int second = index.add("b", 16, 0);
		assertEquals(first, second);
		List<String> seen = index.snapshot(0, 31);
		assertEquals(2, seen.size());
		assertEquals(seen, index.snapshot(1, 0));
		index.move("a", first, -16.01, -0.5);
		index.remove("b", second);
		assertEquals(2, seen.size());
		assertTrue(index.snapshot(1, 0).isEmpty());
		index.snapshot(-1, 0).clear();
		assertEquals("a", index.snapshot(-1, 0).get(0));
	}
}
