import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration;
import daybreak.abilitywar.ability.AbilityManifest;
import daybreak.abilitywar.ability.event.AbilityDestroyEvent;
import daybreak.abilitywar.ability.event.AbilityRestrictionEvent;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.Game;
import daybreak.abilitywar.game.GameManifest;
import daybreak.abilitywar.game.event.participant.ParticipantAbilitySetEvent;
import daybreak.abilitywar.game.list.mix.Mix;
import daybreak.abilitywar.game.list.mix.synergy.SynergyFactory;
import daybreak.abilitywar.game.manager.AbilityList;
import daybreak.abilitywar.game.manager.GameFactory;
import daybreak.abilitywar.game.manager.effect.registry.EffectRegistry;
import daybreak.abilitywar.game.manager.object.AbilitySelect;
import daybreak.abilitywar.utils.base.collect.Pair;
import daybreak.abilitywar.utils.base.minecraft.nms.IDummy;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.TreeSet;
import java.util.logging.Level;

/** Standalone consumer of the original API. Only for disposable, empty test servers. */
public final class AbilityLifecycleSmoke extends JavaPlugin implements Listener {
    private static List<Player> players;
    private final List<AbilityRegistration> cases = new ArrayList<>();
    private final List<String> registry = new ArrayList<>(), lifecycle = new ArrayList<>();
    private final StringBuilder events = new StringBuilder();
    private IDummy actor, observer;
    private TestGame game;
    private Participant owner;
    private AbilityRegistration current;
    private int index, normal, synergies, failed;

    @GameManifest(name = "Ability lifecycle regression", description = {"Disposable test game"})
    public static final class TestGame extends Game {
        public TestGame() { super(players); }
        @Override protected void progressGame(int seconds) {}
        @Override public AbilitySelect newAbilitySelect() { return null; }
        void begin() { startGame(); }
    }

    @Override public void onEnable() {
        if (!Boolean.getBoolean("abilitywar.gameplaySmoke")) {
            getLogger().warning("Disabled. This fixture requires a disposable test server.");
            return;
        }
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskLater(this, this::prepare, 40);
    }

    private void catalog() throws IOException {
        cases.addAll(AbilityList.values());
        normal = cases.size();
        for (AbilityRegistration entry : cases) registry.add("normal\t" + describe(entry));
        for (AbilityRegistration entry : SynergyFactory.getSynergies()) {
            cases.add(entry);
            synergies++;
            Pair<AbilityRegistration, AbilityRegistration> pair = SynergyFactory.getSynergyBase(entry);
            registry.add("synergy\t" + describe(entry) + "\t" + pair.getLeft().getAbilityClass().getName()
                    + "\t" + pair.getRight().getAbilityClass().getName());
        }
        for (GameFactory.GameRegistration<?> entry : GameFactory.getRegistrations()) {
            registry.add("game\t" + entry.getGameClass().getName() + "\t" + entry.getManifest().name()
                    + "\t" + entry.getCategory() + "\t" + Arrays.toString(entry.getAliases()));
            if (entry instanceof GameFactory.GeneralRegistration) {
                GameFactory.TeamGameRegistration<?> team = ((GameFactory.GeneralRegistration<?>) entry).getTeamGame();
                if (team != null) registry.add("team\t" + team.getGameClass().getName() + "\t" + entry.getGameClass().getName());
            }
        }
        for (EffectRegistry.EffectRegistration<?> entry : EffectRegistry.values()) {
            registry.add("effect\t" + entry.getEffectClass().getName() + "\t" + entry.getManifest().name());
        }
        for (AbilityRegistration entry : AbilityFactory.getRegistrations()) {
            registry.add("factory\t" + describe(entry));
            // Also exercise hidden standalone abilities. Specialized game roles require their own game.
            if (!cases.contains(entry) && entry.getAbilityClass().getName().startsWith("daybreak.abilitywar.ability.list.")) {
                cases.add(entry);
            }
        }
        cases.subList(normal, cases.size()).sort(Comparator.comparing(entry -> entry.getAbilityClass().getName()));
        Collections.sort(registry);
        write("registry.tsv", registry);
        for (String line : registry) getLogger().info("REGISTRY " + line);
        require(normal > 0, "Empty ability list");
    }

    private static String describe(AbilityRegistration entry) {
        AbilityManifest info = entry.getManifest();
        return entry.getAbilityClass().getName() + "\t" + info.name() + "\t" + info.rank().name() + "\t"
                + info.species().name() + "\t" + new TreeSet<>(entry.getSettingObjects().keySet());
    }

    private void write(String name, List<String> lines) throws IOException {
        Files.createDirectories(getDataFolder().toPath());
        Files.write(getDataFolder().toPath().resolve(name), lines, StandardCharsets.UTF_8);
    }

    private void prepare() {
        if (!Bukkit.getOnlinePlayers().isEmpty()) {
            getLogger().severe("Aborting in a non-empty world.");
            return;
        }
        try {
            catalog();
            World world = Bukkit.getWorlds().get(0);
            Location spawn = world.getSpawnLocation();
            spawn.setX(spawn.getBlockX() + 0.5);
            spawn.setZ(spawn.getBlockZ() + 0.5);
            spawn.setY(world.getHighestBlockYAt(spawn) + 1);
            actor = NMS.createDummy(spawn);
            observer = NMS.createDummy(spawn.clone().add(3, 0, 0));
            Bukkit.getScheduler().runTaskLater(this, this::begin, 5);
        } catch (Throwable error) {
            fail("prepare", error);
            finish();
        }
    }

    private void begin() {
        try {
            players = Arrays.asList(actor.getBukkitEntity(), observer.getBukkitEntity());
            GameFactory.registerMode(TestGame.class);
            game = new TestGame();
            game.setRestricted(true);
            require(game.start(), "Could not start test game");
            game.begin();
            owner = game.getParticipant(players.get(0));
            require(owner != null, "Missing participant");
            next();
        } catch (Throwable error) {
            fail("begin", error);
            finish();
        }
    }

    @EventHandler public void onAssign(ParticipantAbilitySetEvent event) {
        if (event.getParticipant() != owner) return;
        if (event.getNewAbility().getRegistration() == current
                || (event.getNewAbility() instanceof Mix && SynergyFactory.isSynergy(current))) events.append('A');
    }

    @EventHandler public void onRestrict(AbilityRestrictionEvent event) {
        if (event.getParticipant() == owner && event.getAbility().getRegistration() == current) {
            events.append(event.getNewState() ? 'R' : 'C');
        }
    }

    @EventHandler public void onDestroy(AbilityDestroyEvent event) {
        if (event.getParticipant() == owner && event.getAbility().getRegistration() == current) events.append('D');
    }

    private void next() {
        if (index == cases.size()) {
            finish();
            return;
        }
        current = cases.get(index++);
        events.setLength(0);
        String phase = "assign";
        try {
            game.setRestricted(true);
            AbilityBase ability;
            if (SynergyFactory.isSynergy(current)) {
                Pair<AbilityRegistration, AbilityRegistration> pair = SynergyFactory.getSynergyBase(current);
                owner.setAbility(Mix.class);
                Mix mix = (Mix) owner.getAbility();
                mix.setAbility(pair.getLeft(), pair.getRight());
                ability = mix.getSynergy();
            } else {
                owner.setAbility(current);
                ability = owner.getAbility();
            }
            AbilityBase assigned = owner.getAbility();
            require(ability != null && ability.getRegistration() == current && ability.isRestricted(), "Assignment mismatch");
            phase = "clear";
            game.setRestricted(false);
            require(!ability.isRestricted(), "Restriction still set");
            phase = "restrict";
            game.setRestricted(true);
            require(ability.isRestricted(), "Restriction not set");
            phase = "resume";
            game.setRestricted(false);
            require(!ability.isRestricted(), "Restriction did not clear");
            phase = "remove";
            require(owner.removeAbility() == assigned && assigned.isDestroyed() && ability.isDestroyed() && !owner.hasAbility(), "Removal mismatch");
            require(ability.getRunningTimers().isEmpty(), "Running timer left after destroy");
            require("ACRCD".contentEquals(events), "Unexpected events " + events);
            record("PASS");
        } catch (Throwable error) {
            fail(current.getAbilityClass().getName() + " " + phase, error);
            record("FAIL " + phase + " " + error.getClass().getName());
            try {
                if (owner.hasAbility()) owner.removeAbility();
            } catch (Throwable cleanup) {
                fail("cleanup", cleanup);
                finish();
                return;
            }
        }
        Bukkit.getScheduler().runTaskLater(this, this::next, 1);
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void record(String result) {
        String line = current.getAbilityClass().getName() + "\t" + events + "\t" + result;
        lifecycle.add(line);
        getLogger().info("LIFECYCLE " + line);
    }

    private void fail(String phase, Throwable error) {
        failed++;
        getLogger().log(Level.SEVERE, "FAIL " + phase, error);
    }

    private void finish() {
        try {
            write("lifecycle.tsv", lifecycle);
            require(lifecycle.size() == cases.size(), "Incomplete lifecycle coverage");
            if (game != null) game.stop();
        } catch (Throwable error) {
            fail("finish", error);
        } finally {
            if (actor != null) actor.remove();
            if (observer != null) observer.remove();
            getLogger().info("ABILITY LIFECYCLE RESULT registry=" + registry.size() + " normal=" + normal
                    + " synergy=" + synergies + " extra=" + (cases.size() - normal - synergies)
                    + " attempted=" + lifecycle.size() + " failed=" + failed);
            Bukkit.shutdown();
        }
    }
}
