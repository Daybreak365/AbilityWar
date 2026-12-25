package daybreak.abilitywar.utils.base.math.geometry;

import daybreak.abilitywar.utils.base.collect.Pair;
import daybreak.abilitywar.utils.base.math.FastMath;
import org.bukkit.Location;
import org.bukkit.util.Vector;

public class Wing extends Shape {

	private static final double space = 0.2;

	private Wing(final boolean[][] shape, final boolean inverted) {
		super(shape.length * (shape.length > 0 ? shape[0].length : 0));

		final int lines = shape.length;
		for (int i = 0; i < lines; i++) {
			boolean[] line = shape[i];
			final int points = line.length;
			for (int j = 0; j < points; j++) {
				if (line[j]) {
					add(new Vector(space * (inverted ? -(points - j) : (points - j)), space * (lines - i), 0));
				}
			}
		}
	}

	private Wing(int amount) {
		super(amount);
	}

	public static Pair<Wing, Wing> of(boolean[][] shape) {
		return Pair.of(new Wing(shape, false), new Wing(shape, true));
	}

	/** Same coordinates as clone().rotateAroundAxisY(angle).toLocations(center), without copying the wing. */
	public Location[] rotatedLocations(Location center, double angle) {
		if (angle < 0) angle = 360 + (angle % 360.0);
		final double radians = Math.toRadians(angle), sin = FastMath.sin(radians), cos = FastMath.cos(radians);
		final Location[] points = new Location[size()];
		for (int i = 0; i < points.length; i++) {
			final Vector v = get(i);
			final double x = v.getX(), z = v.getZ();
			points[i] = center.clone().add(cos * x + sin * z, v.getY(), -sin * x + cos * z);
		}
		return points;
	}

	@Override
	public Wing clone() {
		Wing wing = new Wing(size());
		for (Vector vector : this) {
			wing.add(vector.clone());
		}
		return wing;
	}

}
