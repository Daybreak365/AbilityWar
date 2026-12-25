package daybreak.abilitywar.config;

import daybreak.abilitywar.config.interfaces.Cacher;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.*;

public class SettingsUpdateTest {

	@Rule
	public final TemporaryFolder temporary = new TemporaryFolder();

	private final Map<String, Cache> cache = new HashMap<>();
	private final Cacher handler = new Cacher() {
		@Override public Object toCache(Object value) { return "cached-" + value; }
		@Override public Object revertCache(Object value) { return ((String) value).substring(7); }
	};

	private void reload(File file, YamlConfiguration config) throws Exception {
		SettingsUpdate.reload(file, config, Collections.singleton("key"), cache, key -> key, key -> "default", key -> handler);
	}

	@Test
	public void saveFailureKeepsPendingChangesForRetryAndPreservesUnrelatedKeys() throws Exception {
		final File file = temporary.newFile();
		Files.write(file.toPath(), "key: disk\nextra: external\n".getBytes(StandardCharsets.UTF_8));
		cache.put("key", new Cache(true, "cached-local"));
		try {
			reload(file, new YamlConfiguration() {
				@Override public void save(File file) throws IOException { throw new IOException("failed"); }
			});
			fail("Expected save failure");
		} catch (IOException expected) {
			assertEquals("failed", expected.getMessage());
		}
		assertTrue(cache.get("key").isModifiedValue());
		assertEquals("cached-local", cache.get("key").getValue());

		final YamlConfiguration config = new YamlConfiguration();
		reload(file, config);
		assertFalse(cache.get("key").isModifiedValue());
		assertEquals("cached-local", cache.get("key").getValue());
		final YamlConfiguration saved = YamlConfiguration.loadConfiguration(file);
		assertEquals("local", saved.get("key"));
		assertEquals("external", saved.get("extra"));
	}

	@Test
	public void invalidYamlPreservesThePreviouslyLoadedValuesAndPendingChanges() throws Exception {
		final File file = temporary.newFile();
		final YamlConfiguration config = new YamlConfiguration();
		reload(file, config);
		assertEquals("cached-default", cache.get("key").getValue());
		cache.put("key", new Cache(true, "cached-local"));
		Files.write(file.toPath(), "key: [".getBytes(StandardCharsets.UTF_8));
		try {
			reload(file, config);
			fail("Expected invalid YAML");
		} catch (InvalidConfigurationException expected) {
			assertEquals("default", config.get("key"));
			assertTrue(cache.get("key").isModifiedValue());
			assertEquals("cached-local", cache.get("key").getValue());
		}
	}

	@Test
	public void saveToNewFileOnlyCreatesParentDirectories() throws Exception {
		final FileConfiguration config = new FileConfiguration(temporary.newFile());
		config.set("key", "local");
		final File nested = new File(temporary.getRoot(), "new/sub/config.yml");
		config.save(nested);
		assertTrue(nested.isFile());
		assertEquals("local", YamlConfiguration.loadConfiguration(nested).get("key"));
	}
}
