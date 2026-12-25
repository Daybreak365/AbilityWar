package daybreak.abilitywar.utils.base.minecraft;

import daybreak.abilitywar.utils.base.math.FastMath;
import daybreak.abilitywar.utils.base.math.LocationUtil;
import daybreak.abilitywar.utils.base.math.LocationUtil.Locations;
import daybreak.abilitywar.utils.base.math.geometry.Line;
import daybreak.abilitywar.utils.base.minecraft.block.Blocks;
import daybreak.abilitywar.utils.base.minecraft.block.IBlockSnapshot;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import daybreak.abilitywar.utils.library.BlockX;
import daybreak.abilitywar.utils.library.MaterialX;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One cast's moving edge. The ability retains its own timers and block snapshots. */
public final class CarpetTrail {

	private final World world;
	private final double startY;
	private final Vector step;
	private final Locations edge = new Locations(6);
	private final Set<Long> visited = new HashSet<>();

	public CarpetTrail(Player player) {
		this.world = player.getWorld();
		final Location origin = player.getLocation();
		this.startY = origin.getY();
		this.step = origin.getDirection().normalize();
		final double right = Math.toRadians(90), left = right * 3;
		for (Vector offset : Line.between(origin, origin.clone().add(step), 2)) {
			edge.add(side(origin, offset, right));
			edge.add(side(origin, offset, left));
		}
		step.multiply(0.75);
	}

	private static Location side(Location origin, Vector offset, double angle) {
		final double x = offset.getX(), z = offset.getZ();
		final double cos = FastMath.cos(angle), sin = FastMath.sin(angle);
		return origin.clone().add(x * cos + z * sin, offset.getY(), -x * sin + z * cos);
	}

	public void advance(Map<Block, IBlockSnapshot> carpets, MaterialX material) {
		edge.add(step);
		for (Location point : edge) {
			final int x = point.getBlockX(), z = point.getBlockZ();
			if (!visited.add(((long) x << 32) | (z & 0xffffffffL))) continue;
			final Block block = world.getBlockAt(x, LocationUtil.getFloorYAt(world, startY, x, z), z);
			if (!carpets.containsKey(block)) {
				carpets.put(block, Blocks.createSnapshot(block));
				BlockX.setType(block, material);
			}
		}
	}

	public static void facePlayer(Player player, List<LivingEntity> targets) {
		if (targets.isEmpty()) return;
		facePlayer(player.getEyeLocation(), targets, Bukkit.getOnlinePlayers(), NMS::rotateHead);
	}

	interface Rotation {
		void send(Player viewer, LivingEntity target, float yaw, float pitch);
	}

	static void facePlayer(Location eye, List<LivingEntity> targets, Iterable<? extends Player> viewers, Rotation rotation) {
		final Vector direction = new Vector();
		for (LivingEntity target : targets) {
			final Location from = target.getEyeLocation();
			direction.setX(eye.getX() - from.getX()).setY(eye.getY() - from.getY()).setZ(eye.getZ() - from.getZ());
			final float yaw = LocationUtil.getYaw(direction), pitch = LocationUtil.getPitch(direction);
			// Same target-major send order, including players looking through their own eyes.
			for (Player viewer : viewers) rotation.send(viewer, target, yaw, pitch);
		}
	}
}
