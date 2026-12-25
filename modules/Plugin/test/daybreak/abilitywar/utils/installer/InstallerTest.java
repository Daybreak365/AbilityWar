package daybreak.abilitywar.utils.installer;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class InstallerTest {

	private static final String URL_FIELD = "\"browser_download_url\":\"https://example.invalid/plugin.jar\"";

	@Test
	public void usesFirstAssetMetadataInReleaseOrderAndSkipsEmptyOrInvalidEntries() {
		final JsonArray releases = JsonParser.parseString("["
				+ "{\"name\":\"current\",\"tag_name\":\"v2\",\"body\":\"one\\ntwo\",\"prerelease\":true,\"assets\":["
				+ "{" + URL_FIELD + ",\"download_count\":42,\"size\":4294967297},{" + URL_FIELD + ",\"size\":12}]},"
				+ "{\"name\":\"empty\",\"assets\":[]}, null, {}, {\"assets\":[{}]},"
				+ "{\"name\":null,\"tag_name\":\"v1\",\"assets\":[{" + URL_FIELD + ",\"size\":\"unknown\"}]}]"
		).getAsJsonArray();
		final Installer installer = new Installer(releases, null);
		assertEquals(2, installer.getVersions().size());
		final Installer.VersionObject current = installer.getVersion("current");
		assertSame(current, installer.getVersions().get(0));
		assertEquals("v2", current.getTag());
		assertTrue(current.isPrerelease());
		assertArrayEquals(new String[]{"one", "two"}, current.getUpdates());
		assertEquals(4294967297L, current.getFileSize());
		assertEquals(42, current.getDownloadCount());
		assertNull(installer.getVersion("empty"));
		assertSame(installer.getVersion("v1"), installer.getVersions().get(1));
		assertEquals(-1, installer.getVersion("v1").getFileSize());
	}

	@Test
	public void unchangedDownloadProgressAndUnknownLengthFallback() throws IOException {
		for (long length : new long[]{4096, -1}) {
			final byte[] bytes = new byte[4096];
			bytes[4095] = 7;
			final ByteArrayOutputStream output = new ByteArrayOutputStream();
			final List<Double> updates = new ArrayList<>();
			Installer.copyRelease(new ByteArrayInputStream(bytes), output, length, updates::add);
			assertArrayEquals(bytes, output.toByteArray());
			if (length > 0) assertEquals(Arrays.asList(0.25, 0.5, 0.75, 1.0), updates);
			else assertTrue(updates.isEmpty());
		}
	}

	@Test(expected = IOException.class)
	public void rejectsTruncatedDownloads() throws IOException {
		Installer.copyRelease(new ByteArrayInputStream(new byte[2]), new ByteArrayOutputStream(), 5, p -> {});
	}

	@Test(expected = IOException.class)
	public void rejectsEmptyDownloadsWithoutMetadata() throws IOException {
		Installer.copyRelease(new ByteArrayInputStream(new byte[0]), new ByteArrayOutputStream(), -1, p -> {});
	}
}
