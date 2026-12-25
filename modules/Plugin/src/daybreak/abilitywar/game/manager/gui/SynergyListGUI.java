package daybreak.abilitywar.game.manager.gui;

import com.google.common.collect.Table.Cell;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration;
import daybreak.abilitywar.game.list.mix.synergy.SynergyFactory;
import daybreak.abilitywar.game.manager.gui.tip.AbilityTipGUI;
import daybreak.abilitywar.utils.base.minecraft.item.builder.ItemBuilder;
import daybreak.abilitywar.utils.library.MaterialX;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.util.Comparator;
import java.util.Set;
import java.util.TreeSet;

public class SynergyListGUI implements Listener, PagedGUI {

	private static final ItemStack PREVIOUS_PAGE = new ItemBuilder(MaterialX.ARROW)
			.displayName(ChatColor.AQUA + "이전 페이지")
			.build();

	private static final ItemStack NEXT_PAGE = new ItemBuilder(MaterialX.ARROW)
			.displayName(ChatColor.AQUA + "다음 페이지")
			.build();

	private static final Set<Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration>> synergies = new TreeSet<>(new Comparator<Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration>>() {
		@Override
		public int compare(Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration> o1, Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration> o2) {
			return String.CASE_INSENSITIVE_ORDER.compare(o1.getValue().getManifest().name(), o2.getValue().getManifest().name());
		}
	});

	private static void checkCache() {
		final Set<Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration>> cellSet = SynergyFactory.cellSet();
		if (synergies.size() == cellSet.size()) return;
		synergies.clear();
		synergies.addAll(cellSet);
	}

	private final Plugin plugin;
	private final Player player;
	private int currentPage = 1;
	private Inventory gui;
	private final InventoryRenderTask renderTask;

	@Override
	public int getCurrentPage() {
		return currentPage;
	}

	public SynergyListGUI(Player player, Plugin plugin) {
		this.plugin = plugin;
		this.player = player;
		this.renderTask = new InventoryRenderTask(plugin);
		Bukkit.getPluginManager().registerEvents(this, plugin);
		checkCache();
	}

	@Override
	public void openGUI(int page) {
		renderTask.cancel();
		int maxPage = ((synergies.size() - 1) / 36) + 1;
		if (maxPage < page) page = 1;
		if (page < 1) page = 1;
		gui = Bukkit.createInventory(null, 54, "§0시너지 목록");
		this.currentPage = page;
		AbilityPage.render(renderTask, gui, synergies, page, (cell, resolved) -> AbilityPage.listItem(
				resolved ? new ItemStack(Material.IRON_BLOCK) : MaterialX.WHITE_STAINED_GLASS.createItem(),
				cell.getValue(), resolved, AbilityPage.combination(cell.getRowKey(), cell.getColumnKey())));

		if (page > 1) {
			gui.setItem(48, PREVIOUS_PAGE);
		}

		if (page != maxPage) {
			gui.setItem(50, NEXT_PAGE);
		}

		final ItemStack stack = new ItemStack(Material.PAPER, 1);
		final ItemMeta meta = stack.getItemMeta();
		meta.setDisplayName("§6페이지 §e" + page + " §6/ §e" + maxPage);
		stack.setItemMeta(meta);
		gui.setItem(49, stack);

		player.openInventory(gui);
	}

	@EventHandler
	private void onInventoryClose(InventoryCloseEvent e) {
		if (e.getInventory().equals(this.gui)) {
			renderTask.cancel();
			HandlerList.unregisterAll(this);
		}
	}

	@EventHandler
	private void onQuit(PlayerQuitEvent e) {
		if (e.getPlayer().getUniqueId().equals(player.getUniqueId())) {
			renderTask.cancel();
			HandlerList.unregisterAll(this);
		}
	}

	@EventHandler
	private void onInventoryClick(InventoryClickEvent e) {
		if (e.getInventory().equals(gui)) {
			e.setCancelled(true);
			final ItemStack currentItem = e.getCurrentItem();
			if (currentItem != null && currentItem.hasItemMeta() && currentItem.getItemMeta().hasDisplayName()) {
				final String displayName = ChatColor.stripColor(currentItem.getItemMeta().getDisplayName());
				if (currentItem.getType() == Material.IRON_BLOCK || MaterialX.WHITE_STAINED_GLASS.compare(currentItem)) {
					final AbilityRegistration registration = AbilityFactory.getByName(displayName);
					if (registration != null) {
						new AbilityTipGUI(player, registration, this, plugin).openGUI(1);
					}
				} else {
					if (displayName.equals("이전 페이지")) {
						openGUI(currentPage - 1);
					} else if (displayName.equals("다음 페이지")) {
						openGUI(currentPage + 1);
					}
				}
			}
		}
	}

}