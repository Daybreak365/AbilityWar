package daybreak.abilitywar.game.specialthanks;

import com.google.gson.JsonParser;
import daybreak.abilitywar.game.specialthanks.SpecialThanks.Profile;
import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class SpecialThanksTest {

	@Test
	public void oneSignedRequestProvidesBothNameAndSkin() {
		final List<Boolean> requests = new ArrayList<>();
		final Profile profile = Profile.load("별명", "uuid", (id, signed) -> {
			assertEquals("uuid", id);
			requests.add(signed);
			return JsonParser.parseString("{\"name\":\"nickname\",\"properties\":[{\"name\":\"extra\"},"
					+ "{\"name\":\"textures\",\"value\":\"data\",\"signature\":\"sig\"}]}").getAsJsonObject();
		});
		assertEquals(Collections.singletonList(true), requests);
		assertEquals("nickname", profile.name);
		assertEquals("별명", profile.skin.getName());
		assertEquals("data", profile.skin.getValue());
		assertEquals("sig", profile.skin.getSignature());
	}

	@Test
	public void missingSignatureKeepsNicknameWithoutExtraRequest() {
		final Profile profile = Profile.load("별명", "uuid", (id, signed) -> {
			assertTrue(signed);
			return JsonParser.parseString("{\"name\":\"nickname\",\"properties\":[{\"value\":\"data\"}]}").getAsJsonObject();
		});
		assertEquals("nickname", profile.name);
		assertNull(profile.skin);
	}

	@Test
	public void signedRequestFailureFallsBackToNickname() {
		final List<Boolean> requests = new ArrayList<>();
		final Profile profile = Profile.load("별명", "uuid", (id, signed) -> {
			requests.add(signed);
			if (signed) throw new IOException();
			return JsonParser.parseString("{\"name\":\"nickname\"}").getAsJsonObject();
		});
		assertEquals(Arrays.asList(true, false), requests);
		assertEquals("nickname", profile.name);
		assertNull(profile.skin);
	}

	@Test
	public void unavailableProfileLeavesBothFieldsUnset() {
		final Profile profile = Profile.load("별명", "uuid", (id, signed) -> null);
		assertNull(profile.name);
		assertNull(profile.skin);
	}
}
