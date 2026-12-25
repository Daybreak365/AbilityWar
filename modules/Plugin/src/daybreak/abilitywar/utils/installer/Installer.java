package daybreak.abilitywar.utils.installer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.utils.base.Formatter;
import daybreak.abilitywar.utils.base.Messager;
import daybreak.abilitywar.utils.base.io.FileUtil;
import daybreak.abilitywar.utils.base.logging.Logger;
import daybreak.abilitywar.utils.base.minecraft.version.ServerVersion;
import org.bukkit.Bukkit;
import org.bukkit.boss.BarColor;
import org.bukkit.boss.BarStyle;
import org.bukkit.boss.BossBar;
import org.bukkit.command.Command;
import org.bukkit.command.PluginCommand;
import org.bukkit.command.SimpleCommandMap;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.plugin.InvalidDescriptionException;
import org.bukkit.plugin.InvalidPluginException;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginDescriptionFile;
import org.bukkit.plugin.PluginManager;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.scheduler.BukkitRunnable;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.lang.reflect.Field;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.function.DoubleConsumer;
import java.util.logging.Level;

/**
 * 깃헙 자동 업데이트
 *
 * @author Daybreak 새벽
 */
public class Installer {

	private static final Logger logger = Logger.getLogger(Installer.class.getName());

	private final List<VersionObject> versions;
	private final Map<String, VersionObject> versionCache = new HashMap<>();
	private final Plugin plugin;

	public Installer(String author, String repository, Plugin plugin) throws IOException, InterruptedException, ExecutionException {
		this(fetchReleases(new URL("https://api.github.com/repos/" + author + "/" + repository + "/releases")), plugin);
	}

	private static JsonArray fetchReleases(URL url) throws IOException {
		final HttpURLConnection connection = (HttpURLConnection) url.openConnection();
		connection.setConnectTimeout(5000);
		connection.setReadTimeout(10000);
		try (final BufferedReader reader = new BufferedReader(new InputStreamReader(connection.getInputStream(), StandardCharsets.UTF_8))) {
			final JsonElement data = JsonParser.parseReader(reader);
			if (!data.isJsonArray()) throw new IOException("Expected a list of GitHub releases");
			return data.getAsJsonArray();
		} catch (JsonParseException ex) {
			throw new IOException("Invalid GitHub releases", ex);
		} finally {
			connection.disconnect();
		}
	}

	Installer(JsonArray releases, Plugin plugin) {
		this.plugin = plugin;
		final List<VersionObject> versions = new ArrayList<>(releases.size());
		for (JsonElement element : releases) {
			if (!element.isJsonObject()) continue;
			final JsonObject release = element.getAsJsonObject();
			final JsonElement assets = release.get("assets");
			if (assets == null || !assets.isJsonArray() || assets.getAsJsonArray().size() == 0) continue;
			final JsonElement first = assets.getAsJsonArray().get(0);
			if (!first.isJsonObject()) continue;
			try {
				final VersionObject update = new VersionObject(release, first.getAsJsonObject());
				versions.add(update);
				versionCache.put(update.getVersion(), update);
			} catch (IOException ignored) {
				// An invalid asset URL must not hide the other releases.
			}
		}
		this.versions = Collections.unmodifiableList(versions);
	}

	private static String field(JsonObject json, String key, String fallback) {
		final JsonElement value = json.get(key);
		return value != null && value.isJsonPrimitive() ? value.getAsString() : fallback;
	}

	private static long number(JsonObject json, String key, long fallback) {
		final JsonElement value = json.get(key);
		if (value != null && value.isJsonPrimitive()) {
			try {
				return value.getAsLong();
			} catch (NumberFormatException ignored) {}
		}
		return fallback;
	}

	static void copyRelease(InputStream input, OutputStream output, long expectedSize, DoubleConsumer onProgress) throws IOException {
		final byte[] data = new byte[1024];
		long sum = 0;
		double lastDisplay = 0;
		int count;
		while ((count = input.read(data)) >= 0) {
			output.write(data, 0, count);
			sum += count;
			final double progress = expectedSize > 0 ? Math.min(1.0, (double) sum / expectedSize) : 0.0;
			if (progress - lastDisplay >= .01) {
				lastDisplay = progress;
				onProgress.accept(progress);
			}
		}
		if (sum == 0 || (expectedSize > 0 && sum != expectedSize)) {
			throw new IOException("Incomplete release download");
		}
	}

	public VersionObject getVersion(String name) {
		return versionCache.get(name);
	}

	public List<VersionObject> getVersions() {
		return versions;
	}

	private void load(Plugin plugin) {
		load(plugin.getName());
	}

	private void load(String name) {

		Plugin target = null;

		File pluginDir = new File("plugins");

		if (!pluginDir.isDirectory()) {
			return;
		}

		File pluginFile = new File(pluginDir, name + ".jar");

		if (!pluginFile.isFile()) {
			for (File f : pluginDir.listFiles()) {
				if (f.getName().endsWith(".jar")) {
					try {
						PluginDescriptionFile desc = AbilityWar.getPlugin().getPluginLoader().getPluginDescription(f);
						if (desc.getName().equalsIgnoreCase(name)) {
							pluginFile = f;
							break;
						}
					} catch (InvalidDescriptionException ignored) {
					}
				}
			}
		}

		try {
			target = Bukkit.getPluginManager().loadPlugin(pluginFile);
		} catch (InvalidDescriptionException | InvalidPluginException e) {
			e.printStackTrace();
		}

		target.onLoad();
		Bukkit.getPluginManager().enablePlugin(target);
	}

	@SuppressWarnings("unchecked")
	private void unload(Plugin plugin) {

		String name = plugin.getName();

		PluginManager pluginManager = Bukkit.getPluginManager();

		SimpleCommandMap commandMap;

		List<Plugin> plugins;

		Map<String, Plugin> names;
		Map<String, Command> commands;
		Map<Event, SortedSet<RegisteredListener>> listeners = null;

		boolean reloadlisteners = true;

		pluginManager.disablePlugin(plugin);

		try {

			Field pluginsField = Bukkit.getPluginManager().getClass().getDeclaredField("plugins");
			pluginsField.setAccessible(true);
			plugins = (List<Plugin>) pluginsField.get(pluginManager);

			Field lookupNamesField = Bukkit.getPluginManager().getClass().getDeclaredField("lookupNames");
			lookupNamesField.setAccessible(true);
			names = (Map<String, Plugin>) lookupNamesField.get(pluginManager);

			try {
				Field listenersField = Bukkit.getPluginManager().getClass().getDeclaredField("listeners");
				listenersField.setAccessible(true);
				listeners = (Map<Event, SortedSet<RegisteredListener>>) listenersField.get(pluginManager);
			} catch (Exception e) {
				reloadlisteners = false;
			}

			Field commandMapField = Bukkit.getPluginManager().getClass().getDeclaredField("commandMap");
			commandMapField.setAccessible(true);
			commandMap = (SimpleCommandMap) commandMapField.get(pluginManager);

			Field knownCommandsField = SimpleCommandMap.class.getDeclaredField("knownCommands");
			knownCommandsField.setAccessible(true);
			commands = (Map<String, Command>) knownCommandsField.get(commandMap);

		} catch (NoSuchFieldException | IllegalAccessException e) {
			return;
		}

		pluginManager.disablePlugin(plugin);

		if (plugins != null)
			plugins.remove(plugin);

		if (names != null)
			names.remove(name);

		if (listeners != null && reloadlisteners) {
			for (SortedSet<RegisteredListener> set : listeners.values()) {
				for (Iterator<RegisteredListener> it = set.iterator(); it.hasNext(); ) {
					RegisteredListener value = it.next();
					if (value.getPlugin() == plugin) {
						it.remove();
					}
				}
			}
		}

		if (commandMap != null) {
			for (Iterator<Map.Entry<String, Command>> it = commands.entrySet().iterator(); it.hasNext(); ) {
				Map.Entry<String, Command> entry = it.next();
				if (entry.getValue() instanceof PluginCommand) {
					PluginCommand c = (PluginCommand) entry.getValue();
					if (c.getPlugin() == plugin) {
						c.unregister(commandMap);
						it.remove();
					}
				}
			}
		}

		ClassLoader cl = plugin.getClass().getClassLoader();

		if (cl instanceof URLClassLoader) {

			try {

				Field pluginField = cl.getClass().getDeclaredField("plugin");
				pluginField.setAccessible(true);
				pluginField.set(cl, null);

				Field pluginInitField = cl.getClass().getDeclaredField("pluginInit");
				pluginInitField.setAccessible(true);
				pluginInitField.set(cl, null);

			} catch (NoSuchFieldException | SecurityException | IllegalArgumentException | IllegalAccessException ex) {
				logger.log(Level.SEVERE, null, ex);
			}

			try {
				((URLClassLoader) cl).close();
			} catch (IOException ignored) {
			}

		}
	}

	public final class VersionObject {

		private final String version;
		private final boolean prerelease;
		private final String tag;
		private final URL downloadURL;
		private final long fileSize;
		private final int downloadCount;
		private final String[] updates;

		private VersionObject(JsonObject json, JsonObject asset) throws IOException {
			this.tag = field(json, "tag_name", "");
			this.version = field(json, "name", tag);
			this.prerelease = Boolean.parseBoolean(field(json, "prerelease", "false"));
			this.downloadURL = new URL(field(asset, "browser_download_url", ""));
			if (!"https".equals(downloadURL.getProtocol()) && !"http".equals(downloadURL.getProtocol())) {
				throw new IOException("Unsupported release asset URL");
			}
			// GitHub reports bytes in the release itself. Never probe each asset at startup.
			this.fileSize = number(asset, "size", -1);
			this.downloadCount = (int) number(asset, "download_count", 0);
			this.updates = field(json, "body", "").split("\\n");
		}

		public String getVersion() {
			return version;
		}

		public boolean isPrerelease() {
			return prerelease;
		}

		public String getTag() {
			return tag;
		}

		public long getFileSize() {
			return fileSize;
		}

		public int getDownloadCount() {
			return downloadCount;
		}

		public String[] getUpdates() {
			return updates;
		}

		public void install() {
			try {
				Messager.sendConsoleMessage(Formatter.formatVersionInfo(this));
				final File cacheFile = FileUtil.getFile("cache/update.jar");
				CompletableFuture.runAsync(new Runnable() {
					@Override
					public void run() {
						Bukkit.broadcastMessage(Messager.defaultPrefix + "AbilityWar " + tag + "(" + version + ") 다운로드를 시작합니다.");
						try {
							final HttpURLConnection connection = (HttpURLConnection) downloadURL.openConnection();
							try (final InputStream input = connection.getInputStream()) {
								final long expectedSize = fileSize > 0 ? fileSize : connection.getContentLengthLong();
								final BossBar bossBar = Bukkit.createBossBar(Messager.defaultPrefix + "AbilityWar " + tag + "(" + version + ") 다운로드", BarColor.WHITE, BarStyle.SEGMENTED_12);
								new BukkitRunnable() {
									@Override
									public void run() {
										for (Player onlinePlayer : Bukkit.getOnlinePlayers()) {
											bossBar.addPlayer(onlinePlayer);
										}
										bossBar.setProgress(0);
									}
								}.runTask(plugin);
								try (final FileOutputStream output = new FileOutputStream(cacheFile, false)) {
									copyRelease(input, output, expectedSize, progress -> new BukkitRunnable() {
										@Override
										public void run() {
											bossBar.setProgress(progress);
										}
									}.runTask(plugin));
								} finally {
									new BukkitRunnable() {
										@Override
										public void run() {
											if (ServerVersion.getVersion() >= 10) bossBar.setVisible(false);
											bossBar.removeAll();
										}
									}.runTask(plugin);
								}
							} finally {
								connection.disconnect();
							}
							Bukkit.broadcastMessage(Messager.defaultPrefix + "AbilityWar " + tag + "(" + version + ") 다운로드를 완료했습니다.");
							Thread.sleep(1000);
						} catch (Exception ex) {
							ex.printStackTrace();
							logger.log(Level.SEVERE, "설치 도중 오류가 발생하였습니다.");
							throw new CompletionException(ex);
						}
					}
				}).thenRun(new Runnable() {
					@Override
					public void run() {
						unload(plugin);
						Bukkit.broadcastMessage(Messager.defaultPrefix + "AbilityWar " + tag + "(" + version + ") 설치를 시작합니다.");
						try {
							try (final FileInputStream input = new FileInputStream(cacheFile)) {
								final String[] split = AbilityWar.class.getProtectionDomain().getCodeSource().getLocation().getPath().split("/");
								try (final FileOutputStream output = new FileOutputStream("plugins/" + split[split.length - 1], false)) {
									byte[] data = new byte[1024];
									int count;
									while ((count = input.read(data)) >= 0) {
										output.write(data, 0, count);
									}
								}
							}
							Bukkit.broadcastMessage(Messager.defaultPrefix + "AbilityWar " + tag + "(" + version + ") 설치를 완료했습니다.");
							load(plugin);
						} catch (Exception ex) {
							ex.printStackTrace();
							logger.log(Level.SEVERE, "설치 도중 오류가 발생하였습니다.");
						}
					}
				});
			} catch (Exception ex) {
				ex.printStackTrace();
				logger.log(Level.SEVERE, "설치 도중 오류가 발생하였습니다.");
			}
		}
	}

}
