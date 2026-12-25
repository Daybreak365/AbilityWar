package daybreak.abilitywar.fx;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/** One complete frame, no deltas or references to earlier packets. */
final class RingFrame implements CustomPacketPayload {
    static final Type<RingFrame> TYPE = new Type<>(Identifier.fromNamespaceAndPath("abilitywar", "ring_v1"));
    static final StreamCodec<ByteBuf, RingFrame> CODEC = StreamCodec.ofMember(RingFrame::write, RingFrame::read);
    static final int SEGMENTS = 100;
    private static final int BYTES = 20 + 2 * (SEGMENTS + 1);
    static final RingFrame INVALID = new RingFrame(0, 0, 0, 0, null);

    final double x, z;
    final int radius, color;
    private final short[] heights;

    private RingFrame(double x, double z, int radius, int color, short[] heights) {
        this.x = x;
        this.z = z;
        this.radius = radius;
        this.color = color;
        this.heights = heights;
    }

    private static RingFrame read(ByteBuf in) {
        if (in.readableBytes() != BYTES) {
            in.skipBytes(in.readableBytes());
            return INVALID;
        }
        double x = in.readDouble(), z = in.readDouble();
        int radius = in.readUnsignedByte(), color = in.readUnsignedMedium();
        if (!(Math.abs(x) <= 30000000 && Math.abs(z) <= 30000000) || (radius != 7 && radius != 10)) {
            in.skipBytes(in.readableBytes());
            return INVALID;
        }
        short[] heights = new short[SEGMENTS + 1];
        for (int i = 0; i <= SEGMENTS; i++) heights[i] = in.readShort();
        return new RingFrame(x, z, radius, color, heights);
    }

    private void write(ByteBuf out) {
        if (this == INVALID) throw new IllegalStateException("Invalid frame");
        out.writeDouble(x).writeDouble(z).writeByte(radius).writeMedium(color);
        for (short height : heights) out.writeShort(height);
    }

    int height(int index) { return heights[index]; }

    @Override public Type<RingFrame> type() { return TYPE; }
}
