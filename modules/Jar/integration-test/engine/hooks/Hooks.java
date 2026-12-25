package fixture.hooks;

import daybreak.abilitywar.ability.event.AbilityCooldownEndEvent;
import daybreak.abilitywar.addon.Addon;
import daybreak.abilitywar.game.AbstractGame;
import daybreak.abilitywar.game.GameManager;
import daybreak.abilitywar.game.event.GameCreditEvent;
import daybreak.abilitywar.game.event.GameEndEvent;
import daybreak.abilitywar.game.event.GameReadyEvent;
import daybreak.abilitywar.game.event.GameStartEvent;
import daybreak.abilitywar.game.module.Module;
import daybreak.abilitywar.game.module.ModuleBase;
import daybreak.abilitywar.utils.base.concurrent.TimeUnit;
import fixture.checks.Checks.Round;
import org.bukkit.Bukkit;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

import java.util.ArrayList;
import java.util.List;

public final class Hooks extends Addon implements Listener {
    public final List<String> trace = new ArrayList<>();
    public final boolean constructedBeforeInit = getDescription() == null && getClassLoader() == null;
    private List<AbstractGame.Participant> participants;

    @Override public void onEnable() {
        Bukkit.getPluginManager().registerEvents(this, getPlugin());
    }

    @ModuleBase(Counter.class)
    public final class Counter extends AbstractGame.GameTimer implements Module {
        public final List<Integer> counts = new ArrayList<>();
        public Counter(AbstractGame game) {
            game.super(TaskType.REVERSE, 2);
            setPeriod(TimeUnit.TICKS, 1);
        }
        @Override public void register() { trace.add("register"); start(); }
        @Override protected void run(int count) { counts.add(count); }
        @Override protected void onEnd() { trace.add("timer-end"); }
        @Override public void unregister() { trace.add("unregister"); }
    }

    private void record(String phase, AbstractGame game) {
        boolean same = participants.equals(new ArrayList<>(game.getParticipants()));
        trace.add(phase + "/" + GameManager.isGameRunning() + "/" + (GameManager.getGame() == game)
                + "/" + game.isGameStarted() + "/" + (same ? participants.size() : -1));
    }

    @EventHandler public void ready(GameReadyEvent event) {
        if (!(event.getGame() instanceof Round)) return;
        AbstractGame game = event.getGame();
        participants = new ArrayList<>(game.getParticipants());
        record("ready", game);
        game.addModule(new Counter(game));
        game.attachObserver((AbstractGame.Observer) update -> trace.add(update.name()));
    }

    @EventHandler public void start(GameStartEvent event) {
        if (event.getGame() instanceof Round) record("start", event.getGame());
    }

    @EventHandler public void credit(GameCreditEvent event) {
        if (event.getGame() instanceof Round) event.addCredit(getDisplayName());
    }

    @EventHandler public void cooldown(AbilityCooldownEndEvent event) {
        if (event.getAbility().getGame() instanceof Round) trace.add("cooldown-end");
    }

    @EventHandler public void end(GameEndEvent event) {
        if (event.getGame() instanceof Round) record("end", event.getGame());
    }
}
