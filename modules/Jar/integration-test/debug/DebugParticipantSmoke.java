import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.AbilityManifest;
import daybreak.abilitywar.game.AbstractGame;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.Game;
import daybreak.abilitywar.game.ParticipantStrategy;
import daybreak.abilitywar.game.list.debug.DebugMode;
import daybreak.abilitywar.game.list.mix.Mix;
import daybreak.abilitywar.game.list.mix.MixGame;
import daybreak.abilitywar.game.list.mix.debug.MixDebugMode;
import daybreak.abilitywar.game.list.standard.StandardGame;
import daybreak.abilitywar.game.manager.GameFactory;
import daybreak.abilitywar.game.manager.effect.Stun;
import daybreak.abilitywar.game.module.DummyManager;
import daybreak.abilitywar.utils.base.concurrent.TimeUnit;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.plugin.RegisteredListener;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Collection;
import java.util.Collections;
import java.util.UUID;
import java.util.logging.Level;

public final class DebugParticipantSmoke extends JavaPlugin {
    private int tests = 0;
    private int mode = 0;
    private int initialListeners;
    private Game game;
    private DummyManager manager;

    @AbilityManifest(name = "Debug cleanup probe", rank = AbilityManifest.Rank.C, species = AbilityManifest.Species.HUMAN)
    public static class Probe extends AbilityBase {
        public Probe(Participant participant) {
            super(participant);
            new AbilityTimer() { @Override protected void run(int count) {} }.start();
        }
    }

    @Override public void onEnable() {
        if (!Boolean.getBoolean("abilitywar.gameplaySmoke")) return;
        Bukkit.getScheduler().runTaskLater(this, () -> {
            if (!Bukkit.getOnlinePlayers().isEmpty()) throw new IllegalStateException("Use an empty disposable test world");
            GameFactory.registerMode(DebugMode.class);
            GameFactory.registerMode(MixDebugMode.class);
            AbilityFactory.registerAbility(Probe.class);
            begin();
        }, 40);
    }

    private void begin() {
        try {
            switch (mode) {
                case 0: game = new StandardGame(); break;
                case 1: game = new MixGame(); break;
                case 2: game = new DebugMode(); break;
                case 3: game = new MixDebugMode(); break;
                default: finish(null); return;
            }
            require(game.start(), "start");
            require(game.getParticipants().isEmpty(), "empty game");
            initialListeners = listeners();
            manager = mode < 2 ? new DummyManager(game) : game.getModule(DummyManager.class);
            Location spawn = Bukkit.getWorlds().get(0).getSpawnLocation();
            spawn.setY(spawn.getWorld().getHighestBlockYAt(spawn) + 1);
            manager.createDummy(spawn);
            Bukkit.getScheduler().runTaskLater(this, this::check, 5);
        } catch (Throwable t) { finish(t); }
    }

    private int listeners() {
        int count = 0;
        for (RegisteredListener listener : PlayerLoginEvent.getHandlerList().getRegisteredListeners()) {
            if (listener.getPlugin() == AbilityWar.getPlugin()) count++;
        }
        return count;
    }

    private Collection<?> observers() throws Exception {
        Field sessionField = AbstractGame.class.getDeclaredField("session");
        sessionField.setAccessible(true);
        Object session = sessionField.get(game);
        Field observerField = session.getClass().getDeclaredField("observers");
        observerField.setAccessible(true);
        return (Collection<?>) observerField.get(session);
    }

    private void check() {
        try {
            require(game.getParticipants().size() == 1, "one dummy");
            Participant participant = game.getParticipants().iterator().next();
            UUID id = participant.getPlayer().getUniqueId();
            require(listeners() == initialListeners + 1, "one login listener");
            int timers = game.getRunningTimers().size(), observers = observers().size();
            for (int i = 0; i < 20; i++) game.addParticipant(participant.getPlayer());
            require(participant == game.getParticipant(id), "same participant");
            require(listeners() == initialListeners + 1, "no extra listeners");
            require(game.getRunningTimers().size() == timers, "no extra timers");
            require(observers().size() == observers && observers().contains(participant), "one observer");
            if (mode == 3) {
                Method factory = MixDebugMode.class.getDeclaredMethod("newParticipantStrategy", Collection.class);
                factory.setAccessible(true);
                ParticipantStrategy strategy = (ParticipantStrategy) factory.invoke(game, Collections.singletonList(participant.getPlayer()));
                require(listeners() == initialListeners + 2, "one login listener per initial player");
                require(game.getRunningTimers().size() == timers + 1, "one initial player timer");
                strategy.removeParticipant(id);
                require(game.getRunningTimers().size() == timers && observers().size() == observers, "explicit removal");
            }
            if (mode >= 2) {
                participant.setAbility(Probe.class);
                AbilityBase ability = participant.getAbility();
                AbilityBase child = ability instanceof Mix ? ((Mix) ability).getFirst() : ability;
                Stun.apply(participant, TimeUnit.TICKS, 150);
                require(!participant.getEffects().isEmpty() && !child.getRunningTimers().isEmpty(), "active effect and ability timer");
                require(manager.clearDummies() == 1, "clear one");
                require(manager.clearDummies() == 0, "clear twice");
                require(!game.isParticipating(id) && game.getParticipants().isEmpty(), "removed from strategy");
                require(ability.isDestroyed() && child.isDestroyed(), "destroy ability and mix owner");
                require(child.getRunningTimers().isEmpty() && !participant.actionbar().isRunning(), "stop participant timers");
                require(participant.getEffects().isEmpty(), "remove effects");
                require(!observers().contains(participant) && listeners() == initialListeners, "unregister observer and listener");
                require(game.getRunningTimers().size() == timers - 1, "no leaked timers");
                game.removeParticipant(id);
                require(listeners() == initialListeners, "repeated removal");
            } else {
                require(manager.clearDummies() == 1, "clear entity");
                require(game.getParticipant(id) == participant, "other games retain participant");
            }
            require(game.stop(), "stop");
            getLogger().info("PASS " + game.getClass().getSimpleName() + " checks=" + tests);
            mode++;
            Bukkit.getScheduler().runTaskLater(this, this::begin, 5);
        } catch (Throwable t) { finish(t); }
    }

    private void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(game.getClass().getSimpleName() + " " + reason);
        tests++;
    }
    private void finish(Throwable error) {
        if (error != null) getLogger().log(Level.SEVERE, "Debug smoke failure", error);
        getLogger().info("DEBUG SMOKE RESULT checks=" + tests + " failed=" + (error == null ? 0 : 1));
        Bukkit.shutdown();
    }
}
