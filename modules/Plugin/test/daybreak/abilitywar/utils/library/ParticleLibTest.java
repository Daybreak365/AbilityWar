package daybreak.abilitywar.utils.library;

import daybreak.abilitywar.utils.base.color.RGB;
import org.bukkit.Color;
import org.bukkit.Particle;
import org.junit.Test;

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
}
