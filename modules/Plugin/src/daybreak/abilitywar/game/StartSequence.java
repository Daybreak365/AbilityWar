package daybreak.abilitywar.game;

import com.google.common.base.Strings;
import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.config.Configuration.Settings;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.event.GameCreditEvent;
import daybreak.abilitywar.game.manager.AbilityList;
import daybreak.abilitywar.game.manager.object.DefaultKitHandler;
import daybreak.abilitywar.game.module.InfiniteDurability;
import daybreak.abilitywar.game.script.manager.ScriptManager;
import daybreak.abilitywar.utils.base.Messager;
import daybreak.abilitywar.utils.base.Seasons;
import daybreak.abilitywar.utils.library.SoundLib;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import javax.naming.OperationNotSupportedException;
import java.util.List;

/**
 * Shared start steps for the built-in standard, war and mix modes.
 * Only Game.run advances the clock, including the wait for ability selection.
 */
public enum StartSequence {
	STANDARD(15, 1),
	WAR(15, 2),
	MIX(13, 1);

	public enum Spawn {AFTER_KIT, ON_TEAM_START}

	enum Step {ROSTER, CREDITS, DRAW, CONFIRMATION, NOTICE, COUNTDOWN, START, IDLE}

	private final int startSecond;
	private final int minimumPlayers;

	StartSequence(int startSecond, int minimumPlayers) {
		this.startSecond = startSecond;
		this.minimumPlayers = minimumPlayers;
	}

	Step stepAt(int seconds) {
		if (seconds == 1) return Step.ROSTER;
		if (seconds == 3) return Step.CREDITS;
		if (seconds == 5) return Step.DRAW;
		if (seconds == 6 && this != MIX) return Step.CONFIRMATION;
		if (seconds == startSecond - 7) return Step.NOTICE;
		if (seconds >= startSecond - 5 && seconds < startSecond) return Step.COUNTDOWN;
		if (seconds == startSecond) return Step.START;
		return Step.IDLE;
	}

	public <G extends Game & DefaultKitHandler> void progress(G game, int seconds, Spawn spawn) {
		progress(game, seconds, spawn, false);
	}

	public <G extends Game & DefaultKitHandler> void progress(G game, int seconds, Spawn spawn, boolean mixInvincibility) {
		if (seconds > startSecond) return;
		switch (stepAt(seconds)) {
			case ROSTER:
				announceParticipants(game);
				break;
			case CREDITS:
				announceCredits(game);
				break;
			case DRAW:
				if (Settings.getDrawAbility()) {
					if (this != MIX) {
						Bukkit.broadcastMessage("§f플러그인에 총 §b" + AbilityList.values().size() + "개§f의 능력이 등록되어 있습니다.");
						Bukkit.broadcastMessage("§7능력을 무작위로 할당합니다...");
					}
					try {
						game.startAbilitySelect();
					} catch (OperationNotSupportedException ignored) {
					}
				}
				break;
			case CONFIRMATION:
				Bukkit.broadcastMessage(Settings.getDrawAbility() ?
						"§f모든 참가자가 능력을 §b확정§f했습니다." : "§f능력자 게임 설정에 따라 §b능력§f을 추첨하지 않습니다.");
				break;
			case NOTICE:
				Bukkit.broadcastMessage("§e잠시 후 게임이 시작됩니다.");
				break;
			case COUNTDOWN:
				Bukkit.broadcastMessage("§e게임이 §c" + (startSecond - seconds) + "§e초 후에 시작됩니다.");
				SoundLib.BLOCK_NOTE_BLOCK_HARP.broadcastSound();
				break;
			case START:
				announceStart();
				game.giveDefaultKit(game.getParticipants());
				// Team assignment and teleportation belong to the START observer, after scripts run.
				if (spawn == Spawn.AFTER_KIT && Settings.getSpawnEnable()) {
					final Location location = Settings.getSpawnLocation().toBukkitLocation();
					for (Participant participant : game.getParticipants()) {
						participant.getPlayer().teleport(location);
					}
				}
				applySettings(game, mixInvincibility);
				ScriptManager.runAll(game);
				game.startGame();
				break;
			case IDLE:
				break;
		}
	}

	private void announceParticipants(Game game) {
		final List<String> lines = Messager.asList(this == MIX ? "§5==== §d게임 참여자 목록 §5====" : "§6==== §e게임 참여자 목록 §6====");
		int count = 0;
		for (Participant participant : game.getParticipants()) {
			lines.add((this == MIX ? "§d" : "§a") + (++count) + ". §f" + participant.getPlayer().getName());
		}
		lines.add((this == MIX ? "§5" : "§e") + "총 인원수 : " + count + "명");
		lines.add(this == MIX ? "§5==========================" : "§6===========================");
		for (String line : lines) Bukkit.broadcastMessage(line);

		if (game.getParticipants().size() < minimumPlayers) {
			game.stop();
			Bukkit.broadcastMessage("§c최소 참가자 수를 충족하지 못하여 게임을 중지합니다. §8(§7" + minimumPlayers + "명§8)");
		}
	}

	private void announceCredits(Game game) {
		final List<String> lines = Messager.asList(
				this == MIX ? "§5MixAbility §f- §d믹스 능력자 전쟁" : "§cAbilityWar §f- §6능력자 전쟁",
				"§e버전 §7: §f" + AbilityWar.getPlugin().getDescription().getVersion(),
				this == MIX ? "§b모드 개발자 §7: §fDaybreak 새벽" : "§b개발자 §7: §fDaybreak 새벽",
				"§9디스코드 §7: §fsaebyeog"
		);
		final GameCreditEvent event = new GameCreditEvent(game);
		Bukkit.getPluginManager().callEvent(event);
		lines.addAll(event.getCredits());
		for (String line : lines) Bukkit.broadcastMessage(line);
	}

	private void announceStart() {
		if (Seasons.isChristmas()) {
			final String blocks = Strings.repeat("§c■§2■", 22);
			Bukkit.broadcastMessage(blocks);
			Bukkit.broadcastMessage(this == MIX ? "§f            §cMixAbility §f- §2믹스 능력자 전쟁  " : "§f            §cAbilityWar §f- §2능력자 전쟁  ");
			Bukkit.broadcastMessage("§f                   게임 시작                ");
			Bukkit.broadcastMessage(blocks);
		} else {
			final String blocks = (this == MIX ? "§d" : "§e") + "■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■■";
			Bukkit.broadcastMessage(blocks);
			Bukkit.broadcastMessage(this == MIX ? "§f            §5MixAbility §f- §d믹스 능력자 전쟁  " : "§f             §cAbilityWar §f- §6능력자 전쟁  ");
			Bukkit.broadcastMessage("§f                    게임 시작                ");
			Bukkit.broadcastMessage(blocks);
		}
	}

	private void applySettings(Game game, boolean mixInvincibility) {
		Bukkit.broadcastMessage(Settings.getNoHunger() ? "§2배고픔 무제한§a이 적용됩니다." : "§4배고픔 무제한§c이 적용되지 않습니다.");
		if (Settings.getInfiniteDurability()) {
			game.addModule(new InfiniteDurability());
		} else {
			Bukkit.broadcastMessage("§4내구도 무제한§c이 적용되지 않습니다.");
		}
		if (Settings.getClearWeather()) {
			for (World world : Bukkit.getWorlds()) world.setStorm(false);
		}
		// Mix snapshots this option at construction. Standard modes check it after kit and world changes.
		if (this == MIX ? mixInvincibility : game.isRestricted()) {
			game.getInvincibility().start(false);
		} else {
			Bukkit.broadcastMessage("§4초반 무적§c이 적용되지 않습니다.");
			game.setRestricted(false);
		}
	}
}
