import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.AbilityFactory;
import daybreak.abilitywar.ability.AbilityFactory.AbilityRegistration;
import daybreak.abilitywar.addon.Addon;
import daybreak.abilitywar.addon.AddonLoader;
import daybreak.abilitywar.game.*;
import daybreak.abilitywar.game.AbstractGame.Participant;
import daybreak.abilitywar.game.event.*;
import daybreak.abilitywar.game.list.standard.StandardGame;
import daybreak.abilitywar.game.manager.*;
import daybreak.abilitywar.utils.base.minecraft.nms.*;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.event.*;
import org.bukkit.plugin.java.JavaPlugin;
import java.lang.reflect.*;
import java.util.*;
import java.util.logging.Level;

public final class ExtProbe extends JavaPlugin implements Listener {
    @GameManifest(name="External addon compatibility probe",description={})
    @Category(Category.GameCategory.GAME)
    public static class ProbeGame extends StandardGame {
        public void exercise(){ super.progressGame(3); super.startGame(); }
    }
    private Object current,running,participants;
    private IDummy one,two;
    private int checks,events,grants,failures;
    private boolean done;
    private Throwable callbackError;
    private ProbeGame game;
    private Set<AbilityRegistration> selected=new LinkedHashSet<>();

    @Override public void onEnable(){
        if(!Boolean.getBoolean("abilitywar.gameplaySmoke")) return;
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskLater(this,()->finish(new AssertionError("timeout")),300);
        Bukkit.getScheduler().runTaskLater(this,this::prepare,40);
    }
    private void require(boolean condition,String what){ if(!condition) throw new AssertionError(what); checks++; }
    private void trace(String line){getLogger().info("EXT TRACE "+line);}
    private Object create(ClassLoader loader,String name)throws Exception{
        return Class.forName("daybreak.abilitywar.skabi."+name,true,loader).getConstructor().newInstance();
    }
    private void prepare(){
        try {
            require(Bukkit.getOnlinePlayers().isEmpty(),"isolated test world");
            Addon skabi=AddonLoader.getAddon("SkAbi"),bkue=AddonLoader.getAddon("BkueAddon");
            require(skabi!=null && bkue!=null,"loaded addon pair");
            ClassLoader loader=skabi.getClass().getClassLoader();
            current=create(loader,"expressions.game.ExpCurrentGame");
            participants=create(loader,"expressions.game.participant.ExpParticipants");
            running=create(loader,"conditions.game.CondGameIsRunning");
            for(Method m:participants.getClass().getMethods())if(m.getName().equals("init") && m.getParameterCount()==4){
                Object expr=Array.newInstance(m.getParameterTypes()[0].getComponentType(),1);
                Array.set(expr,0,current);
                require(Boolean.TRUE.equals(m.invoke(participants,expr,0,null,null)),"init(ExpCurrentGame)");
                break;
            }
            Set<String> factory=new TreeSet<>(),selectable=new TreeSet<>();
            for(AbilityRegistration registration:AbilityFactory.getRegistrations())if(registration.getAbilityClass().getName().startsWith("com.bkueAddon.")){
                String name=registration.getManifest().name();
                require(AbilityFactory.getByName(name)==registration,"lookup "+name);
                factory.add(name);
            }
            for(AbilityRegistration registration:AbilityList.values())if(registration.getAbilityClass().getName().startsWith("com.bkueAddon.")){
                String name=registration.getManifest().name();
                require(AbilityList.getByString(name)==registration.getAbilityClass(),"select "+name);
                require(AbilityFactory.getByName(name)==registration,"select factory "+name);
                selectable.add(name);selected.add(registration);
            }
            trace("Bkue factory="+factory.size()+" selectable="+selectable.size()+" "+selectable);
            require(!selectable.isEmpty() && factory.containsAll(selectable),"Bkue registration");
            int modes=0;
            for(GameFactory.GameRegistration<?> registration:GameFactory.getRegistrations())if(registration.getGameClass().getName().startsWith("com.bkueAddon.")){
                trace("Bkue game="+registration.getGameClass().getName()+" name="+registration.getManifest().name());
                require(GameFactory.getByName(registration.getManifest().name())==registration,"mode lookup");
                modes++;
            }
            require(modes>0,"Bkue mode missing");
            Location spawn=Bukkit.getWorlds().get(0).getSpawnLocation();
            spawn.setY(spawn.getWorld().getHighestBlockYAt(spawn)+1);
            one=NMS.createDummy(spawn);
            two=NMS.createDummy(spawn.clone().add(3,0,0));
            Bukkit.getScheduler().runTaskLater(this,this::exercise,5);
        } catch(Throwable t){finish(t);}
    }
    private void inspect(String phase,Event event,boolean expectRunning){
        try {
            Object value=current.getClass().getMethod("getSingle",Event.class).invoke(current,event);
            boolean condition=(boolean)running.getClass().getMethod("check",Event.class).invoke(running,event);
            require(condition==expectRunning && condition==GameManager.isGameRunning(),phase+" condition");
            require(value==GameManager.getGame() && (expectRunning?value==game:value==null),phase+" current");
            String count="n/a";
            if(value!=null && game.isRunning()){
                Object[] result=(Object[])participants.getClass().getMethod("getArray",Event.class).invoke(participants,event);
                require(result.length==2 && Arrays.equals(result,game.getParticipants().toArray()),phase+" participants");
                count=result.length+" order=true";
            }
            trace("SkAbi "+phase+" current="+(value!=null)+" running="+condition+" participants="+count);
            events++;
        }catch(Throwable t){callbackError=t;}
    }
    @EventHandler(priority=EventPriority.MONITOR) public void ready(GameReadyEvent e){if(e.getGame()==game) inspect("ready",e,false);}
    @EventHandler(priority=EventPriority.MONITOR) public void start(GameStartEvent e){if(e.getGame()==game) inspect("start",e,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void end(GameEndEvent e){if(e.getGame()==game) inspect("end",e,true);}
    @EventHandler(priority=EventPriority.MONITOR) public void credit(GameCreditEvent e){
        if(e.getGame()!=game)return;
        inspect("credit",e,true);
        trace("Bkue credits="+e.getCredits());
        if(!e.getCredits().toString().contains("BkueNewbie"))callbackError=new AssertionError("missing addon credit");
    }
    private void exercise(){
        try{
            GameFactory.registerMode(ProbeGame.class);
            game=new ProbeGame();
            game.addParticipant(one.getBukkitEntity());
            game.addParticipant(two.getBukkitEntity());
            require(game.start(),"start");
            game.exercise();
            game.setRestricted(true);
            Participant owner=game.getParticipant(one.getBukkitEntity());
            for(AbilityRegistration registration:selected){
                try{
                    owner.setAbility(registration);
                    AbilityBase a=owner.getAbility();
                    require(a.getRegistration()==registration,"assigned");
                    owner.removeAbility();
                    require(a.isDestroyed(),"destroyed");
                    grants++;
                }catch(Throwable failure){
                    failures++;
                    trace("Bkue assignment exception="+registration.getAbilityClass().getSimpleName()+" "+failure);
                    owner.removeAbility();
                }
            }
            trace("Bkue assigned-destroyed="+grants+" failures="+failures);
            require(grants>0,"no successful assignment");
            require(game.stop(),"stop");
            inspect("stopped",new GameEndEvent(game),false);
            if(callbackError!=null)throw callbackError;
            require(events==5,"event count="+events);
            finish(null);
        }catch(Throwable t){finish(t);}
    }
    private void finish(Throwable error){
        if(done)return;
        done=true;
        try{
            if(error!=null)getLogger().log(Level.SEVERE,"EXT failure",error);
            getLogger().info("EXT RESULT checks="+checks+" events="+events+" assignmentErrors="+failures+" failed="+(error==null?0:1));
            if(GameManager.getGame()==game && game!=null)game.stop();
            if(one!=null)one.remove();if(two!=null)two.remove();
        }finally{Bukkit.shutdown();}
    }
}
