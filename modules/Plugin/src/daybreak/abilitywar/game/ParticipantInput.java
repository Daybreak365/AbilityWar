package daybreak.abilitywar.game;

import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityBase.ClickType;
import daybreak.abilitywar.ability.decorator.ActiveHandler;
import daybreak.abilitywar.ability.decorator.TargetHandler;
import daybreak.abilitywar.ability.event.AbilityActiveSkillEvent;
import daybreak.abilitywar.ability.event.AbilityPreActiveSkillEvent;
import daybreak.abilitywar.ability.event.AbilityPreTargetEvent;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.module.DeathManager;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Entity;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event.Result;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;

/** The participant's original Bukkit listener still owns its registration slot.
 * Resolve its player for each click, including after a login replaced the handle. */
final class ParticipantInput {
	private final AbstractGame game;
	private final Participant participant;
	private long lastClick = System.currentTimeMillis();

	ParticipantInput(AbstractGame game, Participant participant) {
		this.game = game;
		this.participant = participant;
	}

	static boolean ready(long last, long now) {
		return now - last >= 250;
	}

	void interact(PlayerInteractEvent event) {
		if (event.useItemInHand() == Result.DENY || event.getAction() == Action.PHYSICAL) return;
		final Player player = event.getPlayer();
		if (!player.equals(participant.getPlayer()) || !participant.hasAbility()) return;
		final AbilityBase ability = participant.getAbility();
		if (!(ability instanceof ActiveHandler) || ability.isRestricted()) return;
		final Material material = player.getInventory().getItemInMainHand().getType();
		if (NMS.hasCooldown(player, material) || !ability.usesMaterial(material)) return;
		final long current = System.currentTimeMillis();
		if (!ready(lastClick, current)) return;

		final ClickType click = event.getAction() == Action.RIGHT_CLICK_AIR || event.getAction() == Action.RIGHT_CLICK_BLOCK
				? ClickType.RIGHT_CLICK : ClickType.LEFT_CLICK;
		final AbilityPreActiveSkillEvent before = new AbilityPreActiveSkillEvent(ability, material, click);
		Bukkit.getPluginManager().callEvent(before);
		if (before.isCancelled()) return;
		lastClick = current;
		activate(ability, material, click);
	}

	void interactAtEntity(PlayerInteractAtEntityEvent event) {
		if (event.isCancelled()) return;
		final Player player = event.getPlayer();
		if (!player.equals(participant.getPlayer()) || event.isCancelled() || !participant.hasAbility()) return;
		final AbilityBase ability = participant.getAbility();
		if (!(ability instanceof ActiveHandler || ability instanceof TargetHandler) || ability.isRestricted()) return;
		final Material material = player.getInventory().getItemInMainHand().getType();
		if (NMS.hasCooldown(player, material) || !ability.usesMaterial(material)) return;
		final long current = System.currentTimeMillis();
		if (!ready(lastClick, current)) return;

		// This path has never consumed the click timestamp on active success.
		if (ability instanceof ActiveHandler && activate(ability, material, ClickType.RIGHT_CLICK)) return;
		if (!(ability instanceof TargetHandler)) return;
		final Entity target = event.getRightClicked();
		if (!(target instanceof LivingEntity)) return;
		if (target instanceof Player) {
			final Player other = (Player) target;
			if (!game.isParticipating(other)) return;
			if (game instanceof DeathManager.Handler && ((DeathManager.Handler) game).getDeathManager().isExcluded(other)) return;
			if (!game.getParticipant(other).attributes().TARGETABLE.getValue()) return;
		}
		lastClick = current;
		// Preserve the existing local target check. Publishing an extra Bukkit
		// event here would change the callbacks received by addons.
		final AbilityPreTargetEvent before = new AbilityPreTargetEvent(ability, material, (LivingEntity) target);
		if (!before.isCancelled()) ((TargetHandler) ability).TargetSkill(before.getMaterial(), before.getTarget());
	}

	private static boolean activate(AbilityBase ability, Material material, ClickType click) {
		if (!((ActiveHandler) ability).ActiveSkill(material, click)) return false;
		Bukkit.getPluginManager().callEvent(new AbilityActiveSkillEvent(ability, material, click));
		ability.getPlayer().sendMessage("§d능력을 사용하였습니다.");
		return true;
	}
}
