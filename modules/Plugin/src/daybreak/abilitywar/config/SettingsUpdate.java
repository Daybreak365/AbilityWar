package daybreak.abilitywar.config;

import daybreak.abilitywar.config.interfaces.Cacher;
import daybreak.abilitywar.config.interfaces.Configurable;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.File;
import java.io.IOException;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

/** 디스크 변경 사항 위에 저장 대기 중인 값과 누락된 기본값만 적용합니다. */
public final class SettingsUpdate {

	private SettingsUpdate() {}

	public static <S extends Configurable<?>> void reload(File file, YamlConfiguration config, Collection<S> settings,
														Map<S, Cache> cache) throws IOException, InvalidConfigurationException {
		reload(file, config, settings, cache, Configurable::getPath, Configurable::getDefaultValue, setting -> null);
	}

	static <S> void reload(File file, YamlConfiguration config, Collection<S> settings, Map<S, Cache> cache,
						   Function<S, String> path, Function<S, Object> defaults,
						   Function<S, Cacher> cacher) throws IOException, InvalidConfigurationException {
		// 구버전 Bukkit은 load 시 삭제된 최상위 섹션을 지우지 않습니다.
		final Map<String, Object> previous = config.getValues(false);
		for (String key : previous.keySet()) config.set(key, null);
		try {
			config.load(file);
		} catch (IOException | InvalidConfigurationException e) {
			previous.forEach(config::set);
			throw e;
		}

		boolean changed = false;
		for (Map.Entry<S, Cache> entry : cache.entrySet()) {
			if (!entry.getValue().isModifiedValue()) continue;
			final S setting = entry.getKey();
			final String key = path.apply(setting);
			final Cacher handler = cacher.apply(setting);
			final Object value = entry.getValue().getValue();
			final Object raw = handler != null ? handler.revertCache(value) : value;
			// 애드온의 직렬화 객체는 equals가 같아도 저장 결과가 다를 수 있습니다.
			if (raw instanceof String || raw instanceof Boolean || raw instanceof Integer || raw instanceof Long || raw instanceof Double) {
				if (raw.equals(config.get(key))) continue;
			}
			config.set(key, raw);
			changed = true;
		}

		final Map<S, Cache> next = new HashMap<>(settings.size());
		for (S setting : settings) {
			final String key = path.apply(setting);
			final Cacher handler = cacher.apply(setting);
			Object value = config.get(key);
			if (value == null) {
				value = defaults.apply(setting);
				config.set(key, value);
				changed = true;
			}
			next.put(setting, new Cache(false, handler != null ? handler.toCache(value) : value));
		}
		// 쓰기에 실패하면 기존 캐시의 변경 표시를 유지하여 다음 갱신에서 다시 시도합니다.
		if (changed) config.save(file);
		cache.clear();
		cache.putAll(next);
	}

}
