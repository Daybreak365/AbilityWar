package daybreak.abilitywar.utils.base.minecraft.block;

import daybreak.abilitywar.utils.base.minecraft.version.ServerVersion;
import daybreak.abilitywar.utils.library.BlockX;
import daybreak.abilitywar.utils.library.MaterialX;
import org.bukkit.Material;
import org.bukkit.block.Block;
import org.bukkit.block.BlockFace;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Temporary terrain made by Yeti and Absolute Zero. */
public final class SnowTerrain {
	private final Map<Block, Change> changes = new LinkedHashMap<>();

	// Paper lazily builds its block data and state registries on first access.
	// Only use unplaced templates at startup. Never load a chunk or write to the world.
	private static volatile SnowWriter prepared;

	public static void prepare() {
		if (prepared != null || ServerVersion.getVersion() < 20) return;
		try {
			Class.forName(Blocks.class.getName());
			prepared = new PaperSnowWriter();
		} catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
			prepared = null;
		}
	}

	private interface SnowWriter {
		void place(Block block, boolean layer);
	}

	// Keep post-flattening API references out of the legacy class loader. Paper's
	// setType delegates to setBlockData(material.createBlockData(), true).
	private static final class PaperSnowWriter implements SnowWriter {
		private final org.bukkit.block.data.BlockData snow = Material.SNOW.createBlockData();
		private final org.bukkit.block.data.BlockData solid = Material.SNOW_BLOCK.createBlockData();

		PaperSnowWriter() throws ReflectiveOperationException {
			// This API was added after our compile-time Bukkit version.
			org.bukkit.block.data.BlockData.class.getMethod("createBlockState").invoke(solid);
		}

		@Override
		public void place(Block block, boolean layer) {
			block.setBlockData(layer ? snow : solid, true);
		}
	}

	private static final class Change {
		final IBlockSnapshot original;
		MaterialX replacement;

		Change(Block block) {
			original = Blocks.createSnapshot(block);
		}

		boolean stillPresent(Block block) {
			if (replacement == MaterialX.GREEN_WOOL) return replacement.compare(block);
			return replacement.getMaterial() == block.getType();
		}
	}

	public void cover(Block surface) {
		cover(surface, surface.getRelative(BlockFace.DOWN));
	}

	/** Yeti treats an existing layer as the surface, not the ground. */
	public void coverFloor(Block block) {
		Block below = block.getRelative(BlockFace.DOWN);
		if (below.getType() == Material.SNOW) cover(below);
		else cover(block, below);
	}

	private void cover(Block surface, Block ground) {
		Change groundChange = original(ground);
		Change surfaceChange = original(surface);

		MaterialX replacement;
		Material type = ground.getType();
		if (type == Material.WATER) {
			replacement = MaterialX.PACKED_ICE;
		} else if (type == Material.LAVA) {
			replacement = MaterialX.OBSIDIAN;
		} else if (isLeaf(ground, type)) {
			replacement = MaterialX.GREEN_WOOL;
		} else {
			replacement = MaterialX.SNOW_BLOCK;
		}
		groundChange.replacement = replacement;
		changes.put(ground, groundChange);
		final SnowWriter writer = prepared;
		if (writer != null && replacement == MaterialX.SNOW_BLOCK) writer.place(ground, false);
		else BlockX.setType(ground, replacement);
		surfaceChange.replacement = MaterialX.SNOW;
		changes.put(surface, surfaceChange);
		if (writer != null) writer.place(surface, true);
		else surface.setType(Material.SNOW);
	}

	private static boolean isLeaf(Block ground, Material type) {
		if (ServerVersion.getVersion() < 13) {
			// Legacy leaf species share a Material and are distinguished by data.
			return MaterialX.ACACIA_LEAVES.compare(ground) || MaterialX.BIRCH_LEAVES.compare(ground)
					|| MaterialX.DARK_OAK_LEAVES.compare(ground) || MaterialX.JUNGLE_LEAVES.compare(ground)
					|| MaterialX.OAK_LEAVES.compare(ground) || MaterialX.SPRUCE_LEAVES.compare(ground);
		}
		return type == MaterialX.ACACIA_LEAVES.getMaterial() || type == MaterialX.BIRCH_LEAVES.getMaterial()
				|| type == MaterialX.DARK_OAK_LEAVES.getMaterial() || type == MaterialX.JUNGLE_LEAVES.getMaterial()
				|| type == MaterialX.OAK_LEAVES.getMaterial() || type == MaterialX.SPRUCE_LEAVES.getMaterial();
	}

	private Change original(Block block) {
		Change change = changes.get(block);
		return change != null ? change : new Change(block);
	}

	public void restore() {
		// Check ownership before restoring supporting blocks can dislodge the snow above them.
		List<IBlockSnapshot> originals = new ArrayList<>();
		changes.forEach((block, change) -> {
			if (change.stillPresent(block)) originals.add(change.original);
		});
		originals.forEach(IBlockSnapshot::apply);
		changes.clear();
	}
}
