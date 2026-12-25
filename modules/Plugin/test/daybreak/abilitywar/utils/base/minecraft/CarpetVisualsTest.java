package daybreak.abilitywar.utils.base.minecraft;

import daybreak.abilitywar.utils.base.math.LocationUtil;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.util.Vector;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class CarpetVisualsTest {

	@Test
	public void targetOrderRecipientsAndAnglesMatchPerViewerCalculation() {
		final Location eye = new Location(null, -10.25, 80.5, 1.25);
		final List<Player> viewers = new ArrayList<>();
		final List<LivingEntity> targets = new ArrayList<>();
		final AtomicInteger reads = new AtomicInteger();
		for (int i = 0; i < 30; i++) viewers.add(proxy(Player.class, "getEyeLocation", eye));
		for (int i = 0; i < 15; i++) {
			// Include vertical, coincident and oblique directions.
			final Location from = eye.clone().add(i < 3 ? 0 : -i, i - 1, i < 3 ? 0 : i * 0.25);
			targets.add((LivingEntity) Proxy.newProxyInstance(LivingEntity.class.getClassLoader(),
					new Class<?>[]{LivingEntity.class}, (proxy, method, args) -> {
						if (!method.getName().equals("getEyeLocation")) throw new AssertionError(method);
						reads.incrementAndGet();
						return from.clone();
					}));
		}
		final AtomicInteger sends = new AtomicInteger();
		final CarpetTrail.Rotation rotation = (viewer, target, yaw, pitch) -> {
			final int n = sends.getAndIncrement();
			final int i = (n / viewers.size()) % targets.size();
			assertSame(viewers.get(n % viewers.size()), viewer);
			assertSame(targets.get(i), target);
			final Location from = eye.clone().add(i < 3 ? 0 : -i, i - 1, i < 3 ? 0 : i * 0.25);
			final Vector expected = eye.toVector().subtract(from.toVector());
			assertEquals(Float.floatToIntBits(LocationUtil.getYaw(expected)), Float.floatToIntBits(yaw));
			assertEquals(Float.floatToIntBits(LocationUtil.getPitch(expected)), Float.floatToIntBits(pitch));
		};
		for (int tick = 0; tick < 20; tick++) CarpetTrail.facePlayer(eye, targets, viewers, rotation);
		assertEquals(9000, sends.get());
		assertEquals(300, reads.get());
	}

	@Test
	public void closedRingKeepsEveryPointAndSamplesNewHeightsNextFrame() {
		final World world = proxy(World.class, "isChunkLoaded", true);
		for (int radius : new int[]{7, 10}) {
			final List<Vector> offsets = new ArrayList<>();
			for (int i = 1; i <= 101; i++) {
				final double angle = i * Math.PI * 2 / 100;
				offsets.add(new Vector(radius * Math.cos(angle), 0, radius * Math.sin(angle)));
			}
			for (double x : new double[]{-16.5, -0.5, 0.5, 15.5}) {
				final Location center = new Location(world, x, 64.125, -0.5, 42f, -15f);
				for (int frame = 0; frame < 2; frame++) {
					final int height = 69 + frame;
					final AtomicInteger samples = new AtomicInteger();
					final Location[] points = GroundRing.sample(center, offsets, (w, y, bx, bz) -> {
						assertSame(world, w);
						assertEquals(64.125, y, 0);
						samples.incrementAndGet();
						return height + bx - bz;
					});
					assertEquals(radius == 7 ? 56 : 64, samples.get());
					assertEquals(101, points.length);
					for (int i = 0; i < points.length; i++) {
						final Location expected = center.clone().add(offsets.get(i));
						expected.setY(height + expected.getBlockX() - expected.getBlockZ() + 0.1);
						assertEquals(expected.getX(), points[i].getX(), 0);
						assertEquals(expected.getY(), points[i].getY(), 0);
						assertEquals(expected.getZ(), points[i].getZ(), 0);
						assertEquals(expected.getYaw(), points[i].getYaw(), 0);
						assertEquals(expected.getPitch(), points[i].getPitch(), 0);
					}
					assertEquals(64.125, center.getY(), 0);
				}
			}
		}
	}

	@Test
	public void possibleChunkLoadForcesResamplingOfFirstColumn() {
		final World world = proxy(World.class, "isChunkLoaded", false);
		final AtomicInteger height = new AtomicInteger();
		final Location[] points = GroundRing.sample(new Location(world, -0.5, 20, 1),
				Arrays.asList(new Vector(), new Vector(1, 0, 0), new Vector()),
				(w, y, bx, bz) -> height.incrementAndGet());
		assertEquals(3.1, points[2].getY(), 0);
	}

	private static <T> T proxy(Class<T> type, String expected, Object value) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
			if (!method.getName().equals(expected)) throw new AssertionError(method);
			return value;
		}));
	}
}
