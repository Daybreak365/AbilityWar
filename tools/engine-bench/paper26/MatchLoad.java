import com.destroystokyo.paper.event.server.ServerTickEndEvent;
import daybreak.abilitywar.game.list.standard.StandardGame;
import daybreak.abilitywar.game.GameManifest;
import daybreak.abilitywar.game.manager.GameFactory;
import daybreak.abilitywar.utils.base.minecraft.nms.NMS;
import daybreak.abilitywar.utils.base.minecraft.nms.IDummy;
import daybreak.abilitywar.ability.list.*;
import daybreak.abilitywar.ability.AbilityBase;
import daybreak.abilitywar.ability.decorator.ActiveHandler;
import org.bukkit.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.entity.*;
import org.bukkit.event.player.PlayerMoveEvent;
import org.bukkit.plugin.java.JavaPlugin;
import java.util.Arrays;
import java.util.List;
import java.lang.management.ManagementFactory;

// Temporary isolated Paper 26.3 benchmark. Stops the disposable server when finished.
public final class MatchLoad extends JavaPlugin implements Runnable, Listener {
    @GameManifest(name="Daily",description={"Test"})
    public static final class Match extends StandardGame {
        public Match(){super();}
        @Override protected void progressGame(int seconds){}
        void begin(){setRestricted(false); startGame();}
    }
    List<Class<? extends AbilityBase>> classes;
    Match game;
    Player[] p=new Player[12];
    IDummy[] d=new IDummy[12];
    Location[] loc=new Location[12];
    int t=-200, endTick=-1, moves,hits;
    long sum;
    boolean ready,done;
    // 0..399 normal, 400..799 ten casts, 800..859 pin test chunks and settle,
    // 860..1059 normal, 1060..1299 six casts with the area kept loaded.
    static final int N=1300;
    int casts;
    long terrainHash;
    long[] full=new long[N], cpu=new long[N], alloc=new long[N], events=new long[N], eventAlloc=new long[N];
    com.sun.management.ThreadMXBean bean=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
    long lastCPU,lastBytes;
    @Override public void onEnable(){
        if (!Boolean.getBoolean("abilitywar.gameplaySmoke")) return;
        Bukkit.getPluginManager().registerEvents(this,this);
        Bukkit.getScheduler().runTaskLater(this,this::setup,40);
    }
    void setup(){
        try{
            if (!Bukkit.getOnlinePlayers().isEmpty()) throw new AssertionError();
            classes = Arrays.asList(Yeti.class, Sniper.class, Ares.class, Themis.class,
        VictoryBySword.class, Hedgehog.class, Celebrity.class, Vampire.class, Reverse.class, Nex.class, Ruber.class, SwordMaster.class);
            GameFactory.registerMode(Match.class);
            game=new Match();
            World w=Bukkit.getWorlds().get(0);
            for (int x=-2;x<=1;x++)for (int z=-2;z<=1;z++)w.getChunkAt(x,z);
            w.setTime(6000);
            for(int i=0;i<p.length;i++){
                loc[i]=new Location(w,(i%4)*2+.5,w.getHighestBlockYAt(0,0)+1,(i/4)*2+.5);
                d[i]=NMS.createDummy(loc[i].clone());
                p[i]=d[i].getBukkitEntity();
                game.addParticipant(p[i]);
            }
            Bukkit.getScheduler().runTaskLater(this,this::launch,5);
        }catch(Throwable e){fail(e);}
    }
    void launch(){
        try{
            if (!game.start())throw new AssertionError("start");
            game.begin();
            for(int i=0;i<p.length;i++)game.getParticipant(p[i]).setAbility(classes.get(i));
            getLogger().info("DAY ready");
            ready=true;
            Bukkit.getScheduler().runTaskTimer(this,this,2,1);
        }catch(Throwable e){fail(e);}
    }
    void fail(Throwable e){ready=false;done=true;e.printStackTrace();Bukkit.shutdown();}
    void validate(){
        if(!game.isGameStarted()||!game.isRunning()||game.getParticipants().size()!=12)throw new AssertionError("invalid game");
        for(int i=0;i<p.length;i++){
            AbilityBase a=game.getParticipant(p[i]).getAbility();
            if(!classes.get(i).isInstance(a)||a.isRestricted()||!p[i].isValid())throw new AssertionError("participant "+i+" / "+a+" / "+p[i].isValid());
        }
    }
    @EventHandler(priority=EventPriority.MONITOR)
    public void end(ServerTickEndEvent e) {
        if(!ready||done||t<=0||t>N)return;
        if(endTick!=-1 && e.getTickNumber()!=endTick+1){ fail(new AssertionError("tick gap")); return; }
        endTick=e.getTickNumber();
        full[t-1]=Math.round(e.getTickDuration()*1e6);
    }
    void verifyTerrain() {
        int snow=0;
        long terrain=0;
        World w=loc[0].getWorld();
        for(int x=-16;x<=16;x++)for(int z=-16;z<=16;z++)for(int y=loc[0].getBlockY()-1;y<=loc[0].getBlockY()+1;y++){
            Material m=w.getBlockAt(x,y,z).getType();
            if(m==Material.SNOW_BLOCK || m==Material.SNOW)snow++;
            terrain=terrain*31+m.name().hashCode();
        }
        if(snow==0)throw new AssertionError("no snow "+loc[0]+" "+p[0].getLocation());
        if (snow != 1432 || terrain != 4824502148669850820L) throw new AssertionError("terrain "+snow+" / "+terrain);
        terrainHash=terrainHash*31+terrain;
        casts++;
    }
    @Override public void run(){
        if(done)return;
        try{
            long nowCpu=bean.getCurrentThreadCpuTime(), bytes=bean.getCurrentThreadAllocatedBytes();
            if(t>0){cpu[t-1]=nowCpu-lastCPU;alloc[t-1]=bytes-lastBytes;}
            lastBytes=bytes; lastCPU=nowCpu;
            if(t==N){
                done=true;
                validate();
                if(Arrays.stream(full).min().getAsLong()<=0 || moves!=3600||hits!=150)throw new AssertionError();
                String[] keys = {"tickNs","cpuNs","bytes","eventNs","eventBytes"};
                long[][] values = {full,cpu,alloc,events,eventAlloc};
                for (int i=0;i<keys.length;i++) for(int from=0;from<N;from+=100) {
                    getLogger().info("SAMPLES "+keys[i]+" "+from+" "+Arrays.toString(Arrays.copyOfRange(values[i],from,from+100)));
                }
                if (casts != 16) throw new AssertionError("casts "+casts);
                getLogger().info("MATCH RESULT ok casts="+casts+" hash="+terrainHash+" moves="+moves+" hits="+hits+" checksum="+sum+" timers="+game.getRunningTimers().size());
                game.stop();
                for(IDummy dummy:d)dummy.remove();
                Bukkit.shutdown();
                return;
            }
            if(t==-190)validate();
            if (t == 800) {
                for(int x=-2;x<=1;x++) for(int z=-2;z<=1;z++) {
                    if(!loc[0].getWorld().addPluginChunkTicket(x,z,this)) throw new AssertionError("ticket");
                }
            }
            int phase = t >= 1060 ? t-1060 : t >= 400 && t < 800 ? t-400 : -1;
            if (phase >= 0 && phase % 40 == 20) {
                verifyTerrain();
                game.getParticipant(p[0]).setAbility(Yeti.class);
            } else if (phase >= 0 && phase % 40 == 0) {
                Player player=p[0];
                if (!((ActiveHandler)game.getParticipant(player).getAbility()).ActiveSkill(Material.IRON_INGOT,AbilityBase.ClickType.RIGHT_CLICK)) throw new AssertionError("Yeti");
            } else if((t<400 && Math.floorMod(t,200)>=100) || (t>=960 && t<1060)){
                long start=System.nanoTime();
                for(int i=0;i<p.length;i++){
                    double x=0.2*(Math.floorMod(t,20)-10);
                    Location from=loc[i].clone().add(x,0,0),to=from.clone().add(.2,0,0);
                    PlayerMoveEvent e=new PlayerMoveEvent(p[i],from,to);
                    Bukkit.getPluginManager().callEvent(e);
                    if(t>=0){moves++;sum=sum*31+Double.doubleToLongBits(e.getTo().getX())+(e.isCancelled()?1:0);}
                }
                if(t%2==0){
                    int i=Math.floorMod(t/2,6)*2;
                    EntityDamageByEntityEvent hit=new EntityDamageByEntityEvent(p[i],p[i+1],EntityDamageEvent.DamageCause.ENTITY_ATTACK,4.0);
                    Bukkit.getPluginManager().callEvent(hit);
                    if(t>=0){hits++;sum=sum*31+Double.doubleToLongBits(hit.getDamage())+(hit.isCancelled()?1:0);}
                }
                if(t>=0){events[t]=System.nanoTime()-start;eventAlloc[t]=bean.getCurrentThreadAllocatedBytes()-bytes;}
            }
            t++;
        }catch(Throwable e){fail(e);}
    }
}
