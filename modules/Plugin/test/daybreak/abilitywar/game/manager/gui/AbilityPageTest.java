package daybreak.abilitywar.game.manager.gui;

import org.bukkit.inventory.Inventory;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.junit.Assert.*;

public class AbilityPageTest {

	@Test
	public void slicesPreserveSlotOrderAndStopAtTheEndOfTheRequestedPage() {
		for (int pageSize : new int[]{27, 36}) {
			for (int count : new int[]{0, 1, 27, 36, 37, 54, 72, 217}) {
				final List<Integer> all = IntStream.range(0, count).boxed().collect(Collectors.toList());
				for (int page = 1; page <= count / pageSize + 2; page++) {
					final int first = Math.min(count, (page - 1) * pageSize);
					final int end = Math.min(count, first + pageSize);
					final AtomicInteger visited = new AtomicInteger();
					final Iterable<Integer> source = () -> new Iterator<Integer>() {
						@Override public boolean hasNext() { return visited.get() < all.size(); }
						@Override public Integer next() { return all.get(visited.getAndIncrement()); }
					};
					assertEquals(all.subList(first, end), AbilityPage.slice(source, page, pageSize));
					assertEquals(end, visited.get());
				}
			}
		}
	}

	@Test
	public void registrationReplacementOrReorderingInvalidatesTheSnapshot() {
		final String first = "first", second = "second";
		final List<String> saved = Arrays.asList(first, second);
		assertTrue(AbilityPage.sameOrder(saved, new ArrayList<>(saved)));
		assertFalse(AbilityPage.sameOrder(saved, Arrays.asList(first, new String(second))));
		assertFalse(AbilityPage.sameOrder(saved, Arrays.asList(second, first)));
		assertFalse(AbilityPage.sameOrder(saved, Collections.singletonList(first)));
	}

	@Test
	public void bothPassesRenderOnlyTheVisibleSnapshotInTheSameSlots() {
		final List<Runnable> scheduled = new ArrayList<>();
		final InventoryRenderTask renderer = new InventoryRenderTask(task -> {
			scheduled.add(task);
			return null;
		});
		final List<Integer> slots = new ArrayList<>();
		final List<String> calls = new ArrayList<>();
		final List<Integer> entries = IntStream.range(0, 38).boxed().collect(Collectors.toList());
		AbilityPage.render(renderer, inventory(slots), entries, 2, (entry, resolved) -> {
			calls.add(entry + "/" + resolved);
			return null;
		});
		assertEquals(Arrays.asList("36/false", "37/false"), calls);
		entries.clear();
		scheduled.get(0).run();
		assertEquals(Arrays.asList("36/false", "37/false", "36/true", "37/true"), calls);
		assertEquals(Arrays.asList(0, 1, 0, 1), slots);
	}

	@Test
	public void cancellationDuringExplanationStopsRenderingImmediately() {
		final List<Runnable> scheduled = new ArrayList<>();
		final InventoryRenderTask renderer = new InventoryRenderTask(task -> {
			scheduled.add(task);
			return null;
		});
		final List<Integer> slots = new ArrayList<>();
		final List<Integer> resolvedEntries = new ArrayList<>();
		AbilityPage.render(renderer, inventory(slots), Arrays.asList(1, 2), 1, (entry, resolved) -> {
			if (resolved) {
				resolvedEntries.add(entry);
				renderer.cancel();
			}
			return null;
		});
		scheduled.get(0).run();
		assertEquals(Collections.singletonList(1), resolvedEntries);
		assertEquals(Arrays.asList(0, 1), slots);
	}

	private static Inventory inventory(List<Integer> slots) {
		return (Inventory) Proxy.newProxyInstance(Inventory.class.getClassLoader(), new Class<?>[]{Inventory.class}, (proxy, method, args) -> {
			if (!method.getName().equals("setItem")) throw new AssertionError(method);
			slots.add((Integer) args[0]);
			return null;
		});
	}

}
