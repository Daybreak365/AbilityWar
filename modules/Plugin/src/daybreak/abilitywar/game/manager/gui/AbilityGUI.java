package daybreak.abilitywar.game.manager.gui;

import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration;
import daybreak.abilitywar.config.Configuration.Settings.AprilSettings;
import daybreak.abilitywar.game.AbstractGame;
import daybreak.abilitywar.game.AbstractGame.GameUpdate;
import daybreak.abilitywar.game.AbstractGame.Observer;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.GameManager;
import daybreak.abilitywar.utils.base.Messager;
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

import java.util.Map;

/**
 * 능력 부여 GUI
 */
public class AbilityGUI implements Listener, Observer {

	private static final ItemStack PREVIOUS_PAGE = new ItemBuilder(MaterialX.ARROW)
			.displayName(ChatColor.AQUA + "이전 페이지")
			.build();

	private static final ItemStack NEXT_PAGE = new ItemBuilder(MaterialX.ARROW)
			.displayName(ChatColor.AQUA + "다음 페이지")
			.build();

	private static final ItemStack REMOVE_ABILITY = new ItemBuilder(MaterialX.BARRIER)
			.displayName(ChatColor.RED + "능력 제거")
			.build();

	private final Player player;
	private final AbstractGame owner;
	private boolean disposed;
	private final Participant target;

	public AbilityGUI(Player player, Participant target, AbstractGame game, Plugin plugin) {
		this.player = player;
		this.owner = game;
		this.renderTask = new InventoryRenderTask(plugin);
		this.target = target;
		game.attachObserver(this);
		Bukkit.getPluginManager().registerEvents(this, plugin);

		values = AbilityPage.byName();
	}

	public AbilityGUI(Player player, AbstractGame game, Plugin plugin) {
		this(player, null, game, plugin);
	}

	private final Map<String, AbilityRegistration> values;
	private int currentPage = 1;
	private Inventory abilityGUI;
	private final InventoryRenderTask renderTask;

	public void openGUI(int page) {
		renderTask.cancel();
		int maxPage = ((values.size() - 1) / 36) + 1;
		if (maxPage < page)
			page = 1;
		if (page < 1)
			page = 1;
		abilityGUI = Bukkit.createInventory(null, 54, "§c능력 부여");
		currentPage = page;
		AbilityPage.renderAssignment(renderTask, abilityGUI, values.values(), page, MaterialX.WHITE_STAINED_GLASS, Material.IRON_BLOCK);

		abilityGUI.setItem(45, REMOVE_ABILITY);

		if (page > 1) {
			abilityGUI.setItem(48, PREVIOUS_PAGE);
		}

		if (page != maxPage) {
			abilityGUI.setItem(50, NEXT_PAGE);
		}

		ItemStack stack = new ItemStack(Material.PAPER, 1);
		ItemMeta meta = stack.getItemMeta();
		meta.setDisplayName("§6페이지 §e" + page + " §6/ §e" + maxPage);
		stack.setItemMeta(meta);
		abilityGUI.setItem(49, stack);

		player.openInventory(abilityGUI);
	}

	@EventHandler
	private void onInventoryClose(InventoryCloseEvent e) {
		if (e.getInventory().equals(this.abilityGUI)) {
			dispose();
		}
	}

	@EventHandler
	private void onQuit(PlayerQuitEvent e) {
		if (e.getPlayer().getUniqueId().equals(player.getUniqueId())) {
			dispose();
		}
	}

	@EventHandler
	private void onInventoryClick(InventoryClickEvent e) {
		if (e.getInventory().equals(abilityGUI)) {
			final Player p = (Player) e.getWhoClicked();
			final ItemStack currentItem = e.getCurrentItem();
			e.setCancelled(true);
			if (currentItem != null && currentItem.hasItemMeta() && currentItem.getItemMeta().hasDisplayName()) {
				if (currentItem.getType().equals(Material.IRON_BLOCK) || MaterialX.WHITE_STAINED_GLASS.compare(currentItem)) {
					AbilityRegistration registration = values.get(ChatColor.stripColor(currentItem.getItemMeta().getDisplayName()));
					try {
						if (registration != null) {
							if (GameManager.isGameRunning()) {
								AbstractGame game = GameManager.getGame();
								if (target != null) {
									target.setAbility(registration.getAbilityClass());
									Bukkit.broadcastMessage("§e" + p.getName() + "§a님이 §f" + target.getPlayer().getName() + "§a님에게 능력을 임의로 부여하였습니다.");
								} else {
									for (Participant participant : game.getParticipants()) {
										participant.setAbility(registration.getAbilityClass());
									}
									Bukkit.broadcastMessage("§e" + p.getName() + "§a님이 §f모든 참가자§a에게 능력을 임의로 부여하였습니다.");
								}
							}
						}
					} catch (SecurityException | IllegalArgumentException | ReflectiveOperationException ex) {
						Messager.sendErrorMessage(p, "설정 도중 오류가 발생하였습니다.");
						if (AprilSettings.isEnabled()) ex.printStackTrace();
					}
					p.closeInventory();
				} else {
					if (currentItem.getItemMeta().getDisplayName().equals(ChatColor.AQUA + "이전 페이지")) {
						openGUI(currentPage - 1);
					} else if (currentItem.getItemMeta().getDisplayName().equals(ChatColor.AQUA + "다음 페이지")) {
						openGUI(currentPage + 1);
					} else if (currentItem.getItemMeta().getDisplayName().equals(ChatColor.RED + "능력 제거")) {
						if (GameManager.isGameRunning()) {
							AbstractGame game = GameManager.getGame();
							if (target != null) {
								target.removeAbility();
								Bukkit.broadcastMessage("§e" + p.getName() + "§a님이 §f" + target.getPlayer().getName() + "§a님의 능력을 제거하였습니다.");
							} else {
								for (Participant participant : game.getParticipants()) {
									participant.removeAbility();
								}
								Bukkit.broadcastMessage("§e" + p.getName() + "§a님이 §f모든 참가자§a의 능력을 제거하였습니다.");
							}
						}
						p.closeInventory();
					}
				}
			}
		}
	}

	private void dispose() {
		if (disposed) return;
		disposed = true;
		renderTask.cancel();
		owner.detachObserver(this);
		HandlerList.unregisterAll(this);
	}

	@Override
	public void update(GameUpdate update) {
		if (update == GameUpdate.END && !disposed) {
			dispose();
			if (abilityGUI != null && abilityGUI.getViewers().contains(player)) player.closeInventory();
		}
	}
}