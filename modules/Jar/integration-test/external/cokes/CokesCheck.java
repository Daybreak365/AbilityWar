package fixture.cokes;
import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.event.AbilityCooldownEndEvent;
import daybreak.abilitywar.ability.event.AbilityCooldownResetEvent;
import daybreak.abilitywar.addon.Addon;
import daybreak.abilitywar.addon.AddonLoader;
import daybreak.abilitywar.game.AbstractGame;
import daybreak.abilitywar.game.AbstractGame.GameTimer;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.Game;
import daybreak.abilitywar.game.GameManager;
import daybreak.abilitywar.game.GameManifest;
import daybreak.abilitywar.game.event.*;
import daybreak.abilitywar.game.manager.AbilityList;
import daybreak.abilitywar.game.manager.GameFactory;
import daybreak.abilitywar.game.manager.object.AbilitySelect;
import daybreak.abilitywar.utils.base.minecraft.nms.IDummy;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import com.cokes86.cokesaddon.ability.list.Boxer;
import com.cokes86.cokesaddon.ability.list.Cokes;
import com.cokes86.cokesaddon.game.module.roulette.Roulette;
import com.cokes86.cokesaddon.game.module.roulette.RouletteRegister;
import com.cokes86.cokesaddon.game.module.roulette.effect.list.CooldownReset;
import com.cokes86.cokesaddon.util.timer.CombatTimer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.plugin.RegisteredListener;
import java.util.*;
import java.util.function.Consumer;

public final class CokesCheck extends Addon implements Listener {
    static List<Player> players;
    IDummy first, second;
    Consumer<Throwable> done;
    Addon addon;
    List<String> log = new ArrayList<>();
    int registered;
    Roulette instance;
    AbilityBase current;
    int ends, resets;
    @GameManifest(name="External Cokes test",description="Fixture")
    public static final class Round extends Game {
        public Round(){ super(players); }
        @Override protected void progressGame(int seconds){}
        @Override public AbilitySelect newAbilitySelect(){return null;}
        void begin(){setRestricted(false);startGame();}
    }
    void require(boolean b, String msg){if(!b)throw new AssertionError(msg + " trace=" + log);}
    @EventHandler(priority=EventPriority.LOWEST)
    public void readyBegin(GameReadyEvent e){log.add("beforeReady=" + e.getGame().hasModule(Roulette.class));}
    @EventHandler(priority=EventPriority.MONITOR)
    public void readyEnd(GameReadyEvent e){
        instance=e.getGame().getModule(Roulette.class);
        log.add("afterReady=" + (instance!=null));
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void began(GameStartEvent e){log.add("started="+instance.isRunning());}
    @EventHandler(priority=EventPriority.MONITOR)
    public void ended(GameEndEvent e){log.add("end="+e.getGame().hasModule(Roulette.class));}
    @EventHandler(priority=EventPriority.MONITOR)
    public void cooldownEnd(AbilityCooldownEndEvent e){ if(e.getAbility()==current){ ends++;log.add("coolEnd");}}
    @EventHandler(priority=EventPriority.MONITOR)
    public void reset(AbilityCooldownResetEvent e){ if(e.getAbility()==current){ resets++;log.add("reset");}}
    public void exercise(Consumer<Throwable> done)throws Exception {
        this.done=done;
        addon=AddonLoader.getAddon("CokesAddon");
        require(addon!=null && "2.2.3".equals(addon.getDescription().getVersion()),"wrong addon");
        require(Roulette.class.getClassLoader()==addon.getClassLoader() && CooldownReset.class.getClassLoader()==addon.getClassLoader(),"class ownership");
        require(RouletteRegister.isEnabled() && RouletteRegister.getPriority(CooldownReset.class)>0,"roulette config");
        for(AbilityFactory.AbilityRegistration r:AbilityFactory.getRegistrations()) if(r.getProvider()==addon)registered++;
        Bukkit.getLogger().info("COKES TRACE v2.2.3 registered="+registered+" roulette="+RouletteRegister.getMapPairs().size());
        Bukkit.getPluginManager().registerEvents(this,getPlugin());
        GameFactory.registerMode(Round.class);
        Location start=Bukkit.getWorlds().get(0).getSpawnLocation().add(0,3,0);
        first=NMS.createDummy(start);second=NMS.createDummy(start.clone().add(3,0,0));
        players=Arrays.asList(first.getBukkitEntity(),second.getBukkitEntity());
        run(1);
    }
    int rouletteCount(Round game){
        int count=0;
        for(GameTimer timer:game.getRunningTimers()) if(timer.getClass().getName().startsWith(Roulette.class.getName()+"$"))count++;
        return count;
    }
    void apply(Participant p,int expected) {
        current=p.getAbility();
        ends=resets=0;
        int count=0;
        for(GameTimer timer:current.getTimers()) if(timer instanceof AbilityBase.Cooldown.CooldownTimer) {
            require(timer.start(),"could not start cooldown");
            count++;
        }
        require(count==expected, "count "+count+" expected "+expected);
        new CooldownReset().apply(p);
        require(ends==count && resets==1,"callbacks");
        for(GameTimer timer:current.getTimers()) if(timer instanceof AbilityBase.Cooldown.CooldownTimer) require(!timer.isRunning(),"running cooldown");
        current=null;
    }
    void run(int round)throws Exception {
        log.clear();
        Roulette previous=instance;
        require(GameManager.startGame(Round.class,new String[0]),"start");
        Round game=(Round) GameManager.getGame();
        require(previous!=instance && instance!=null && instance==game.getModule(Roulette.class),"roulette module");
        require(!instance.isRunning(),"running too soon");
        game.begin();
        require(instance.isRunning() && rouletteCount(game)==1,"not running");
        Bukkit.getPluginManager().callEvent(new InvincibilityStatusChangeEvent(game,true));
        require(!instance.isRunning() && rouletteCount(game)==0,"pause roulette");
        Bukkit.getPluginManager().callEvent(new InvincibilityStatusChangeEvent(game,false));
        require(instance.isRunning() && rouletteCount(game)==1,"resume roulette");
        log.add("roulette=1,0,1");
        Participant a=game.getParticipant(players.get(0)), b=game.getParticipant(players.get(1));
        a.setAbility(Boxer.class); b.setAbility(Cokes.class);
        AbilityBase boxer=a.getAbility(), cokes=b.getAbility();
        require(boxer.getRegistration().getProvider()==addon && cokes.getRegistration().getProvider()==addon,"provider");
        require(AbilityList.isRegistered(boxer.getRegistration()) && AbilityList.isRegistered(cokes.getRegistration()),"pool");
        List<Integer> hits=new ArrayList<>();
        CombatTimer combat=new CombatTimer(boxer,3,true){
            public void combatAction(int n){hits.add(n);}
            public void nonCombatAction(int n){if(n<=2)hits.add(-n);}
        };
        combat.register().start();
        combat.engage();
        apply(a,4);apply(b,2);
        require(combat.isRunning() && boxer.getRunningTimers().contains(combat),"unrelated timer stopped");
        Bukkit.getScheduler().runTaskLater(getPlugin(),()->{
            try {
                require(hits.equals(Arrays.asList(2,1,0,-1,-2)) && !combat.isCombat(),"combat: "+hits);
                require(GameManager.stopGame(),"stop");
                require(!instance.isRunning() && game.getRunningTimers().isEmpty() && !combat.isRunning(),"timers cleanup");
                require(game.getModule(Roulette.class)==null && boxer.isDestroyed() && cokes.isDestroyed(),"module cleanup");
                for(RegisteredListener l:GameStartEvent.getHandlerList().getRegisteredListeners()) require(l.getListener()!=instance,"stale listener");
                require(log.equals(Arrays.asList("beforeReady=false","afterReady=true","started=true","roulette=1,0,1",
                    "coolEnd","coolEnd","coolEnd","coolEnd","reset","coolEnd","coolEnd","reset","end=false")),"event ordering");
                Bukkit.getLogger().info("COKES TRACE round="+round+" "+log+" combat="+hits+" cleanup=ok");
                if(round==1)run(2);else{first.remove();second.remove();done.accept(null);}
            } catch(Throwable e){done.accept(e);}
        },10);
    }
}
