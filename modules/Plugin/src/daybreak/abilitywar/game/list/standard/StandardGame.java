package daybreak.abilitywar.game.list.standard;

import daybreak.abilitywar.config.Configuration.Settings;
import daybreak.abilitywar.game.Game;
import daybreak.abilitywar.game.GameManifest;
import daybreak.abilitywar.game.StartSequence;
import daybreak.abilitywar.game.StartSequence.Spawn;
import daybreak.abilitywar.game.TeamSupport;
import daybreak.abilitywar.game.manager.object.DefaultKitHandler;
import daybreak.abilitywar.utils.base.minecraft.PlayerCollector;

@GameManifest(name = "게임", description = {"§f능력자 전쟁 플러그인의 기본 게임입니다."})
@TeamSupport(StandardTeamGame.class)
public class StandardGame extends Game implements DefaultKitHandler {

	public StandardGame() {
		super(PlayerCollector.EVERY_PLAYER_EXCLUDING_SPECTATORS());
		setRestricted(Settings.InvincibilitySettings.isEnabled());
	}

	@Override
	protected void progressGame(int seconds) {
		StartSequence.STANDARD.progress(this, seconds, Spawn.AFTER_KIT);
	}

}
