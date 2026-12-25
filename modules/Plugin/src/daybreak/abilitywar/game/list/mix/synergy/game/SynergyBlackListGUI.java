package daybreak.abilitywar.game.list.mix.synergy.game;

import com.google.common.collect.Table.Cell;
import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration;
import daybreak.abilitywar.config.Configuration;
import daybreak.abilitywar.config.Configuration.Settings;
import daybreak.abilitywar.game.list.mix.synergy.SynergyFactory;
import daybreak.abilitywar.game.manager.AbilityList;
import daybreak.abilitywar.game.manager.gui.AbilityPage;
import daybreak.abilitywar.utils.base.logging.Logger;
import daybreak.abilitywar.utils.base.minecraft.item.builder.ItemBuilder;
import daybreak.abilitywar.utils.library.MaterialX;
import daybreak.abilitywar.utils.library.SoundLib;
import daybreak.abilitywar.utils.library.item.ItemLib;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.inventory.ClickType;
import org.bukkit.event.inventory.InventoryClickEvent;
import org.bukkit.event.inventory.InventoryCloseEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;

import java.io.IOException;
import java.util.Collection;
import java.util.Comparator;
import java.util.Set;
import java.util.TreeSet;
import java.util.logging.Level;

public class SynergyBlackListGUI implements Listener {

	private static final ItemStack PREVIOUS_PAGE = new ItemBuilder(MaterialX.ARROW)
			.displayName(ChatColor.AQUA + "이전 페이지")
			.build();

	private static final ItemStack NEXT_PAGE = new ItemBuilder(MaterialX.ARROW)
			.displayName(ChatColor.AQUA + "다음 페이지")
			.build();

	private static final Logger logger = Logger.getLogger(SynergyBlackListGUI.class.getName());

	private static final Set<Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration>> synergies = new TreeSet<>(new Comparator<Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration>>() {
		@Override
		public int compare(Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration> o1, Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration> o2) {
			return String.CASE_INSENSITIVE_ORDER.compare(o1.getValue().getManifest().name(), o2.getValue().getManifest().name());
		}
	});

	private final Player player;
	private int playerPage = 1;
	private Inventory gui;

	public SynergyBlackListGUI(Player player, Plugin Plugin) {
		this.player = player;
		Bukkit.getPluginManager().registerEvents(this, Plugin);
		checkCache();
	}

	private static void checkCache() {
		final Set<Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration>> cellSet = SynergyFactory.cellSet();
		if (synergies.size() == cellSet.size()) return;
		synergies.clear();
		synergies.addAll(cellSet);
	}

	public Set<String> getAbilityNames() {
		Set<String> set = new TreeSet<>();
		set.addAll(AbilityList.nameValues());
		set.addAll(Settings.getBlackList());
		return set;
	}

	public void openGUI(int page) {
		int maxPage = ((synergies.size() - 1) / 27) + 1;
		if (maxPage < page) page = 1;
		if (page < 1) page = 1;
		gui = Bukkit.createInventory(null, 36, "§c§l✖ §8§l시너지 블랙리스트 §c§l✖");
		playerPage = page;
		final Set<String> blacklist = Settings.getBlackList();
		int slot = 0;
		for (Cell<AbilityRegistration, AbilityRegistration, AbilityRegistration> cell : AbilityPage.slice(synergies, page, 27)) {
			final AbilityRegistration synergy = cell.getValue();
			final String name = synergy.getManifest().name();
			gui.setItem(slot++, AbilityPage.blacklistItem(name, synergy, blacklist.contains(name),
					AbilityPage.combination(cell.getRowKey(), cell.getColumnKey())));
		}

		if (page > 1) gui.setItem(30, PREVIOUS_PAGE);
		if (page != maxPage) gui.setItem(32, NEXT_PAGE);

		final ItemStack stack = new ItemStack(Material.PAPER, 1);
		final ItemMeta meta = stack.getItemMeta();
		meta.setDisplayName("§6페이지 §e" + page + " §6/ §e" + maxPage);
		stack.setItemMeta(meta);
		gui.setItem(31, stack);

		player.openInventory(gui);
	}

	@EventHandler
	private void onInventoryClose(InventoryCloseEvent e) {
		if (e.getInventory().equals(this.gui)) {
			HandlerList.unregisterAll(this);
			try {
				Configuration.update();
			} catch (IOException | InvalidConfigurationException e1) {
				logger.log(Level.SEVERE, "콘피그를 업데이트하는 도중 오류가 발생하였습니다.");
			}
		}
	}

	@EventHandler
	private void onQuit(PlayerQuitEvent e) {
		if (e.getPlayer().getUniqueId().equals(player.getUniqueId())) {
			HandlerList.unregisterAll(this);
			try {
				Configuration.update();
			} catch (IOException | InvalidConfigurationException e1) {
				logger.log(Level.SEVERE, "콘피그를 업데이트하는 도중 오류가 발생하였습니다.");
			}
		}
	}

	@EventHandler
	private void onInventoryClick(InventoryClickEvent e) {
		if (e.getInventory().equals(gui)) {
			e.setCancelled(true);
			final ItemStack currentItem = e.getCurrentItem();
			if (currentItem != null && currentItem.hasItemMeta() && currentItem.getItemMeta().hasDisplayName()) {
				if (currentItem.getItemMeta().getDisplayName().equals(ChatColor.AQUA + "이전 페이지")) {
					openGUI(playerPage - 1);
				} else if (currentItem.getItemMeta().getDisplayName().equals(ChatColor.AQUA + "다음 페이지")) {
					openGUI(playerPage + 1);
				} else {
					if (ItemLib.WOOL.compareType(currentItem.getType())) {
						final String stripItemName = ChatColor.stripColor(currentItem.getItemMeta().getDisplayName());
						if (MaterialX.RED_WOOL.compare(currentItem)) {
							Settings.removeBlacklist(stripItemName);
							SoundLib.ENTITY_EXPERIENCE_ORB_PICKUP.playSound(player);
							openGUI(playerPage);
						} else if (MaterialX.LIME_WOOL.compare(currentItem)) {
							Settings.addBlacklist(stripItemName);
							SoundLib.BLOCK_ANVIL_LAND.playSound(player);
							openGUI(playerPage);
						}
					}
				}
			}
		}
	}

	private void blacklist(ClickType clickType, Collection<String> abilityNames) {
		if (clickType == ClickType.LEFT) {
			Settings.addBlacklist(abilityNames);
			SoundLib.BLOCK_ANVIL_LAND.playSound(player);
		} else if (clickType == ClickType.RIGHT) {
			Settings.removeBlacklist(abilityNames);
			SoundLib.ENTITY_EXPERIENCE_ORB_PICKUP.playSound(player);
		}
		openGUI(playerPage);
	}

}