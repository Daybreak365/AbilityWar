package daybreak.abilitywar.utils.base.minecraft;
import daybreak.abilitywar.utils.base.math.geometry.Circle;
import org.bukkit.*;
import org.bukkit.block.Block;
import java.util.logging.Logger;

public final class Terrain {
  static World world;
  static final Circle circle=Circle.of(7,100);
  static Location center;
  static Block block(boolean air) {
    return Bench.proxy(Block.class,(o,m,a)->{
      if(m.getName().equals("isEmpty"))return air;
      throw new AssertionError(m);
    });
  }
  static long old(int n) {
    long v=0;
    for(int i=0;i<n;i++)for(Location point:circle.toLocations(center).floor(center.getY()))v=Bench.Ring.record(point,v);
    return v;
  }
  static long updated(int n) {
    long v=0;
    for(int i=0;i<n;i++)for(Location point:GroundRing.sample(center,circle))v=Bench.Ring.record(point,v);
    return v;
  }
  public static void main(String[] args) throws Exception {
    Bench.variant=args[0]; Bench.fork=Integer.parseInt(args[1]);
    Bench.mx.setThreadAllocatedMemoryEnabled(true);Bench.mx.setThreadCpuTimeEnabled(true);
    Bukkit.setServer(Bench.proxy(Server.class,(o,m,a)->{
      switch(m.getName()) {
        case "getName":return "Mock"; case "getLogger":return Logger.getGlobal();
        case "getVersion":case "getBukkitVersion":return "1.15.2-R0.1-SNAPSHOT";
        default:throw new AssertionError(m);
      }
    }));
    final Block air=block(true),solid=block(false);
    world=Bench.proxy(World.class,(o,m,a)->{
      switch(m.getName()) {
        case "getMaxHeight":return 256;
        case "getHighestBlockYAt":return 79;
        case "getBlockAt": int y=(Integer)a[1]; return (y==79 || y<64)?solid:air;
        case "isChunkLoaded":return true;
        default:throw new AssertionError(m);
      }
    });
    center=new Location(world,.5,64.125,-.5);
    Bench.bench("ring101roof",700,Bench.variant.equals("old")?Terrain::old:Terrain::updated);
  }
}
