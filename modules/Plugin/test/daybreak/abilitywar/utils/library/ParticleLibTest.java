package daybreak.abilitywar.utils.library;

import daybreak.abilitywar.utils.base.color.RGB;
import org.bukkit.Color;
import org.bukkit.Location;
import org.bukkit.Particle;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.*;

public class ParticleLibTest {
	@Test
	public void fixedColorsReuseSizeOneDustWithoutMixingDifferentColors() {
		final RGB color = RGB.of(255, 0, 30);
		final Particle.DustOptions first = (Particle.DustOptions) ParticleLib.REDSTONE.dustOptions(color);
		assertSame(first, ParticleLib.REDSTONE.dustOptions(color));
		assertEquals(color.getColor(), first.getColor());
		assertEquals(1.0F, first.getSize(), 0F);
		final Particle.DustOptions second = (Particle.DustOptions) ParticleLib.REDSTONE.dustOptions(RGB.BLACK);
		assertEquals(RGB.BLACK.getColor(), second.getColor());
		assertEquals(color.getColor(), first.getColor());
	}

	@Test
	public void addonsMaySupplyDynamicColorImplementations() {
		final RGB color = new RGB(1, 2, 3) {
			private int count;

			@Override
			public Color getColor() {
				return count++ == 0 ? Color.RED : Color.BLUE;
			}
		};
		assertEquals(Color.RED, ((Particle.DustOptions) ParticleLib.REDSTONE.dustOptions(color)).getColor());
		assertEquals(Color.BLUE, ((Particle.DustOptions) ParticleLib.REDSTONE.dustOptions(color)).getColor());
	}

	@Test
	public void alternatingImmutableColoursReuseBothOptions() {
		final RGB first = RGB.of(254, 69, 69), second = RGB.of(69, 122, 254);
		final Object red = ParticleLib.REDSTONE.dustOptions(first);
		final Object blue = ParticleLib.REDSTONE.dustOptions(second);
		for (int i = 0; i < 60; i++) {
			assertSame(red, ParticleLib.REDSTONE.dustOptions(RGB.of(254, 69, 69)));
			assertSame(blue, ParticleLib.REDSTONE.dustOptions(second));
		}
	}

	@Test
	public void frameKeepsLegacyOffsetsAndTargetsInOrderAndRechecksLiveVisibility() {
		final List<Object[]> calls = new ArrayList<>();
		final List<Object> receivers = new ArrayList<>();
		final World world = receiver(World.class, calls, receivers);
		final Player player = receiver(Player.class, calls, receivers);
		final Location first = new Location(world, -1.5, 64.1, 0), second = first.clone().add(1, 2, 3);
		final AtomicBoolean visible = new AtomicBoolean(true);
		final List<Boolean> checks = new ArrayList<>();
		final ParticleLib.ColouredParticle.Frame frame = ParticleLib.REDSTONE.new Frame(false, checkFile -> {
			checks.add(checkFile);
			return visible.get();
		});
		frame.spawnParticle(first, RGB.RED);
		visible.set(false);
		frame.spawnParticle(player, first, RGB.RED);
		visible.set(true);
		frame.spawnParticle(player, second, RGB.BLUE);
		assertEquals(Arrays.asList(true, false, false), checks);
		assertEquals(2, calls.size());
		assertSame(world, receivers.get(0));
		assertSame(player, receivers.get(1));
		assertArrayEquals(legacy(first, RGB.RED), calls.get(0));
		assertArrayEquals(legacy(second, RGB.BLUE), calls.get(1));
	}

	@Test
	public void eachNewDustFrameRefreshesOnceAndSendsEveryPointImmediately() {
		final List<Object[]> calls = new ArrayList<>();
		final List<Object> receivers = new ArrayList<>();
		final World world = receiver(World.class, calls, receivers);
		final Player player = receiver(Player.class, calls, receivers);
		final AtomicInteger refreshes = new AtomicInteger();
		for (int tick = 0; tick < 2; tick++) {
			final ParticleLib.ColouredParticle.Frame frame = ParticleLib.REDSTONE.new Frame(true, checkFile -> {
				if (checkFile) refreshes.incrementAndGet();
				return true;
			});
			for (int i = 0; i < 101; i++) {
				final Location point = new Location(world, i, tick + .1, -i);
				final RGB colour = (i & 1) == 0 ? RGB.RED : RGB.BLUE;
				if (tick == 0) frame.spawnParticle(point, colour);
				else frame.spawnParticle(player, point, colour);
				final int index = tick * 101 + i;
				assertSame(tick == 0 ? world : player, receivers.get(index));
				final Object[] args = calls.get(index);
				assertEquals(7, args.length);
				assertArrayEquals(new Object[]{Particle.REDSTONE, point, 0, 0d, 0d, 0d}, Arrays.copyOf(args, 6));
				final Particle.DustOptions dust = (Particle.DustOptions) args[6];
				assertEquals(colour.getColor(), dust.getColor());
				assertEquals(1.0F, dust.getSize(), 0F);
			}
		}
		assertEquals(2, refreshes.get());
		assertEquals(202, calls.size());
	}

	private static Object[] legacy(Location location, RGB colour) {
		return new Object[]{Particle.REDSTONE, location, 0, (double) colour.getRed(), (double) colour.getGreen(), (double) colour.getBlue(), null};
	}

	private static <T> T receiver(Class<T> type, List<Object[]> calls, List<Object> receivers) {
		return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (proxy, method, args) -> {
			if (!"spawnParticle".equals(method.getName())) throw new AssertionError(method);
			calls.add(args);
			receivers.add(proxy);
			return null;
		}));
	}
}
