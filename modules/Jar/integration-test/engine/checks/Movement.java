package fixture.checks;

import daybreak.abilitywar.game.AbstractGame;
import daybreak.abilitywar.game.AbstractGame.CustomEntity;
import daybreak.abilitywar.game.event.customentity.CustomEntitySetLocationEvent;
import org.bukkit.Bukkit;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.event.EventPriority;
import org.bukkit.event.HandlerList;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;
import org.bukkit.util.Vector;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Consumer;

import static fixture.checks.Checks.require;

final class Movement {
    private static class Projectile extends CustomEntity {
        int removed;
        Projectile(AbstractGame game, World world, double x, double z) { game.super(world, x, 64, z); }
        @Override protected void onRemove() { removed++; }
    }

    private static final class Offset extends Projectile {
        int reads;
        Offset(AbstractGame game, World world) { super(game, world, 0, 0); }
        @Override public Location getLocation() { reads++; return super.getLocation().add(0.25, 1, 0); }
    }

    private static final class Target extends Location {
        int copies;
        Target(World world) { super(world, -16.75, 64, -0.5); }
        @Override public Location clone() { copies++; return super.clone(); }
    }

    private static void listen(Plugin plugin, Listener key, EventPriority priority,
                               Consumer<CustomEntitySetLocationEvent> handler) {
        Bukkit.getPluginManager().registerEvent(CustomEntitySetLocationEvent.class, key, priority,
                (listener, event) -> handler.accept((CustomEntitySetLocationEvent) event), plugin);
    }

    static void verify(AbstractGame game, World world, Plugin plugin) {
        HandlerList handlers = CustomEntitySetLocationEvent.getHandlerList();
        require(handlers.getRegisteredListeners().length == 0, "unexpected movement listener");
        Chunk zero = world.getChunkAt(0, 0), negative = world.getChunkAt(-1, 0);
        Chunk collision = world.getChunkAt(1, -31);
        // Legacy chunk coordinates use a cast before the shift. The bucket also ignores the world.
        Projectile plain = new Projectile(game, world, -0.75, -0.125);
        Projectile other = new Projectile(game, world, 16.25, -496.5);
        List<CustomEntity> snapshot = game.getCustomEntities(zero);
        require(snapshot.size() == 2 && snapshot.contains(other) && snapshot.contains(plain), "hash collision");
        require(snapshot.equals(game.getCustomEntities(collision)), "collision order");
        if (Bukkit.getWorlds().size() > 1) {
            Chunk remote = Bukkit.getWorlds().get(1).getChunkAt(0, 0);
            require(snapshot.equals(game.getCustomEntities(remote)), "cross-world bucket");
        }
        other.remove();
        plain.setLocation(new Location(world, -16.75, 65, 0.125));
        require(snapshot.size() == 2 && other.removed == 1 && game.getCustomEntities(zero).isEmpty()
                && game.getCustomEntities(negative).contains(plain), "snapshot and negative movement");
        Target target = new Target(world);
        plain.setLocation(target);
        require(target.copies == 1, "overridden target clone");
        Offset offset = new Offset(game, world);
        offset.setLocation(new Location(world, -16.5, 66, 0));
        require(offset.reads == 1 && offset.getBoundingBox().getCenter().equals(new Vector(-16.25, 67, 0))
                && offset.reads == 2, "overridden location without listeners");

        List<String> calls = new ArrayList<>();
        Listener first = new Listener() {}, removed = new Listener() {}, added = new Listener() {};
        Location next = new Location(world, 1, 70, 1, 60, 30);
        try {
            listen(plugin, first, EventPriority.LOW, event -> {
                require(event.getCustomEntity() == plain && event.getFrom().equals(new Location(world, -16.75, 64, -0.5))
                        && event.getTo() != next && event.getTo().equals(next), "movement snapshots");
                require(plain.x() == 1 && plain.y() == 70 && plain.z() == 1
                        && game.getCustomEntities(zero).contains(plain)
                        && !game.getCustomEntities(negative).contains(plain), "bucket update before dispatch");
                event.getTo().setX(100);
                handlers.unregister(first);
                handlers.unregister(removed);
                listen(plugin, added, EventPriority.NORMAL, later -> {
                    require(later.getCustomEntity() == offset && later.getFrom().getX() == -16.25
                            && later.getTo().equals(next) && game.getCustomEntities(zero).contains(offset),
                            "overridden location during dispatch");
                    calls.add("added");
                });
                calls.add("first");
            });
            listen(plugin, removed, EventPriority.HIGH, event -> calls.add("removed"));
            plain.setLocation(next);
            require(plain.x() == 1 && next.getX() == 1, "event target aliases caller");
            offset.setLocation(next);
            require(offset.reads == 3, "overridden location count");
        } finally {
            handlers.unregister(first);
            handlers.unregister(removed);
            handlers.unregister(added);
        }
        plain.setLocation(new Location(world, 32, 66, 1));
        plain.setX(-0.75);
        plain.setZ(-0.25);
        require(game.getCustomEntities(zero).contains(plain), "axis setters");
        plain.remove();
        offset.remove();
        require(!plain.isValid() && game.getCustomEntities(zero).isEmpty(), "entity removal");
        Bukkit.getLogger().info("ENGINE TRACE movement " + calls);
        require(calls.equals(Arrays.asList("first", "removed", "added")), "listener changes during dispatch");
    }
}
