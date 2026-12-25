import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.AbilityManifest;
import daybreak.abilitywar.ability.decorator.ActiveHandler;
import daybreak.abilitywar.ability.decorator.TargetHandler;
import daybreak.abilitywar.ability.event.AbilityActiveSkillEvent;
import daybreak.abilitywar.ability.event.AbilityPreActiveSkillEvent;
import daybreak.abilitywar.ability.event.AbilityPreTargetEvent;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.Game;
import daybreak.abilitywar.game.GameManager;
import daybreak.abilitywar.game.GameManifest;
import daybreak.abilitywar.game.manager.GameFactory;
import daybreak.abilitywar.game.manager.object.AbilitySelect;
import daybreak.abilitywar.utils.base.minecraft.nms.IDummy;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.block.BlockFace;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.block.Action;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** Compile once against the official JAR and run only on empty disposable servers. */
public final class InputSmoke extends JavaPlugin implements Listener {
    private static final List<String> trace = new ArrayList<>();
    private static List<Player> players;
    private IDummy first, second;
    private boolean cancel;
    private long nextInput;
    private InputAbility ability;

    @GameManifest(name = "Input test", description = "Input regression")
    public static class Match extends Game {
        public Match() { super(players); }
        @Override public AbilitySelect newAbilitySelect() { return null; }
        @Override protected void progressGame(int seconds) {}
        void begin() { setRestricted(false); startGame(); }
    }

    @AbilityManifest(name = "Input probe", rank = AbilityManifest.Rank.C, species = AbilityManifest.Species.HUMAN)
    public static class InputAbility extends AbilityBase implements ActiveHandler, TargetHandler {
        boolean accept = true;
        public InputAbility(Participant participant) { super(participant); }
        @Override public boolean usesMaterial(Material item) { return item.name().endsWith("IRON_INGOT"); }
        @Override public boolean ActiveSkill(Material item, ClickType click) {
            trace.add("active-" + click);
            return accept;
        }
        @Override public void TargetSkill(Material item, LivingEntity target) {
            trace.add(target.equals(players.get(1)) ? "target" : "wrong");
        }
    }

    @EventHandler public void before(AbilityPreActiveSkillEvent event) {
        trace.add("pre");
        event.setCancelled(cancel);
    }
    @EventHandler public void after(AbilityActiveSkillEvent event) { trace.add("post"); }
    @EventHandler public void target(AbilityPreTargetEvent event) { trace.add("pre-target"); }

    private void regular(Action action, Event.Result use) {
        Player actor = players.get(0);
        PlayerInteractEvent event = new PlayerInteractEvent(actor, action,
                actor.getInventory().getItemInMainHand(), null, BlockFace.SELF);
        event.setUseItemInHand(use);
        Bukkit.getPluginManager().callEvent(event);
    }

    private void entity(boolean cancelled) {
        PlayerInteractAtEntityEvent event = new PlayerInteractAtEntityEvent(players.get(0), players.get(1), new Vector());
        event.setCancelled(cancelled);
        Bukkit.getPluginManager().callEvent(event);
    }

    @Override public void onEnable() {
        if (!Boolean.getBoolean("abilitywar.gameplaySmoke")) return;
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTaskLater(this, () -> phase(0), 20);
    }

    private void phase(int phase) {
        try {
            // The production gate uses wall time. After a stalled startup
            // many ticks can run back-to-back in less than 250 ms.
            if (System.currentTimeMillis() < nextInput) {
                Bukkit.getScheduler().runTaskLater(this, () -> phase(phase), 1);
                return;
            }
            if (phase > 0) {
                Player actor = players.get(0);
                actor.getInventory().setItemInMainHand(new ItemStack(Material.IRON_INGOT));
                if (ability.isRestricted() || !ability.usesMaterial(actor.getInventory().getItemInMainHand().getType()))
                    throw new AssertionError("actor state before click " + phase);
            }
            if (phase == 0) {
                Location at = Bukkit.getWorlds().get(0).getSpawnLocation().add(0, 3, 0);
                first = NMS.createDummy(at);
                second = NMS.createDummy(at.clone().add(2, 0, 0));
                players = Arrays.asList(first.getBukkitEntity(), second.getBukkitEntity());
                AbilityFactory.registerAbility(InputAbility.class);
                GameFactory.registerMode(Match.class);
                if (!GameManager.startGame(Match.class, new String[0])) throw new AssertionError("start");
                Match match = (Match) GameManager.getGame();
                match.begin();
                Participant owner = match.getParticipant(players.get(0));
                owner.setAbility(InputAbility.class);
                ability = (InputAbility) owner.getAbility();
            } else if (phase == 1) {
                regular(Action.RIGHT_CLICK_AIR, Event.Result.DENY);
                regular(Action.PHYSICAL, Event.Result.ALLOW);
                cancel = true;
                regular(Action.RIGHT_CLICK_AIR, Event.Result.ALLOW);
                cancel = false;
                regular(Action.LEFT_CLICK_AIR, Event.Result.ALLOW);
                entity(false);
            } else {
                entity(true);
                entity(false);
                ability.accept = false;
                entity(false);
                entity(false);
                if (!trace.equals(Arrays.asList("pre", "pre", "active-LEFT_CLICK", "post",
                        "active-RIGHT_CLICK", "post", "active-RIGHT_CLICK", "target"))) throw new AssertionError(trace);
                GameManager.stopGame();
                first.remove();
                second.remove();
                getLogger().info("INPUT RESULT failed=0 " + trace);
                Bukkit.shutdown();
                return;
            }
            nextInput = System.currentTimeMillis() + 350;
            Bukkit.getScheduler().runTaskLater(this, () -> phase(phase + 1), 8);
        } catch (Throwable error) {
            getLogger().severe("INPUT RESULT failed=1 " + trace);
            error.printStackTrace();
            Bukkit.shutdown();
        }
    }
}
