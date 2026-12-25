package daybreak.abilitywar.game.list.changeability;

import org.bukkit.ChatColor;

/** 두 체인지 모드에서 공통으로 사용하는 상단 제목입니다. 부제의 등급은 전송 시점에 결정합니다. */
public final class ChangeAbilityTitle {

	private ChangeAbilityTitle() {}

	private static final String[] LETTERS = {"", "", "능", "력", " ", "체", "인", "지", "!", "", ""};
	private static final String[] FRAMES = new String[11];

	static {
		for (int count = 1; count <= FRAMES.length; count++) {
			FRAMES[count - 1] = build(count);
		}
	}

	public static String frame(int count) {
		// 애드온에서 타이머의 카운트를 직접 바꿀 수 있습니다.
		return count >= 1 && count <= FRAMES.length ? FRAMES[count - 1] : build(count);
	}

	private static String build(int count) {
		final int titleCount = 12 - count;
		final StringBuilder builder = new StringBuilder(29);
		for (int i = 0; i < LETTERS.length; i++) {
			builder.append(i >= titleCount - 1 && i <= titleCount + 1 ? ChatColor.LIGHT_PURPLE : ChatColor.WHITE);
			builder.append(LETTERS[i]);
		}
		return builder.toString();
	}
}
