package daybreak.abilitywar.game.list.mix;

import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.config.Configuration.Settings;
import daybreak.abilitywar.config.Configuration.Settings.InvincibilitySettings;
import daybreak.abilitywar.game.GameAliases;
import daybreak.abilitywar.game.GameManager;
import daybreak.abilitywar.game.GameManifest;
import daybreak.abilitywar.game.StartSequence;
import daybreak.abilitywar.game.StartSequence.Spawn;
import daybreak.abilitywar.game.TeamSupport;
import daybreak.abilitywar.game.manager.object.AbilitySelect;
import daybreak.abilitywar.utils.base.Messager;
import daybreak.abilitywar.utils.base.logging.Logger;
import daybreak.abilitywar.utils.base.minecraft.PlayerCollector;
import org.bukkit.ChatColor;
import org.bukkit.entity.Player;

import java.util.Collection;
import java.util.List;
import java.util.Random;

@GameManifest(name = "믹스 능력자 전쟁", description = {
		"§f두 능력이 섞이면 어떻게 될까?",
		"§f지금 바로 믹스!",
		"",
		"§f두가지의 능력으로 펼치는 능력자 전쟁입니다."
})
@GameAliases({"믹능전", "믹스"})
@TeamSupport(MixTeamGame.class)
public class MixGame extends AbstractMix {

	private static final Logger logger = Logger.getLogger(MixGame.class);
	private final boolean invincible = InvincibilitySettings.isEnabled();

	public MixGame() {
		super(PlayerCollector.EVERY_PLAYER_EXCLUDING_SPECTATORS());
	}

	@Override
	protected void progressGame(int seconds) {
		StartSequence.MIX.progress(this, seconds, Spawn.AFTER_KIT, invincible);
	}

	@Override
	public AbilitySelect newAbilitySelect() {
		return new AbilitySelect(this, getParticipants(), Settings.getAbilityChangeCount()) {

			private List<Class<? extends AbilityBase>> abilities;

			@Override
			protected void drawAbility(Collection<? extends Participant> selectors) {
				abilities = AbilityCollector.EVERY_ABILITY_EXCLUDING_BLACKLISTED.collect(MixGame.this.getClass());
				if (abilities.size() > 0) {
					Random random = new Random();

					for (Participant participant : selectors) {
						final Class<? extends AbilityBase> first = abilities.get(random.nextInt(abilities.size())), second = abilities.get(random.nextInt(abilities.size()));
						try {
							((Mix) participant.getAbility()).setAbility(first, second);

							final Player player = participant.getPlayer();
							player.sendMessage("§a능력이 할당되었습니다. §e/aw check§f로 확인하세요.");
							if (!hasDecided(participant)) {
								player.sendMessage("§e/aw yes §f명령어로 능력을 확정하거나, §e/aw no §f명령어로 능력을 변경하세요.");
							}
						} catch (ReflectiveOperationException e) {
							logger.error(ChatColor.YELLOW + participant.getPlayer().getName() + ChatColor.WHITE + "님에게 능력을 할당하는 도중 오류가 발생하였습니다.");
							logger.error("문제가 발생한 능력: §b" + first.getName() + " §f또는 §b" + second.getName());
						}
					}
				} else {
					Messager.broadcastErrorMessage("사용 가능한 능력이 없습니다.");
					GameManager.stopGame();
				}
			}

			@Override
			protected boolean changeAbility(Participant participant) {
				Player p = participant.getPlayer();

				if (abilities.size() > 0) {
					Random random = new Random();

					if (participant.hasAbility()) {
						final Class<? extends AbilityBase> first = abilities.get(random.nextInt(abilities.size())), second = abilities.get(random.nextInt(abilities.size()));
						try {
							((Mix) participant.getAbility()).setAbility(first, second);
							return true;
						} catch (Exception e) {
							logger.error(ChatColor.YELLOW + p.getName() + ChatColor.WHITE + "님의 능력을 변경하는 도중 오류가 발생하였습니다.");
							logger.error("문제가 발생한 능력: §b" + first.getName() + " §f또는 §b" + second.getName());
						}
					}
				} else {
					Messager.sendErrorMessage(p, "능력을 변경할 수 없습니다.");
				}

				return false;
			}
		};
	}

}
