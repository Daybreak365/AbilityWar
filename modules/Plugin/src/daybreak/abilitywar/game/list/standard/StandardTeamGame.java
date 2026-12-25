package daybreak.abilitywar.game.list.standard;

import daybreak.abilitywar.config.Configuration.Settings;
import daybreak.abilitywar.game.StartSequence;
import daybreak.abilitywar.game.StartSequence.Spawn;
import daybreak.abilitywar.game.manager.object.DefaultKitHandler;
import daybreak.abilitywar.game.team.TeamGame;
import daybreak.abilitywar.utils.base.minecraft.PlayerCollector;

public class StandardTeamGame extends TeamGame implements DefaultKitHandler {

	public StandardTeamGame(final String[] args) {
		super(PlayerCollector.EVERY_PLAYER_EXCLUDING_SPECTATORS(), args);
		setRestricted(Settings.InvincibilitySettings.isEnabled());
	}

	@Override
	protected void progressGame(int seconds) {
		StartSequence.STANDARD.progress(this, seconds, Spawn.ON_TEAM_START);
	}

}
