package daybreak.abilitywar.game;

import com.google.common.collect.MultimapBuilder;
import com.google.common.collect.SetMultimap;
import daybreak.abilitywar.utils.base.Hashes;

import java.util.ArrayList;
import java.util.List;

/** Keep the historical chunk conversion and hash buckets, including collisions.
 * Callers (including addons) can move entities while visiting a snapshot. */
final class CustomEntityIndex<E> {

	private final SetMultimap<Integer, E> buckets = MultimapBuilder.hashKeys().hashSetValues().build();

	static int key(double x, double z) {
		return Hashes.hashCode((int) x >> 4, (int) z >> 4);
	}

	int add(E entity, double x, double z) {
		final int key = key(x, z);
		buckets.put(key, entity);
		return key;
	}

	int move(E entity, int previous, double x, double z) {
		final int next = key(x, z);
		if (previous != next) {
			buckets.remove(previous, entity);
			buckets.put(next, entity);
		}
		return next;
	}

	void remove(E entity, int key) {
		buckets.remove(key, entity);
	}

	List<E> snapshot(int chunkX, int chunkZ) {
		return new ArrayList<>(buckets.get(Hashes.hashCode(chunkX, chunkZ)));
	}
}
