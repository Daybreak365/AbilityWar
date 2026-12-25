package daybreak.abilitywar.game;

import com.google.common.base.Preconditions;
import com.google.common.collect.HashMultimap;
import com.google.common.collect.Multimap;
import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration;
import daybreak.abilitywar.config.game.GameSettings;
import daybreak.abilitywar.game.AbstractGame.Participant.ActionbarNotification.ActionbarChannel;
import daybreak.abilitywar.game.event.GameEndEvent;
import daybreak.abilitywar.game.event.GameReadyEvent;
import daybreak.abilitywar.game.event.GameStartEvent;
import daybreak.abilitywar.game.event.customentity.CustomEntitySetLocationEvent;
import daybreak.abilitywar.game.interfaces.IGame;
import daybreak.abilitywar.game.manager.GameFactory;
import daybreak.abilitywar.game.manager.GameFactory.GameRegistration;
import daybreak.abilitywar.game.manager.effect.registry.EffectRegistry.EffectRegistration;
import daybreak.abilitywar.game.manager.object.CommandHandler;
import daybreak.abilitywar.game.module.EventManager;
import daybreak.abilitywar.game.module.Module;
import daybreak.abilitywar.utils.base.concurrent.SimpleTimer;
import daybreak.abilitywar.utils.base.concurrent.TimeUnit;
import daybreak.abilitywar.utils.base.io.FileUtil;
import daybreak.abilitywar.utils.base.logging.Logger;
import daybreak.abilitywar.utils.base.minecraft.boundary.BoundingBox;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import org.bukkit.Bukkit;
import org.bukkit.ChatColor;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.util.Vector;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

public abstract class AbstractGame extends SimpleTimer implements IGame, Listener, CommandHandler {

	private static final Logger logger = Logger.getLogger(AbstractGame.class);

	public static final GameSettings gameSettings = new GameSettings(FileUtil.newFile("gamesettings.yml"));

	public interface Observer {
		void update(GameUpdate update);
	}

	public enum GameUpdate {START, END}

	private final GameSession session = new GameSession();

	public final void attachObserver(AbstractGame.Observer observer) {
		session.attach(observer);
	}

	public final void detachObserver(AbstractGame.Observer observer) {
		session.detach(observer);
	}

	public final <M extends Module> M addModule(final @NotNull M module) throws IllegalStateException {
		return session.addModule(module);
	}

	public final boolean hasModule(final Class<? extends Module> type) {
		return session.hasModule(type);
	}

	public final <M extends Module> M getModule(final Class<M> type) {
		return session.getModule(type);
	}

	private final GameRegistration<?> registration;
	protected final ParticipantStrategy participantStrategy;
	private final EventManager eventManager = addModule(new EventManager());

	public AbstractGame(Collection<Player> players) throws IllegalArgumentException {
		super(TaskType.INFINITE, -1);
		this.participantStrategy = newParticipantStrategy(players);
		this.registration = GameFactory.getRegistration(getClass());
		if (this.registration == null) {
			onEnd();
			throw new IllegalArgumentException("GameFactory에 등록되지 않은 게임입니다.");
		}
	}

	@Override
	public boolean start() {
		if (GameManager.currentGame == null && super.start()) {
			GameManager.currentGame = this;
			return true;
		}
		return false;
	}

	@Override
	public boolean stop(boolean silent) {
		if (silent) logger.debug("You cannot stop game silently.");
		if (GameManager.currentGame == this && super.stop(false)) {
			GameManager.currentGame = null;
			return true;
		}
		return false;
	}

	public boolean stop() {
		if (GameManager.currentGame == this && super.stop(false)) {
			GameManager.currentGame = null;
			return true;
		}
		return false;
	}

	@Override
	public boolean pause() {
		return false;
	}

	@Override
	public boolean resume() {
		return false;
	}

	protected abstract ParticipantStrategy newParticipantStrategy(Collection<Player> players);

	/**
	 * EventManager를 반환합니다.
	 * <p>
	 * null을 반환하지 않습니다.
	 */
	public EventManager getEventManager() {
		return eventManager;
	}

	public GameRegistration<?> getRegistration() {
		return registration;
	}

	/**
	 * 참여자 목록을 반환합니다.
	 *
	 * @return 참여자 목록
	 */
	public Collection<? extends Participant> getParticipants() {
		return participantStrategy.getParticipants();
	}

	/**
	 * {@link Player}를 기반으로 하는 {@link Participant}를 탐색합니다.
	 *
	 * @param player 탐색할 플레이어
	 * @return 존재할 경우 {@link Participant}를 반환합니다. 존재하지 않을 경우 null을 반환합니다.
	 * null을 반환할 수 있습니다.
	 */
	public Participant getParticipant(Player player) {
		return participantStrategy.getParticipant(player.getUniqueId());
	}

	/**
	 * 해당 {@link UUID}를 가지고 있는 {@link Player}를 기반으로 하는 {@link Participant}를 탐색합니다.
	 *
	 * @param uuid 탐색할 플레이어의 UUID
	 * @return 존재할 경우 {@link Participant}를 반환합니다. 존재하지 않을 경우 null을 반환합니다.
	 * null을 반환할 수 있습니다.
	 */
	public Participant getParticipant(UUID uuid) {
		return participantStrategy.getParticipant(uuid);
	}

	/**
	 * 대상 플레이어의 참여 여부를 반환합니다.
	 *
	 * @param player 대상 플레이어
	 * @return 대상 플레이어의 참여 여부
	 */
	public final boolean isParticipating(Player player) {
		return participantStrategy.isParticipating(player.getUniqueId());
	}

	/**
	 * 대상 플레이어의 참여 여부를 반환합니다.
	 *
	 * @param uuid 대상 플레이어의 UniqueId
	 * @return 대상 플레이어의 참여 여부
	 */
	public boolean isParticipating(UUID uuid) {
		return participantStrategy.isParticipating(uuid);
	}

	public void addParticipant(Player player) throws UnsupportedOperationException {
		participantStrategy.addParticipant(player);
	}

	public void removeParticipant(UUID uuid) throws UnsupportedOperationException {
		participantStrategy.removeParticipant(uuid);
	}

	public boolean isRestricted() {
		return session.restricted;
	}

	public void setRestricted(final boolean restricted) {
		session.restricted = restricted;
		for (Participant participant : getParticipants()) {
			if (participant.hasAbility()) {
				participant.getAbility().setRestricted(restricted);
			}
		}
	}

	public boolean isGameStarted() {
		return session.started;
	}

	protected void startGame() {
		session.started = true;
		session.notifyObservers(GameUpdate.START);
		if (!session.restricted) {
			for (Participant participant : getParticipants()) {
				if (participant.hasAbility()) {
					participant.getAbility().setRestricted(false);
				}
			}
		}
		Bukkit.getPluginManager().callEvent(new GameStartEvent(this));
	}

	@Override
	protected void onStart() {
		Bukkit.getPluginManager().callEvent(new GameReadyEvent(this));
	}

	@Override
	protected void onEnd() {
		stopTimers();
		for (Participant participant : getParticipants()) {
			participant.removeAbility();
		}
		HandlerList.unregisterAll(this);
		session.unregisterModules();
		session.notifyObservers(GameUpdate.END);
		Bukkit.broadcastMessage("§7게임이 중지되었습니다.");
		Bukkit.getPluginManager().callEvent(new GameEndEvent(this));
	}

	@Override
	protected final void onSilentEnd() {
		this.onEnd();
	}

	public abstract class Participant implements AbstractGame.Observer {

		private final Multimap<EffectRegistration<?>, Effect> effects = HashMultimap.create();
		private final ActionbarNotification actionbarNotification = new ActionbarNotification();
		private @NotNull Player player;
		private final Listener listener;

		protected Participant(@NotNull Player player) {
			this.player = player;
			this.listener = new Listener() {
				private final ParticipantInput input = new ParticipantInput(AbstractGame.this, Participant.this);

				@EventHandler
				public void onPlayerLogin(PlayerLoginEvent e) {
					if (e.getPlayer().getUniqueId().equals(Participant.this.player.getUniqueId())) {
						Participant.this.player = e.getPlayer();
					}
				}

				@EventHandler
				public void onPlayerInteract(PlayerInteractEvent e) {
					input.interact(e);
				}

				@EventHandler
				public void onPlayerInteractAtEntity(PlayerInteractAtEntityEvent e) {
					input.interactAtEntity(e);
				}

				@EventHandler
				public void onPlayerDeath(PlayerDeathEvent e) {
					final Player player = e.getEntity();
					if (player.equals(getPlayer())) {
						for (final Iterator<Entry<EffectRegistration<?>, Effect>> iterator = effects.entries().iterator(); iterator.hasNext();) {
							final Entry<EffectRegistration<?>, Effect> entry = iterator.next();
							iterator.remove();
							entry.getValue().stop(false);
						}
					}
				}
			};
			attachObserver(this);
			Bukkit.getPluginManager().registerEvents(listener, AbilityWar.getPlugin());
		}

		public boolean hasEffect(final EffectRegistration<?> registration) {
			return effects.containsKey(registration);
		}

		@NotNull
		@SuppressWarnings("unchecked")
		public Collection<Effect> getEffects() {
			return Collections.unmodifiableCollection(effects.values());
		}

		@NotNull
		@SuppressWarnings("unchecked")
		public <E extends Effect> Collection<E> getEffects(final EffectRegistration<E> registration) {
			return (Collection<E>) effects.get(registration);
		}

		@Nullable
		public <E extends Effect> E getPrimaryEffect(final EffectRegistration<E> registration) {
			for (E effect : getEffects(registration)) {
				return effect;
			}
			return null;
		}

		public void removeEffects(final EffectRegistration<?> registration) {
			for (final Iterator<Effect> iterator = effects.get(registration).iterator(); iterator.hasNext(); ) {
				final Effect effect = iterator.next();
				iterator.remove();
				effect.stop(true);
			}
		}

		/**
		 * predicate가 true를 반환하면 remove
		 */
		public void removeEffects(final Predicate<Effect> predicate) {
			for (final Iterator<Effect> iterator = effects.values().iterator(); iterator.hasNext(); ) {
				final Effect effect = iterator.next();
				if (predicate.test(effect)) {
					iterator.remove();
					effect.stop(true);
				}
			}
		}

		public void removeEffects() {
			for (final Iterator<Effect> iterator = effects.values().iterator(); iterator.hasNext(); ) {
				final Effect effect = iterator.next();
				iterator.remove();
				effect.stop(true);
			}
		}

		@Override
		public void update(GameUpdate update) {
			if (update.equals(GameUpdate.END)) {
				HandlerList.unregisterAll(listener);
			}
		}

		public abstract void setAbility(final AbilityRegistration registration) throws ReflectiveOperationException, UnsupportedOperationException;

		/**
		 * 플레이어에게 새 능력을 부여합니다.
		 * @param abilityClass 부여할 능력의 클래스
		 */
		public void setAbility(final Class<? extends AbilityBase> abilityClass) throws ReflectiveOperationException, UnsupportedOperationException {
			if (!AbilityFactory.isRegistered(abilityClass)) throw new IllegalArgumentException(abilityClass.getSimpleName() + " 능력은 AbilityFactory에 등록되지 않은 능력입니다.");
			this.setAbility(AbilityFactory.getRegistration(abilityClass));
		}

		public abstract boolean hasAbility();

		@Nullable
		public abstract AbilityBase getAbility();

		/**
		 * 참가자의 능력을 제거합니다.
		 * @return 제거된 능력
		 */
		@Nullable
		public abstract AbilityBase removeAbility();

		@NotNull
		public Player getPlayer() {
			return player;
		}

		public AbstractGame getGame() {
			return AbstractGame.this;
		}

		public abstract Attributes attributes();

		public class Attributes {
			public final Attribute<Boolean> TEAM_CHAT = new Attribute<>(false);
			public final Attribute<Boolean> TARGETABLE = new Attribute<>(true);
		}

		public class Attribute<T> {

			private final T defaultValue;
			private T value;

			public Attribute(T defaultValue) {
				this.defaultValue = defaultValue;
				this.value = defaultValue;
			}

			public T getDefaultValue() {
				return defaultValue;
			}

			public T getValue() {
				return value;
			}

			public T setValue(T value) {
				T origin = this.value;
				this.value = value;
				return origin;
			}

		}

		public class SetAttribute<E> {

			private final Set<E> set;

			@SafeVarargs
			public SetAttribute(E... defaultElements) {
				this.set = new HashSet<>();
				Collections.addAll(set, defaultElements);
			}

			public Set<E> getView() {
				return Collections.unmodifiableSet(set);
			}

			public void addValue(E element) {
				set.add(element);
			}

			public void removeValue(E element) {
				set.remove(element);
			}

		}

		public ActionbarNotification actionbar() {
			return actionbarNotification;
		}

		public class ActionbarNotification extends GameTimer {

			private final Set<ActionbarChannel> channels = Collections.synchronizedSet(new HashSet<>());
			private String lastString = "";
			private boolean contentsChanged;

			private ActionbarNotification() {
				super(TaskType.INFINITE, -1);
				start();
			}

			// Do not traverse permanent channels on every idle second. The
			// hint may stay true until the next tick following a removal.
			private boolean hasExpiringChannels;

			private String compose() {
				if (!contentsChanged) return lastString;
				final StringJoiner joiner = new StringJoiner(ChatColor.WHITE + " | ");
				for (ActionbarChannel channel : channels) {
					if (channel.string != null) joiner.add(channel.string);
				}
				return joiner.toString();
			}

			private void send(String text) {
				// Repeated updates refresh the client. The final empty packet clears it.
				if (!text.isEmpty() || !lastString.isEmpty()) {
					NMS.sendActionbar(getPlayer(), text, 0, 20, 20);
					lastString = text;
				}
			}

			private void update() {
				send(compose());
				contentsChanged = false;
			}

			@Override
			protected void run(int count) {
				boolean expired = false;
				if (hasExpiringChannels) {
					hasExpiringChannels = false;
					for (ActionbarChannel channel : channels) {
						if (channel.seconds > 0) {
							if (--channel.seconds == 0) {
								channel.string = null;
								contentsChanged = expired = true;
							} else {
								hasExpiringChannels = true;
							}
						}
					}
				}
				if (expired) update();
				else send(lastString);
			}

			public ActionbarChannel newChannel() {
				return new ActionbarChannel();
			}

			/** The owner can release a short-lived channel immediately. */
			public ActionbarChannel newChannel(Consumer<ActionbarChannel> onUnregister) {
				final ActionbarChannel channel = newChannel();
				channel.onUnregister = onUnregister;
				return channel;
			}

			public class ActionbarChannel {

				private Consumer<ActionbarChannel> onUnregister;
				private String string;
				private int seconds = 0;

				public ActionbarChannel() {
					channels.add(this);
					contentsChanged = true;
				}

				public ActionbarChannel update(String string) {
					if (!Objects.equals(this.string, string)) contentsChanged = true;
					this.string = string;
					this.seconds = 0;
					ActionbarNotification.this.update();
					return this;
				}

				public ActionbarChannel update(String string, int seconds) {
					if (!Objects.equals(this.string, string)) contentsChanged = true;
					this.string = string;
					this.seconds = seconds;
					if (seconds > 0) hasExpiringChannels = true;
					ActionbarNotification.this.update();
					return this;
				}

				public void unregister() {
					channels.remove(this);
					contentsChanged = true;
					final Consumer<ActionbarChannel> release = onUnregister;
					onUnregister = null;
					if (release != null) release.accept(this);
					ActionbarNotification.this.update();
				}

				public boolean isValid() {
					return channels.contains(this);
				}

			}

		}

	}

	/**
	 * 현재 실행중인 모든 {@link GameTimer}를 반환합니다.
	 */
	public final Set<GameTimer> getRunningTimers() {
		return session.getRunningTimers();
	}

	/**
	 * 해당 타입의 {@link GameTimer}를 모두 종료합니다.
	 *
	 * @param type 종료할 타이머 타입
	 */
	public final void stopTimers(final @NotNull Class<? extends GameTimer> type) {
		session.stopTimers(type);
	}

	/**
	 * 현재 실행중인 {@link GameTimer}를 모두 종료합니다.
	 */
	public final void stopTimers() {
		session.stopTimers();
	}

	public abstract class GameTimer extends daybreak.abilitywar.utils.base.concurrent.SimpleTimer {

		public GameTimer(final @NotNull TaskType taskType, final int maximumCount) {
			super(taskType, maximumCount);
			attachObserver(new SimpleTimer.Observer() {
				@Override
				public void onStart() {
					session.track(GameTimer.this);
				}
				@Override
				public void onEnd() {
					session.untrack(GameTimer.this);
				}
				@Override
				public void onSilentEnd() {
					session.untrack(GameTimer.this);
				}
				@Override
				public void onResume() {
					session.track(GameTimer.this);
				}
				@Override
				public void onPause() {
					session.untrack(GameTimer.this);
				}
			});
		}

		@NotNull
		public GameTimer setInitialDelay(@NotNull TimeUnit timeUnit, int initialDelay) {
			super.setInitialDelay(timeUnit, initialDelay);
			return this;
		}

		@NotNull
		public GameTimer setPeriod(@NotNull TimeUnit timeUnit, int period) {
			super.setPeriod(timeUnit, period);
			return this;
		}

		@NotNull
		public AbstractGame getGame() {
			return AbstractGame.this;
		}

	}

	private final CustomEntityIndex<CustomEntity> customEntities = new CustomEntityIndex<>();

	public List<CustomEntity> getCustomEntities(Chunk chunk) {
		return customEntities.snapshot(chunk.getX(), chunk.getZ());
	}

	// An addon may override getLocation(). Avoid skipping its call or
	// replacing its result when optimizing built-in projectile movement.
	private static final ClassValue<Boolean> DIRECT_LOCATION = new ClassValue<Boolean>() {
		@Override
		protected Boolean computeValue(Class<?> type) {
			try {
				return type.getMethod("getLocation").getDeclaringClass() == CustomEntity.class;
			} catch (ReflectiveOperationException | SecurityException | LinkageError ignored) {
				return false;
			}
		}
	};

	public abstract class CustomEntity {
		private final boolean directLocation = DIRECT_LOCATION.get(getClass());

		private boolean valid = true;
		private final CustomEntityBoundingBox boundingBox = new CustomEntityBoundingBox(0, 0, 0, 0, 0, 0);
		private World world;
		private double x, y, z;
		private int lastChunkHash;

		public CustomEntity(World world, double x, double y, double z) {
			this.world = Preconditions.checkNotNull(world);
			this.x = x;
			this.y = y;
			this.z = z;
			this.lastChunkHash = customEntities.add(this, x, z);
		}

		public World getWorld() {
			return world;
		}

		public void setWorld(World world) {
			this.world = Preconditions.checkNotNull(world);
		}

		public double x() {
			return x;
		}

		public double y() {
			return y;
		}

		public double z() {
			return z;
		}

		public void setX(double x) {
			this.x = x;
			updateLocation();
		}

		public void setY(double y) {
			this.y = y;
		}

		public void setZ(double z) {
			this.z = z;
			updateLocation();
		}

		public boolean isValid() {
			return valid;
		}

		public void setLocation(Location location) {
			// Recheck each sample: a callback can register a listener mid-flight.
			final CustomEntitySetLocationEvent event = directLocation && location.getClass() == Location.class
					&& CustomEntitySetLocationEvent.getHandlerList().getRegisteredListeners().length == 0
					? null : new CustomEntitySetLocationEvent(this, location);
			this.world = Preconditions.checkNotNull(location.getWorld());
			this.x = location.getX();
			this.y = location.getY();
			this.z = location.getZ();
			updateLocation();
			if (event != null) Bukkit.getPluginManager().callEvent(event);
		}

		private void updateLocation() {
			this.lastChunkHash = customEntities.move(this, lastChunkHash, x, z);
		}

		public Location getLocation() {
			return new Location(world, x, y, z);
		}

		public CustomEntity resizeBoundingBox(double x1, double y1, double z1, double X2, double y2, double z2) {
			this.boundingBox.resize(x1, y1, z1, X2, y2, z2);
			return this;
		}

		public CustomEntityBoundingBox getBoundingBox() {
			return boundingBox;
		}

		public void remove() {
			this.valid = false;
			customEntities.remove(this, lastChunkHash);
			onRemove();
		}

		protected abstract void onRemove();

		public class CustomEntityBoundingBox extends BoundingBox {

			public CustomEntityBoundingBox(double x1, double y1, double z1, double x2, double y2, double z2) {
				super(x1, y1, z1, x2, y2, z2);
			}

			@Override
			public @NotNull CustomEntityBoundingBox copy() {
				return new CustomEntityBoundingBox(this.minX, this.minY, this.minZ, this.maxX, this.maxY, this.maxZ);
			}

			@Override
			public @NotNull Vector getCenter() {
				return directLocation ? new Vector(x, y, z) : CustomEntity.this.getLocation().toVector();
			}

			@Override
			public @NotNull CustomEntityBoundingBox resize(double x1, double y1, double z1, double x2, double y2, double z2) {
				super.resize(x1, y1, z1, x2, y2, z2);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expand(double negativeX, double negativeY, double negativeZ, double positiveX, double positiveY, double positiveZ) {
				super.expand(negativeX, negativeY, negativeZ, positiveX, positiveY, positiveZ);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expand(double x, double y, double z) {
				super.expand(x, y, z);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expand(double expansion) {
				super.expand(expansion);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expand(double dirX, double dirY, double dirZ, double expansion) {
				super.expand(dirX, dirY, dirZ, expansion);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expand(@NotNull Vector direction, double expansion) {
				super.expand(direction, expansion);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expand(@NotNull BlockFace blockFace, double expansion) {
				super.expand(blockFace, expansion);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expandDirectional(double dirX, double dirY, double dirZ) {
				super.expandDirectional(dirX, dirY, dirZ);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox expandDirectional(@NotNull Vector direction) {
				super.expandDirectional(direction);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox shift(double shiftX, double shiftY, double shiftZ) {
				super.shift(shiftX, shiftY, shiftZ);
				return this;
			}

			@Override
			public @NotNull CustomEntityBoundingBox shift(@NotNull Vector shift) {
				super.shift(shift);
				return this;
			}
		}

	}

	public abstract class Effect extends GameTimer {

		private final EffectRegistration<?> registration;
		private final Participant participant;
		private final ActionbarChannel channel;

		protected Effect(final EffectRegistration<?> registration, final Participant participant, final int maximumCount) {
			super(TaskType.REVERSE, maximumCount);
			this.registration = registration;
			this.participant = participant;
			this.channel = participant.actionbar().newChannel();
		}

		@Override
		public boolean start() {
			if (!channel.isValid()) return false;
			if (super.start()) {
				participant.effects.put(registration, this);
				return true;
			} else return false;
		}

		@Override
		protected void run(int count) {
			channel.update(registration.getManifest().displayName() + "§7: §f" + Math.floor(count / (20.0 / getPeriod()) * 100) / 100 + "초");
		}

		@Override
		protected void onCountSet() {
			channel.update(registration.getManifest().displayName() + "§7: §f" + Math.floor(getCount() / (20.0 / getPeriod()) * 100) / 100 + "초");
		}

		@Override
		protected void onEnd() {
			onSilentEnd();
		}

		@Override
		protected void onSilentEnd() {
			channel.unregister();
			participant.effects.remove(registration, this);
		}

		public Participant getParticipant() {
			return participant;
		}

		public EffectRegistration<?> getRegistration() {
			return registration;
		}
	}

}
