package daybreak.abilitywar.fx;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.FabricRenderState;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.world.phys.Vec3;

/** Client-only. The server still controls the ability, its range and all game decisions. */
public final class AbilityWarFx implements ClientModInitializer {
    private static final RenderStateDataKey<RingMesh> SHOW_TIME = RenderStateDataKey.create();
    private static final RenderStateDataKey<RingMesh> SHOWMANSHIP = RenderStateDataKey.create();

    private record Latest(RingFrame frame, ClientLevel level, long received) {}
    private Latest showTime, showmanship;

    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("abilitywar.disableRingFx")) return;
        PayloadTypeRegistry.clientboundPlay().register(RingFrame.TYPE, RingFrame.CODEC);
        ClientPlayNetworking.registerGlobalReceiver(RingFrame.TYPE, (frame, context) -> {
            ClientLevel level = context.client().level;
            if (frame == RingFrame.INVALID || level == null) return;
            Latest next = new Latest(frame, level, System.nanoTime());
            if (frame.radius == 7) showTime = next;
            else showmanship = next;
        });
        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) -> showTime = showmanship = null);
        LevelExtractionEvents.END_EXTRACTION.register(context -> {
            if (showTime == null && showmanship == null) return;
            long now = System.nanoTime();
            showTime = extract(context, SHOW_TIME, showTime, now);
            showmanship = extract(context, SHOWMANSHIP, showmanship, now);
        });
        LevelRenderEvents.COLLECT_SUBMITS.register(context -> {
            submit(context, SHOW_TIME);
            submit(context, SHOWMANSHIP);
        });
    }

    private static Latest extract(LevelExtractionContext context, RenderStateDataKey<RingMesh> key, Latest latest, long now) {
        if (latest == null || latest.level != context.level()) return null;
        float ageMs = (now - latest.received) / 1_000_000f;
        if (ageMs >= 250) return null;
        Vec3 eye = context.camera().position();
        RingFrame frame = latest.frame;
        double dx = frame.x - eye.x, dz = frame.z - eye.z;
        if (dx * dx + dz * dz > 42 * 42) return latest;
        int detail = switch (Minecraft.getInstance().options.particles().get()) {
            case ALL -> 2;
            case DECREASED -> 1;
            case MINIMAL -> 0;
        };
        float opacity = Math.min(1, (250 - ageMs) / 150);
        float phase = (context.levelState().gameTime % 50 + context.levelState().worldPartialTicks) * 0.5f;
        ((FabricRenderState) context.levelState()).setData(key,
                new RingMesh(frame, (float) dx, eye.y, (float) dz, opacity, phase, detail));
        return latest;
    }

    private static void submit(LevelRenderContext context, RenderStateDataKey<RingMesh> key) {
        RingMesh mesh = ((FabricRenderState) context.levelState()).getData(key);
        if (mesh != null) context.submitNodeCollector().submitCustomGeometry(
                context.poseStack(), RenderTypes.debugQuads(), mesh);
    }
}
