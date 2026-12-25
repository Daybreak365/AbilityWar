package daybreak.abilitywar.game.list.debug;

import daybreak.abilitywar.game.AbstractGame.GameUpdate;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.list.mix.AbstractMix.MixParticipant;

/** 게임 종료 전에 두 디버그 모드에서 영구적으로 제거된 참가자에 한해 실행합니다. */
public final class DebugParticipantCleanup {

	private DebugParticipantCleanup() {}

	public static void release(Participant participant) {
		if (participant == null) return;
		participant.getGame().detachObserver(participant);
		participant.update(GameUpdate.END);
		participant.actionbar().stop(true);
		try {
			if (participant instanceof MixParticipant) {
				// MixParticipant.removeAbility()는 재사용할 Mix 자체를 남깁니다.
				((MixParticipant) participant).getAbility().destroy();
			} else {
				participant.removeAbility();
			}
		} finally {
			participant.removeEffects();
		}
	}
}
