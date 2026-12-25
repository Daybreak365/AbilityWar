package fixture.checks;

import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.AbilityManifest;
import daybreak.abilitywar.ability.SubscribeEvent;
import daybreak.abilitywar.addon.Addon;
import daybreak.abilitywar.addon.AddonLoader;
import daybreak.abilitywar.game.AbstractGame.GameTimer;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.Game;
import daybreak.abilitywar.game.GameManager;
import daybreak.abilitywar.game.GameManifest;
import daybreak.abilitywar.game.event.GameCreditEvent;
import daybreak.abilitywar.game.manager.AbilityList;
import daybreak.abilitywar.game.manager.GameFactory;
import daybreak.abilitywar.game.manager.object.AbilitySelect;
import daybreak.abilitywar.utils.base.concurrent.TimeUnit;
import daybreak.abilitywar.utils.base.minecraft.nms.IDummy;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import daybreak.abilitywar.utils.base.minecraft.version.NMSVersion;
import fixture.hooks.Hooks;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;

import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

public final class Checks extends Addon {
    private static List<Player> players;
    private IDummy first, second;
    private Hooks hooks;
    private Consumer<Throwable> done;
    private boolean enabled;

    @GameManifest(name = "Engine fixture", description = "Disposable test game")
    public static final class Round extends Game {
        public Round() { super(players); }
        @Override protected void progressGame(int seconds) {}
        @Override public AbilitySelect newAbilitySelect() { return null; }
        void begin() { setRestricted(false); startGame(); }
    }

    public abstract static class Parent extends AbilityBase {
        int events;
        protected Parent(Participant participant) { super(participant); }
        @SubscribeEvent private void credit(GameCreditEvent event) { events++; }
    }

    @AbilityManifest(name = "Fixture ability", rank = AbilityManifest.Rank.C, species = AbilityManifest.Species.HUMAN)
    public static final class Sample extends Parent {
        final Cooldown cooldown = new Cooldown(60, 0);
        int ticks, silent;
        public Sample(Participant participant) { super(participant); }
        final class Pulse extends AbilityTimer {
            @Override protected void run(int count) { ticks++; }
            @Override protected void onSilentEnd() { silent++; }
        }
    }

    @Override public void onEnable() {
        enabled = getClassLoader().getAddon() == this;
    }

    static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    public void exercise(Consumer<Throwable> done) throws Exception {
        this.done = done;
        hooks = (Hooks) AddonLoader.getAddon("EngineHooks");
        require(enabled && hooks.constructedBeforeInit && hooks.getClassLoader() != getClassLoader(), "add-on init");
        require(hooks.getDescription().getMinVersion() == NMSVersion.v1_12_R1, "default minVersion");
        require("게임 검사".equals(hooks.getDisplayName()) && "능력 검사".equals(getDisplayName()), "UTF-8 properties");
        for (Addon addon : Arrays.asList(hooks, this)) {
            require(addon.getClassLoader().getResource("addon.yml").toString()
                    .contains(addon.getClassLoader().getPluginFile().getName()), "own resource");
        }

        AbilityFactory.registerAbility(Sample.class);
        AbilityFactory.AbilityRegistration registration = AbilityFactory.getRegistration(Sample.class);
        require(registration.getProvider() == this && !AbilityList.isRegistered(registration), "ability provider");
        AbilityList.registerAbility(Sample.class);
        GameFactory.registerMode(Round.class);
        require(GameFactory.getByName("Engine fixture") == GameFactory.getRegistration(Round.class), "mode lookup");
        require(AbilitySelect.AbilityCollector.EVERY_ABILITY_EXCLUDING_BLACKLISTED.collect(Round.class)
                .contains(Sample.class), "ability draw pool");
        Location origin = Bukkit.getWorlds().get(0).getSpawnLocation().add(0, 3, 0);
        first = NMS.createDummy(origin);
        second = NMS.createDummy(origin.clone().add(3, 0, 0));
        players = Arrays.asList(first.getBukkitEntity(), second.getBukkitEntity());
        runRound(1);
    }

    private void runRound(int number) throws Exception {
        hooks.trace.clear();
        require(GameManager.startGame(Round.class, new String[0]), "start");
        Round game = (Round) GameManager.getGame();
        Hooks.Counter counter = game.getModule(Hooks.Counter.class);
        require(counter != null && counter.getGame() == game && counter.isRunning(), "module in GameReadyEvent");
        game.begin();
        Movement.verify(game, players.get(0).getWorld(), getPlugin());
        TimerOrder order = new TimerOrder(players.get(0).getWorld());
        Participant participant = game.getParticipant(players.get(0));
        participant.setAbility(Sample.class);
        Sample ability = (Sample) participant.getAbility();
        GameCreditEvent credit = new GameCreditEvent(game);
        Bukkit.getPluginManager().callEvent(credit);
        require(ability.events == 1 && credit.getCredits().contains(hooks.getDisplayName()), "credit and inherited handler");

        Set<GameTimer> running = ability.getRunningTimers();
        AbilityBase.AbilityTimer pulse = ability.new Pulse().setPeriod(TimeUnit.TICKS, 1).register();
        require(pulse.start() && ability.cooldown.start() && running.size() == 2, "live timer view");
        require(pulse.pause() && !running.contains(pulse) && pulse.resume() && running.contains(pulse), "pause/resume");
        for (GameTimer timer : running) {
            if (timer instanceof AbilityBase.Cooldown.CooldownTimer) timer.stop(false);
        }
        require(!ability.cooldown.isRunning() && running.size() == 1, "stop by cooldown type");

        Bukkit.getScheduler().runTaskLater(getPlugin(), () -> {
            try {
                order.verify();
                require(counter.counts.equals(Arrays.asList(2, 1)) && ability.ticks > 0, "timer counts");
                require(GameManager.stopGame() && GameManager.getGame() == null, "stop");
                require(!game.hasModule(Hooks.Counter.class) && game.getRunningTimers().isEmpty(), "game cleanup");
                require(ability.isDestroyed() && running.isEmpty() && ability.silent == 1, "ability cleanup");
                Bukkit.getPluginManager().callEvent(new GameCreditEvent(game));
                require(ability.events == 1, "stale handler");
                Bukkit.getLogger().info("ENGINE TRACE " + number + " " + hooks.trace);
                require(hooks.trace.equals(Arrays.asList("ready/false/false/false/2", "register", "START",
                        "start/true/true/true/2", "cooldown-end", "timer-end", "unregister", "END",
                        "end/true/true/true/2")), "lifecycle trace");
                if (number == 1) runRound(2);
                else {
                    first.remove();
                    second.remove();
                    done.accept(null);
                }
            } catch (Throwable error) {
                done.accept(error);
            }
        }, 10);
    }
}
