package daybreak.abilitywar.game.manager.gui;

import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration;
import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration.Flag;
import daybreak.abilitywar.ability.AbilityManifest;
import daybreak.abilitywar.game.manager.AbilityList;
import daybreak.abilitywar.utils.library.MaterialX;
import daybreak.abilitywar.utils.library.item.ItemLib;
import daybreak.abilitywar.utils.library.item.ItemLib.ItemColor;
import org.bukkit.ChatColor;
import org.bukkit.Material;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.StringJoiner;
import java.util.TreeMap;
import java.util.function.BiFunction;

/** 능력 목록과 부여 창에서 공유하는 페이지 처리. 설명과 아이템은 매번 새로 만듭니다. */
public final class AbilityPage {

	private AbilityPage() {}

	private static Map<String, AbilityRegistration> byName = Collections.emptyMap();

	// AbilityList는 이름 순으로 순회합니다. 이미 열린 창에는 생성 시점의 목록을 유지합니다.
	public static Map<String, AbilityRegistration> byName() {
		final Collection<AbilityRegistration> registrations = AbilityList.values();
		if (!sameOrder(byName.values(), registrations)) {
			final Map<String, AbilityRegistration> names = new TreeMap<>();
			for (AbilityRegistration registration : registrations) {
				names.put(registration.getManifest().name(), registration);
			}
			byName = Collections.unmodifiableMap(names);
		}
		return byName;
	}

	static boolean sameOrder(Collection<?> previous, Collection<?> current) {
		if (previous.size() != current.size()) return false;
		final Iterator<?> iterator = previous.iterator();
		for (Object value : current) {
			if (iterator.next() != value) return false;
		}
		return true;
	}

	public static <T> List<T> slice(Iterable<T> entries, int page, int pageSize) {
		final Iterator<T> iterator = entries.iterator();
		for (int skip = (page - 1) * pageSize; skip > 0 && iterator.hasNext(); skip--) iterator.next();
		final List<T> visible = new ArrayList<>(pageSize);
		while (visible.size() < pageSize && iterator.hasNext()) visible.add(iterator.next());
		return visible;
	}

	static <T> void render(InventoryRenderTask task, Inventory inventory, Iterable<T> entries, int page,
						  BiFunction<T, Boolean, ItemStack> item) {
		final List<T> visible = slice(entries, page, 36);
		int slot = 0;
		for (T entry : visible) inventory.setItem(slot++, item.apply(entry, false));
		task.render(inventory, render -> {
			int index = 0;
			for (T entry : visible) {
				if (!render.isCurrent()) break;
				render.setItem(index++, item.apply(entry, true));
			}
		});
	}

	public static void renderAssignment(InventoryRenderTask task, Inventory inventory, Iterable<AbilityRegistration> entries,
										int page, MaterialX placeholder, Material material) {
		render(task, inventory, entries, page, (registration, resolved) ->
				describe(resolved ? new ItemStack(material) : placeholder.createItem(), registration, resolved, false, null));
	}

	public static String combination(AbilityRegistration first, AbilityRegistration second) {
		return "§7" + first.getManifest().name() + " §f+ §7" + second.getManifest().name();
	}

	private static List<String> header(AbilityRegistration registration, String combination) {
		final List<String> lore = new ArrayList<>();
		if (combination != null) lore.add(combination);
		if (registration != null) {
			final AbilityManifest manifest = registration.getManifest();
			final StringJoiner joiner = new StringJoiner(ChatColor.WHITE + ", ");
			if (registration.hasFlag(Flag.ACTIVE_SKILL)) joiner.add(ChatColor.GREEN + "액티브");
			if (registration.hasFlag(Flag.TARGET_SKILL)) joiner.add(ChatColor.GOLD + "타게팅");
			if (registration.hasFlag(Flag.BETA)) joiner.add(ChatColor.DARK_AQUA + "베타");
			lore.add("§f등급: " + manifest.rank().getRankName());
			lore.add("§f종류: " + manifest.species().getSpeciesName());
			lore.add(joiner.toString());
			lore.add("");
		}
		return lore;
	}

	static ItemStack listItem(ItemStack stack, AbilityRegistration registration, boolean resolved, String combination) {
		return describe(stack, registration, resolved, true, combination);
	}

	private static ItemStack describe(ItemStack stack, AbilityRegistration registration, boolean resolved, boolean tips, String combination) {
		final ItemMeta meta = stack.getItemMeta();
		meta.setDisplayName("§b" + registration.getManifest().name());
		final List<String> lore = header(registration, combination);
		if (tips) {
			lore.add("§7※ 팁을 보려면 클릭하세요.");
			lore.add("");
		}
		if (resolved) {
			for (final Iterator<String> iterator = AbilityBase.getExplanation(registration); iterator.hasNext();) {
				lore.add(ChatColor.WHITE.toString().concat(iterator.next()));
			}
		} else {
			for (final String line : registration.getManifest().explain()) {
				lore.add(ChatColor.WHITE.toString().concat(line));
			}
		}
		if (!tips) {
			lore.add("");
			lore.add("§2» §f이 능력을 부여하려면 클릭하세요.");
		}
		meta.setLore(lore);
		stack.setItemMeta(meta);
		return stack;
	}

	public static ItemStack blacklistItem(String name, AbilityRegistration registration, boolean blocked, String combination) {
		final ItemStack stack = ItemLib.WOOL.getItemStack(blocked ? ItemColor.RED : ItemColor.LIME);
		final ItemMeta meta = stack.getItemMeta();
		meta.setDisplayName("§b" + name);
		final List<String> lore = header(registration, combination);
		if (blocked) {
			lore.add("§7이 능력은 능력을 추첨할 때 예외됩니다.");
			lore.add("§b» §f예외 처리를 해제하려면 클릭하세요.");
		} else {
			lore.add("§7이 능력은 능력을 추첨할 때 예외되지 않습니다.");
			lore.add("§b» §f예외 처리를 하려면 클릭하세요.");
		}
		meta.setLore(lore);
		stack.setItemMeta(meta);
		return stack;
	}

}
