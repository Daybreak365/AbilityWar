#!/usr/bin/env python3
"""Compare six game starts to the unmodified 26.0.2 progress methods.

Run `python3 tools/check-start-sequence.py` with Python 3.9+ and a JDK.
By default the baseline is read from the local Git history. For shallow
checkouts, pass --baseline-root /path/to/unmodified/AbilityWar.

This compiles the actual run() and progressGame() method bodies against
recording substitutes. It checks call order, arguments and progress seconds,
including a seven-second selection pause. Bukkit listeners, world updates,
constructors and the implementation of each recorded call are out of scope.
"""
import argparse
from pathlib import Path
import re
import subprocess
from tempfile import TemporaryDirectory

ROOT = Path(__file__).resolve().parents[1]
BASELINE = "a18d2c94640374b83f4705f9da25175ad4b216e4"
GAME = Path("modules/Plugin/src/daybreak/abilitywar/game")
MODES = ("StandardGame", "StandardTeamGame", "WarGame", "WarTeamGame", "MixGame", "MixTeamGame")
PACKAGE = "daybreak.abilitywar.game"


def source(path, baseline_root):
    if baseline_root:
        return (baseline_root / GAME / path).read_text(encoding="utf-8")
    return subprocess.check_output(
        ["git", "show", f"{BASELINE}:{(GAME / path).as_posix()}"], cwd=ROOT, encoding="utf-8"
    )


def method(text, name):
    # In these classes only the closing method brace has a single tab.
    match = re.search(rf"protected void {name}\(int seconds\).*?\n\t}}", text, re.S)
    if not match:
        raise ValueError(f"Cannot locate {name}(int seconds), check the source layout")
    return match.group()


def write(directory, name, body):
    dest = directory / (name.replace(".", "/") + ".java")
    dest.parent.mkdir(exist_ok=True, parents=True)
    dest.write_text(f"""package {name.rsplit(".", 1)[0]};
import daybreak.abilitywar.game.*;
import org.bukkit.*;
import java.util.*;
import static daybreak.abilitywar.game.Harness.*;
{body}
""", encoding="utf-8")


def fixtures(directory):
    aw = "daybreak.abilitywar"
    game = PACKAGE

    def put(name, body):
        write(directory, name, body)

    put(aw + '.config.Configuration', """public final class Configuration {
 public static final class Settings {
  public static boolean getDrawAbility() {return read("draw",1);}
  public static boolean getSpawnEnable() {return read("spawnEnabled",2);}
  public static Settings getSpawnLocation() {log("getSpawnLocation");return new Settings();}
  public Location toBukkitLocation(){return new Location();}
  public static boolean getNoHunger(){return read("hunger",4);}
  public static boolean getInfiniteDurability(){return read("durability",8);}
  public static boolean getClearWeather(){return read("weather",16);}
 }
}""")
    put(aw + '.AbilityWar', """public class AbilityWar {
 public static AbilityWar getPlugin(){return new AbilityWar();}
 public AbilityWar getDescription(){return this;}
 public String getVersion(){return "26.0.2";}
}""")
    put(game + '.AbstractGame', """public abstract class AbstractGame {
 public class Participant {
  final int n;
  public Participant(int n){this.n=n;}
  public Participant getPlayer(){return this;}
  public String getName(){return "Player-"+n;}
  public void teleport(Location l){log("teleport "+n);}
 }
}""")
    put(game + '.manager.object.DefaultKitHandler', """public interface DefaultKitHandler {
 default void giveDefaultKit(Collection<? extends AbstractGame.Participant> participants){log("kit:"+participants.size());}
}""")
    put(game + '.event.GameCreditEvent', """public class GameCreditEvent {
 public final Game game;
 public GameCreditEvent(Game game){this.game=game;}
 public List<String> getCredits(){return Arrays.asList("Addon credit #1","Addon credit #2");}
}""")
    put(game + '.manager.AbilityList', """public class AbilityList {
 public static List<String> nameValues(){return Arrays.asList("A","B");}
 public static Collection<String> values(){return nameValues();}
}""")
    put(game + '.module.InfiniteDurability', 'public class InfiniteDurability {}')
    put(game + '.script.manager.ScriptManager', """public class ScriptManager {
 public static void runAll(Game game){requireCurrent(game);log("script");}
}""")
    put(aw + '.utils.base.Messager', """public class Messager {
 public static List<String> asList(String... strings){return new ArrayList<>(Arrays.asList(strings));}
}""")
    put(aw + '.utils.base.Seasons', 'public class Seasons {public static boolean isChristmas(){return read("christmas",32);} }')
    put(aw + '.utils.library.SoundLib', """public enum SoundLib {
 BLOCK_NOTE_BLOCK_HARP;
 public void broadcastSound(){log("sound "+this);}
}""")
    put('com.google.common.base.Strings', """public class Strings {
 public static String repeat(String src,int count){StringBuilder b=new StringBuilder();for(int n=0;n<count;n++)b.append(src);return b.toString();}
}""")
    put('org.bukkit.Location', 'public class Location {}')
    put('org.bukkit.World', 'public class World {public void setStorm(boolean on){log("storm "+on);}}')
    put('org.bukkit.Bukkit', """public class Bukkit {
 public static void broadcastMessage(String s){log("broadcast "+s);}
 public static Bukkit getPluginManager(){return new Bukkit();}
 public void callEvent(daybreak.abilitywar.game.event.GameCreditEvent e){requireCurrent(e.game);log("credit event");}
 public static List<World> getWorlds(){return Arrays.asList(new World(),new World());}
}""")
    put(game + '.Game', """public abstract class Game extends AbstractGame {
 public boolean stopped=false;
 public final List<Participant> players=new ArrayList<>();
 public int seconds=0;
 public Game abilitySelect=this;
 private int resume=0;
 public final boolean invincible=bit(128);
 public Game(){for(int n=0;n<playerCount;n++)players.add(new Participant(n));}
 public void checkWinner(){log("checkWinner");}
 public Collection<? extends Participant> getParticipants(){ log("getParticipants"); return players; }
 public void stop(){stopped=true;log("stop");}
 public void addModule(Object module){log("module:"+module.getClass().getSimpleName());}
 public boolean isRestricted(){return read("isRestricted",64);}
 public void setRestricted(boolean state){log("restrict "+state);}
 public Game getInvincibility(){return this;}
 public void start(boolean silent){log("invincibility "+silent);}
 protected void startGame(){log("startGame");}
 public void startAbilitySelect() throws javax.naming.OperationNotSupportedException {
   log("select");
   if(bit(256))throw new javax.naming.OperationNotSupportedException();
   resume=tick+8;
 }
 public boolean isStarted(){return resume!=0;}
 public boolean isEnded(){return tick>=resume;}
 protected abstract void progressGame(int seconds);
 protected abstract void run(int seconds);
}""")


def modes(directory, baseline_root):
    for prefix, root in [("Old", baseline_root), ("New", ROOT)]:
        run = method(source("Game.java", root), "run")
        for name in MODES:
            package = "mix" if name.startswith("Mix") else "standard"
            progress = method(source(f"list/{package}/{name}.java", root), "progressGame")
            write(directory, f"{PACKAGE}.modes.{prefix}{name}", f"""
import com.google.common.base.Strings;
import daybreak.abilitywar.AbilityWar;
import daybreak.abilitywar.config.Configuration.Settings;
import daybreak.abilitywar.config.Configuration;
import daybreak.abilitywar.game.StartSequence.Spawn;
import daybreak.abilitywar.game.event.GameCreditEvent;
import daybreak.abilitywar.game.manager.AbilityList;
import daybreak.abilitywar.game.manager.object.DefaultKitHandler;
import daybreak.abilitywar.game.module.InfiniteDurability;
import daybreak.abilitywar.game.script.manager.ScriptManager;
import daybreak.abilitywar.utils.base.Messager;
import daybreak.abilitywar.utils.base.Seasons;
import daybreak.abilitywar.utils.library.SoundLib;
import javax.naming.OperationNotSupportedException;
public class {prefix}{name} extends Game implements DefaultKitHandler {{
    {run}
    {progress}
}}
""")


def compare(directory):
    calls = "\n".join(f"compare(new Old{name}(), new New{name}());" for name in MODES)
    write(directory, PACKAGE + ".Harness", """
import daybreak.abilitywar.game.modes.*;
public class Harness {
    static Game current;
    static int flags, cases, observations;
    static List<String> trace;
    public static int playerCount, tick;
    public static void log(String s) { trace.add(tick + "@" + current.seconds + " " + s); }
    public static boolean bit(int flag) { return (flags & flag) != 0; }
    public static boolean read(String s, int flag) { log("setting " + s); return bit(flag); }
    public static void requireCurrent(Game o) {
        if (current != o) throw new AssertionError("mismatched game");
    }
    static List<String> run(Game g) {
        current = g;
        trace = new ArrayList<>();
        for (tick = 1; tick <= 25 && !g.stopped; tick++) g.run(tick);
        return trace;
    }
    static void compare(Game original, Game refactor) {
        List<String> before = run(original), after = run(refactor);
        if (!before.equals(after)) {
            int i = 0;
            while (i < before.size() && i < after.size() && before.get(i).equals(after.get(i))) i++;
            throw new AssertionError(refactor.getClass() + " flags=" + flags + " players=" + playerCount
                    + " difference at " + i + " old " + (before.size() > i ? before.get(i) : "empty")
                    + " new " + (after.size() > i ? after.get(i) : "empty"));
        }
        cases++;
        observations += before.size();
    }
    public static void main(String[] args) {
        for (flags = 0; flags < 512; flags++) {
            for (int n : new int[]{0, 1, 2, 5}) {
                playerCount = n;
                """ + calls + """
            }
        }
        System.out.println("PASS " + cases + " scenarios, " + observations + " trace entries identical.");
    }
}""")
    files = [str(p.relative_to(directory)) for p in directory.rglob("*.java")]
    subprocess.run(["javac", "-proc:none", "-encoding", "UTF-8", "-d", ".", *files,
                    str(ROOT / GAME / "StartSequence.java")], cwd=directory, check=True)
    subprocess.run(["java", "-cp", ".", PACKAGE + ".Harness"], cwd=directory, check=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--baseline-root", type=Path, help="local 26.0.2 source tree")
    args = parser.parse_args()
    with TemporaryDirectory() as folder:
        work = Path(folder)
        fixtures(work)
        modes(work, args.baseline_root)
        compare(work)
