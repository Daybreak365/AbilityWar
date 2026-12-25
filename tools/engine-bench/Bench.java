package daybreak.abilitywar.utils.base.minecraft;

import com.sun.management.ThreadMXBean;
import daybreak.abilitywar.game.module.EventManager;
import daybreak.abilitywar.utils.base.math.LocationUtil;
import daybreak.abilitywar.utils.base.math.geometry.Circle;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.plugin.EventExecutor;
import org.bukkit.util.Vector;
import java.lang.reflect.*;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.logging.Logger;

public final class Bench {
  static final ThreadMXBean mx=(ThreadMXBean)ManagementFactory.getThreadMXBean();
  static final long tid=Thread.currentThread().getId();
  static volatile long blackhole;
  static String variant;
  static int fork;
  static final int warmup=5, samples=9;
  interface Trial { long run(int n) throws Exception; }
  static void bench(String name,int n,Trial trial) throws Exception {
    long result=trial.run(n);
    for(int rep=-warmup;rep<samples;rep++) {
      long startBytes=mx.getThreadAllocatedBytes(tid), startCpu=mx.getCurrentThreadCpuTime();
      long start=System.nanoTime();
      long check=trial.run(n);
      long stop=System.nanoTime();
      long cpu=mx.getCurrentThreadCpuTime()-startCpu, bytes=mx.getThreadAllocatedBytes(tid)-startBytes;
      blackhole=check;
      if(check!=result) throw new AssertionError("unstable result: "+name);
      if(rep>=0) System.out.printf(Locale.ROOT,"%s\t%d\t%s\t%d\t%d\t%.4f\t%.4f\t%.4f\t%d%n",variant,fork,name,rep,n,(stop-start)/(double)n,cpu/(double)n,bytes/(double)n,check);
    }
  }
  static class Parent extends Event {
    long total;
    public HandlerList getHandlers(){ return null; }
  }
  static final class Child extends Parent {}
  static class Sink extends EventManager.EventObserver {
    final int id;
    Sink(int id) {super(Parent.class,EventPriority.NORMAL,0,Collections.singletonList(Child.class));this.id=id;}
    protected void onEvent(Event event) {((Parent)event).total += id;}
  }
  static void event(int count, boolean child) throws Exception {
    EventManager em=new EventManager();
    for(int i=1;i<=count;i++)em.register(new Sink(i));
    Field field=EventManager.class.getDeclaredField("observers");
    field.setAccessible(true);
    EventExecutor exec=(EventExecutor)((Map<?,?>)field.get(em)).get(EventPriority.NORMAL);
    Parent e=child?new Child():new Parent();
    bench((child?"child":"direct")+count,150000,n->{
       e.total=0;
       for(int i=0;i<n;i++)exec.execute(em,e);
       if(e.total!=(long)n*count*(count+1)/2)throw new AssertionError("callback count");
       return e.total;
    });
  }
  static void empty(boolean removed) throws Exception {
    EventManager em=new EventManager();
    if(removed) {
      Sink sub=new Sink(1);
      em.register(sub);
      em.unregister(sub);
    }
    Field field=EventManager.class.getDeclaredField("observers");
    field.setAccessible(true);
    EventExecutor exec=(EventExecutor)((Map<?,?>)field.get(em)).get(EventPriority.NORMAL);
    Parent e=new Parent();
    bench(removed?"empty":"unknown",150000,n->{
       e.total=0;
       for(int i=0;i<n;i++)exec.execute(em,e);
       if(e.total!=0)throw new AssertionError("callback count");
       return e.total;
    });
  }
  static <T> T proxy(Class<T> c, InvocationHandler h){ return c.cast(Proxy.newProxyInstance(c.getClassLoader(),new Class[]{c},h)); }
  static Player person(int i) {
    Location loc=new Location(null, i*1.15-3, 65+i*.027, i*.3-5.75);
    return proxy(Player.class,(o,m,a)->{
      if(m.getName().equals("getEyeLocation"))return loc.clone();
      throw new AssertionError(m);
    });
  }
  static final class Eyes {
    final Player actor=person(-1);
    final List<LivingEntity> targets=new ArrayList<>();
    final List<Player> viewers=new ArrayList<>();
    long total;
    int calls;
    Eyes() {
      for(int i=0;i<30;i++)viewers.add(person(i));
      targets.addAll(viewers.subList(0,15));
    }
    void send(Player viewer,LivingEntity target,float yaw,float pitch) {
      total=31L*total+Float.floatToIntBits(yaw)*7L+Float.floatToIntBits(pitch);
      calls++;
    }
    long reset(int n) {
      if(calls!=450*n)throw new AssertionError("send count");
      long answer=total;calls=0;total=0;return answer;
    }
    long old(int n) {
      for(int i=0;i<n;i++) {
        for (LivingEntity entity : targets) {
          for (Player player : viewers) {
            Vector direction = actor.getEyeLocation().toVector().subtract(entity.getEyeLocation().toVector());
            send(player, entity, LocationUtil.getYaw(direction), LocationUtil.getPitch(direction));
          }
        }
      }
      return reset(n);
    }
  }
  static final class Ring {
    final Location center; static World world;
    final Circle circle=Circle.of(7,100);
    Ring() {
      Bukkit.setServer(proxy(Server.class,(o,m,a)->{
        switch(m.getName()) {
          case "getName":return "Mock"; case "getLogger":return Logger.getGlobal();
          case "getVersion":case "getBukkitVersion":return "1.15.2-R0.1-SNAPSHOT";
          default:throw new AssertionError(m);
        }
      }));
      world=proxy(World.class,(o,m,a)->{
         switch(m.getName()) {
          case "getMaxHeight":return 256;
          case "getHighestBlockYAt":return 62+(((Integer)a[0]-(Integer)a[1])&1);
          case "isChunkLoaded":return true;
          default:throw new AssertionError(m);
         }
      });
      center=new Location(world,.5,64.125,-.5);
    }
    static long record(Location at,long v) {return v*31+Double.doubleToLongBits(at.getX()+at.getY()+at.getZ());}
    long old(int n) {
      long v=0;
      for(int i=0;i<n;i++)for(Location point:circle.toLocations(center).floor(center.getY()))v=record(point,v);
      return v;
    }
  }
  // Separate bytecode to keep new-only references out of the baseline classpath.
  static final class Updated {
    static void run(Eyes e,Ring r) throws Exception {
      CarpetTrail.Rotation rotation=e::send;
      bench("eyes15x30",1000,n->{
        for(int i=0;i<n;i++)CarpetTrail.facePlayer(e.actor.getEyeLocation(),e.targets,e.viewers,rotation);
        return e.reset(n);
      });
      bench("ring101",4000,n->{
        long v=0;
        for(int i=0;i<n;i++)for(Location point:GroundRing.sample(r.center,r.circle))v=Ring.record(point,v);
        return v;
      });
    }
  }
  public static void main(String[] args) throws Exception {
    variant=args[0]; fork=Integer.parseInt(args[1]);
    mx.setThreadAllocatedMemoryEnabled(true);mx.setThreadCpuTimeEnabled(true);
    event(1,false);event(1,true);event(30,false);event(30,true);
    empty(false);empty(true);
    Eyes eyes=new Eyes();
    Ring ring=new Ring();
    if(variant.equals("old")) {bench("eyes15x30",1000,eyes::old);bench("ring101",4000,ring::old);}
    else Updated.run(eyes,ring);
  }
}
