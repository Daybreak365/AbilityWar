package daybreak.abilitywar.utils.base.math;

import daybreak.abilitywar.utils.base.minecraft.boundary.CenteredBoundingBox;
import org.bukkit.Chunk;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.entity.Entity;
import org.bukkit.entity.EntityType;
import org.bukkit.entity.LivingEntity;
import org.junit.Test;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

public class LocationUtilTest {

    @Test
    public void locationCollectionPreservesNegativeChunkBoundsAndEntityOrder() {
        WorldFixture fixture = new WorldFixture();
        Entity first = fixture.entity(Entity.class, -17, 64, -1);
        Entity second = fixture.entity(Entity.class, -16, 64, 0);
        Entity third = fixture.entity(Entity.class, 1, 64, 16);
        fixture.entities.put("-2,-1", new Entity[] {first});
        fixture.entities.put("-1,0", new Entity[] {second, first});
        fixture.entities.put("0,1", new Entity[] {third});

        Entity[] result = LocationUtil.collectEntities(new Location(fixture.world, -0.25, 64, 15.75), 16);

        assertArrayEquals(new Entity[] {first, second, first, third}, result);
        assertEquals(Arrays.asList("-2,-1", "-2,0", "-2,1", "-1,-1", "-1,0", "-1,1", "0,-1", "0,0", "0,1"), fixture.requests);
    }

    @Test
    public void chunkCollectionPreservesExplicitBoundsAndEmptyChunks() {
        WorldFixture fixture = new WorldFixture();
        Entity first = fixture.entity(Entity.class, -1, 64, 0);
        Entity second = fixture.entity(Entity.class, 16, 64, 16);
        fixture.entities.put("-1,0", new Entity[] {first});
        fixture.entities.put("1,1", new Entity[] {second});

        Entity[] result = LocationUtil.collectEntities(fixture.chunk(9, 9), -1, 0, 1, 1);

        assertArrayEquals(new Entity[] {first, second}, result);
        assertEquals(Arrays.asList("-1,0", "-1,1", "0,0", "0,1", "1,0", "1,1"), fixture.requests);
        assertArrayEquals(new Entity[0], LocationUtil.collectEntities(fixture.chunk(9, 9), 1, 0, 0, 1));
        assertEquals(6, fixture.requests.size());
    }

    @Test
    public void nearbyCollectionKeepsCylinderHeightTypeAndPredicateOrder() {
        WorldFixture fixture = new WorldFixture();
        LivingEntity negativeEdge = fixture.entity(LivingEntity.class, -3, 62, 0);
        LivingEntity positiveEdge = fixture.entity(LivingEntity.class, 3, 66, 0);
        LivingEntity diagonal = fixture.entity(LivingEntity.class, 3, 64, 3);
        LivingEntity tooHigh = fixture.entity(LivingEntity.class, 0, 66.1, 0);
        LivingEntity rejected = fixture.entity(LivingEntity.class, 0, 64, 0);
        Entity otherType = fixture.entity(Entity.class, 0, 64, 0);
        fixture.entities.put("-1,0", new Entity[] {negativeEdge});
        fixture.entities.put("0,0", new Entity[] {otherType, positiveEdge, diagonal, tooHigh, rejected});
        List<LivingEntity> checked = new ArrayList<>();

        List<LivingEntity> result = LocationUtil.getNearbyEntities(LivingEntity.class,
                new Location(fixture.world, 0, 64, 0), 3, 2, entity -> {
                    checked.add(entity);
                    return entity != rejected;
                });

        assertEquals(Arrays.asList(negativeEdge, positiveEdge), result);
        assertEquals(Arrays.asList(negativeEdge, positiveEdge, rejected), checked);
        assertEquals(Arrays.asList("-1,-1", "-1,0", "0,-1", "0,0"), fixture.requests);
    }

    @Test
    public void terrainPreservesRingAndSphereOrderWithFractionalAndNegativeCenters() {
        Terrain terrain = new Terrain();
        for (double x : new double[] {-16.5, -0.25, 0, 0.5, 15.75}) {
            Location center = new Location(terrain.world, x, 64.25, 4.5);
            for (boolean hollow : new boolean[] {false, true}) {
                for (boolean air : new boolean[] {false, true}) {
                    for (int radius : new int[] {0, 1, 3}) {
                        assertEquals(expected(center, radius, hollow, air, false), positions(
                                LocationUtil.getBlocks2D(center, radius, hollow, false, air)));
                        assertEquals(expected(center, radius, hollow, air, true), positions(
                                LocationUtil.getBlocks3D(center, radius, hollow, air)));
                    }
                }
            }
        }
    }

    @Test
    public void aLoadedYetiFieldFetchesOnlySelectedColumns() {
        Terrain terrain = new Terrain();
        Location center = new Location(terrain.world, 0.5, 64, 0.5);
        int selected = 0;
        for (int radius = 1; radius <= 15; radius++) {
            selected += LocationUtil.getBlocks2D(center, radius, true, false, true).size();
        }
        assertEquals(716, selected);
        assertEquals(selected, terrain.blockReads);
    }

    @Test
    public void firstTouchOfUnloadedChunksIsPreservedEvenOutsideTheShape() {
        for (boolean sphere : new boolean[] {false, true}) {
            Terrain terrain = new Terrain();
            terrain.cold = true;
            Location center = new Location(terrain.world, 0.5, 64, 0.5);
            if (sphere) LocationUtil.getBlocks3D(center, 3, true, false);
            else LocationUtil.getBlocks2D(center, 3, true, false, false);
            assertEquals(Arrays.asList("-3,-3", "-3,0", "0,-3", "0,0"), terrain.firstTouches);
        }
    }

    private static List<Location> expected(Location center, int r, boolean hollow, boolean air, boolean sphere) {
        List<Location> expected = new ArrayList<>();
        final int height = sphere ? r : 0;
        for (int x = center.getBlockX() - r; x <= center.getBlockX() + r; x++) {
            for (int y = center.getBlockY() - height; y <= center.getBlockY() + height; y++) {
                for (int z = center.getBlockZ() - r; z <= center.getBlockZ() + r; z++) {
                    Location block = new Location(center.getWorld(), x, y, z);
                    double d = sphere ? center.distanceSquared(block) :
                            LocationUtil.distanceSquared2D(center.getX(), center.getZ(), x, z);
                    if (d <= r * r && !(hollow && d < (r - 1) * (r - 1)) && (air || !empty(x, y, z))) {
                        expected.add(block);
                    }
                }
            }
        }
        return expected;
    }

    private static List<Location> positions(List<Block> blocks) {
        List<Location> result = new ArrayList<>();
        for (Block block : blocks) result.add(block.getLocation());
        return result;
    }

    private static boolean empty(int x, int y, int z) {
        return ((x ^ y ^ z) & 1) != 0;
    }

    private static final class Terrain {
        private boolean cold;
        private int blockReads;
        private final List<String> firstTouches = new ArrayList<>();
        private final Set<String> loaded = new HashSet<>();
        private final World world = proxy(World.class, (world, method, args) -> {
            switch (method.getName()) {
                case "isChunkLoaded": return !cold || loaded.contains(args[0] + "," + args[1]);
                case "getBlockAt":
                    int x = (Integer) args[0], y = (Integer) args[1], z = (Integer) args[2];
                    blockReads++;
                    if (loaded.add((x >> 4) + "," + (z >> 4))) firstTouches.add(x + "," + z);
                    return proxy(Block.class, (block, query, parameters) -> {
                        switch (query.getName()) {
                            case "getLocation": return new Location((World) world, x, y, z);
                            case "isEmpty": return empty(x, y, z);
                            default: throw new AssertionError(query);
                        }
                    });
                default: throw new AssertionError(method);
            }
        });
    }

    @Test
    public void singleChunkCollisionReusesCornerWithoutChangingFilterOrderOrDuplicateHits() {
        WorldFixture fixture = new WorldFixture();
        Entity first = fixture.entity(Entity.class, 0, 64, 0);
        Entity second = fixture.entity(Entity.class, 0, 64, 0);
        fixture.entities.put("0,0", new Entity[] {first, second, first});
        List<Entity> checked = new ArrayList<>();
        // The pre-existing cast before the chunk shift truncates -0.75 towards zero.
        CenteredBoundingBox box = CenteredBoundingBox.of(new Location(fixture.world, 0, 64, 0),
                -0.75, -0.75, -0.75, 0.75, 0.75, 0.75);
        List<Entity> hits = LocationUtil.getConflictingEntities(Entity.class, fixture.world, box, entity -> {
            checked.add(entity);
            return entity == first;
        });
        assertEquals(Arrays.asList(first, second, first), checked);
        assertEquals(Arrays.asList(first, first), hits);
        assertEquals(Arrays.asList("0,0"), fixture.requests);
    }

    @Test
    public void crossingAChunkBoundaryPreservesCornerLoadsAndReadsLaterChunksAfterCallbacks() {
        WorldFixture fixture = new WorldFixture();
        Entity first = fixture.entity(Entity.class, 15.75, 64, 1);
        Entity second = fixture.entity(Entity.class, 16, 64, 1);
        fixture.entities.put("0,0", new Entity[] {first});
        CenteredBoundingBox box = CenteredBoundingBox.of(new Location(fixture.world, 16, 64, 1),
                -0.75, -0.75, -0.75, 0.75, 0.75, 0.75);
        List<Entity> hits = LocationUtil.getConflictingEntities(Entity.class, fixture.world, box, entity -> {
            fixture.entities.put("1,0", new Entity[] {second});
            return true;
        });
        assertEquals(Arrays.asList(first, second), hits);
        assertEquals(Arrays.asList("0,0", "1,0", "0,0", "1,0"), fixture.requests);
    }

    private static final class WorldFixture {
        private final Map<String, Entity[]> entities = new HashMap<>();
        private final List<String> requests = new ArrayList<>();
        private final World world = proxy(World.class, (proxy, method, args) -> {
            if (method.getName().equals("getChunkAt") && args.length == 2) {
                int x = (Integer) args[0], z = (Integer) args[1];
                requests.add(x + "," + z);
                return chunk(x, z);
            }
            throw new AssertionError("Unexpected World method: " + method);
        });

        private Chunk chunk(int x, int z) {
            return proxy(Chunk.class, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getWorld": return world;
                    case "getX": return x;
                    case "getZ": return z;
                    case "getEntities": return entities.getOrDefault(x + "," + z, new Entity[0]);
                    default: throw new AssertionError("Unexpected Chunk method: " + method);
                }
            });
        }

        private <T extends Entity> T entity(Class<T> type, double x, double y, double z) {
            return proxy(type, (proxy, method, args) -> {
                switch (method.getName()) {
                    case "getType": return EntityType.PLAYER;
                    case "getLocation": return new Location(world, x, y, z);
                    case "getWorld": return world;
                    default: throw new AssertionError("Unexpected Entity method: " + method);
                }
            });
        }
    }

    private static <T> T proxy(Class<T> type, InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) {
                switch (method.getName()) {
                    case "equals": return proxy == args[0];
                    case "hashCode": return System.identityHashCode(proxy);
                    case "toString": return type.getSimpleName() + "@" + Integer.toHexString(System.identityHashCode(proxy));
                    default: throw new AssertionError(method);
                }
            }
            return handler.invoke(proxy, method, args);
        }));
    }
}
