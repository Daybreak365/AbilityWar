package daybreak.abilitywar.fx;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;

import static daybreak.abilitywar.fx.RingFrame.SEGMENTS;

/** Immutable camera-relative submission. No world, player or packet-buffer access while drawing. */
record RingMesh(RingFrame frame, float x, double cameraY, float z, float opacity,
                float phase, int detail) implements SubmitNodeCollector.CustomGeometryRenderer {
    private static final boolean EXTRA_DETAIL = Boolean.getBoolean("abilitywar.highDetail");
    private static final float[] X = new float[SEGMENTS + 1], Z = new float[SEGMENTS + 1];
    static {
        for (int i = 0; i <= SEGMENTS; i++) {
            double angle = (i + 1) * (2 * Math.PI / SEGMENTS);
            X[i] = (float) Math.cos(angle);
            Z[i] = (float) Math.sin(angle);
        }
    }

    @Override public void render(PoseStack.Pose pose, VertexConsumer vertices) {
        int radius = frame.radius;
        for (int i = 0; i < SEGMENTS; i++) {
            if (detail == 0 && i % 5 != 0) continue;
            // Do not draw sloping ribbons through blocks, cliffs or the air between two surfaces.
            if (frame.height(i) != frame.height(i + 1)) continue;
            // The maximum error of the two-step chord at radius 10 is under 0.02 blocks.
            final int start = i;
            if (!EXTRA_DETAIL && detail != 0 && i + 2 <= SEGMENTS && i % 2 == 0 && frame.height(i) == frame.height(i + 2)) i++;
            float y = (float) (frame.height(i) + 0.1 - cameraY);
            float distance = Math.abs(i % 25 - phase);
            float pulse = Math.max(0, 1f - Math.min(distance, 25f - distance) * 0.19f);
            float width = detail == 2 ? 0.046f + 0.039f * pulse : 0.05f;
            int core = tint(198 + 56 * pulse);
            quad(pose, vertices, start, i + 1, y, radius - width, radius + width, core, core);
            if (detail == 2) {
                // A translucent inner falloff, four travelling crests and short radial ticks.
                if (EXTRA_DETAIL) quad(pose, vertices, i, i + 1, y, radius - width - 0.18f - pulse * 0.14f, radius - width,
                        frame.color, tint(70 + pulse * 77));
                // The ground strip alone is subpixel at shallow camera angles.
                float crest = 0.23f + 0.22f * pulse;
                int rim = tint(174 + pulse * 75);
                vertices.addVertex(pose, x + radius * X[start], y, z + radius * Z[start]).setColor(rim);
                vertices.addVertex(pose, x + radius * X[i + 1], y, z + radius * Z[i + 1]).setColor(rim);
                vertices.addVertex(pose, x + radius * X[i + 1], y + crest, z + radius * Z[i + 1]).setColor(frame.color);
                vertices.addVertex(pose, x + radius * X[start], y + crest, z + radius * Z[start]).setColor(frame.color);
                final int mark = i % 5 == 4 ? i : start;
                if (mark % 5 == 4) {
                    float cx = x + radius * X[mark], cz = z + radius * Z[mark];
                    float size = (mark % 25 == 24 ? 0.17f : 0.095f) + 0.06f * pulse;
                    float cy = y + 0.28f + 0.13f * pulse;
                    int facet = tint(248);
                    vertices.addVertex(pose, cx, cy + 1.55f * size, cz).setColor(facet);
                    vertices.addVertex(pose, cx + size * Z[mark], cy, cz - size * X[mark]).setColor(facet);
                    vertices.addVertex(pose, cx, cy - 1.55f * size, cz).setColor(tint(139));
                    vertices.addVertex(pose, cx - size * Z[mark], cy, cz + size * X[mark]).setColor(facet);
                    if (EXTRA_DETAIL) quad(pose, vertices, i, i + 1, y, radius + 0.15f, radius + (i % 25 == 24 ? 0.27f : 0.205f),
                            tint(202), tint(82));
                }
            }
        }
    }

    private int tint(float alpha) {
        return ((int) (alpha * opacity) << 24) | frame.color;
    }

    private void quad(PoseStack.Pose pose, VertexConsumer output, int i, int end, float y,
                      float inner, float outer, int innerColor, int outerColor) {
        output.addVertex(pose, x + inner * X[i], y, z + inner * Z[i]).setColor(innerColor);
        output.addVertex(pose, x + inner * X[end], y, z + inner * Z[end]).setColor(innerColor);
        output.addVertex(pose, x + outer * X[end], y, z + outer * Z[end]).setColor(outerColor);
        output.addVertex(pose, x + outer * X[i], y, z + outer * Z[i]).setColor(outerColor);
    }
}
