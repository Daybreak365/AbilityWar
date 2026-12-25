package daybreak.abilitywar.game.list.standard;

import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.config.Configuration.Settings;
import daybreak.abilitywar.config.Configuration.Settings.DeathSettings;
import daybreak.abilitywar.game.AbstractGame;
import daybreak.abilitywar.game.AbstractGame.Observer;
import daybreak.abilitywar.game.StartSequence;
import daybreak.abilitywar.game.StartSequence.Spawn;
import daybreak.abilitywar.game.manager.object.DefaultKitHandler;
import daybreak.abilitywar.game.module.DeathManager;
import daybreak.abilitywar.game.team.TeamGame;
import daybreak.abilitywar.game.team.TeamGame.Winnable;
import daybreak.abilitywar.game.team.event.ParticipantTeamChangedEvent;
import daybreak.abilitywar.game.team.interfaces.Members;
import daybreak.abilitywar.utils.base.minecraft.PlayerCollector;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.scheduler.BukkitRunnable;
import org.jetbrains.annotations.NotNull;

public class WarTeamGame extends TeamGame implements DefaultKitHandler, Winnable, Observer {

	public WarTeamGame(final String[] args) {
		super(PlayerCollector.EVERY_PLAYER_EXCLUDING_SPECTATORS(), args);
		setRestricted(Settings.InvincibilitySettings.isEnabled());
		attachObserver(this);
		Bukkit.getPluginManager().registerEvents(this, AbilityWar.getPlugin());
	}

	@Override
	protected void progressGame(int seconds) {
		StartSequence.WAR.progress(this, seconds, Spawn.ON_TEAM_START);
		if (seconds == 16) checkWinner();
	}

	@EventHandler
	private void onPlayerQuit(PlayerQuitEvent e) {
		if (isParticipating(e.getPlayer())) {
			final Participant quitParticipant = getParticipant(e.getPlayer());
			getDeathManager().Operation(quitParticipant);
			if (isGameStarted()) checkWinner();
		}
	}

	@EventHandler
	private void onParticipantTeamChanged(ParticipantTeamChangedEvent e) {
		if (isGameStarted()) checkWinner();
	}

	@Override
	protected @NotNull DeathManager newDeathManager() {
		return new DeathManager(this) {
			public void Operation(AbstractGame.Participant victim) {
				switch (DeathSettings.getOperation()) {
					case 탈락:
						eliminate(victim);
						excludedPlayers.add(victim.getPlayer().getUniqueId());
						break;
					case 관전모드:
					case 없음:
						victim.getPlayer().setGameMode(GameMode.SPECTATOR);
						excludedPlayers.add(victim.getPlayer().getUniqueId());
						new BukkitRunnable() {
							@Override
							public void run() {
								NMS.respawn(victim.getPlayer());
							}
						}.runTaskLater(AbilityWar.getPlugin(), 2L);
						break;
				}
				if (isGameStarted()) checkWinner();
			}
		};
	}

	private void checkWinner() {
		Members winTeam = null;
		for (Members team : getTeams()) {
			if (!team.isExcluded()) {
				if (winTeam == null) {
					winTeam = team;
				} else {
					return;
				}
			}
		}
		if (winTeam != null) {
			Win(winTeam);
		} else {
			Win("§f없음 §8(§7무승부§8)");
		}
	}

	@Override
	public void update(GameUpdate update) {
		if (update == GameUpdate.END) {
			HandlerList.unregisterAll(this);
		}
	}
}
