package daybreak.abilitywar.utils.base.minecraft;

import daybreak.abilitywar.utils.base.math.LocationUtil;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.util.Vector;

import java.util.List;

/** Resolves a horizontal particle ring before its first particle is sent. */
public final class GroundRing {
	private GroundRing() {}

	public static Location[] sample(Location center, List<Vector> offsets) {
		return sample(center, offsets, LocationUtil::getFloorYAt);
	}

	interface Floor {
		int height(World world, double criterionY, int x, int z);
	}

	static Location[] sample(Location center, List<Vector> offsets, Floor floor) {
		final World world = center.getWorld();
		final Location[] points = new Location[offsets.size()];
		// Adjacent samples often share a column, as do the two ends of a closed ring.
		// Never carry a height across frames or across a possible chunk-load callback.
		boolean reuseFirst = true;
		int previousX = 0, previousZ = 0;
		for (int i = 0; i < points.length; i++) {
			final Location point = points[i] = center.clone().add(offsets.get(i));
			final int x = point.getBlockX(), z = point.getBlockZ();
			if (i > 0 && x == previousX && z == previousZ) {
				point.setY(points[i - 1].getY());
				continue;
			}
			if (i > 0 && reuseFirst && (x >> 4 != previousX >> 4 || z >> 4 != previousZ >> 4)) {
				reuseFirst = world.isChunkLoaded(x >> 4, z >> 4);
			}
			if (i > 0 && reuseFirst && x == points[0].getBlockX() && z == points[0].getBlockZ()) {
				point.setY(points[0].getY());
			} else {
				point.setY(floor.height(world, center.getY(), x, z) + 0.1);
			}
			previousX = x;
			previousZ = z;
		}
		return points;
	}
}
