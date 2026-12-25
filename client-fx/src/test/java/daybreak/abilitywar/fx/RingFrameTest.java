package daybreak.abilitywar.fx;

import com.mojang.blaze3d.vertex.VertexConsumer;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;

import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class RingFrameTest {
    private static void require(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static RingFrame decode(byte[] bytes) {
        ByteBuf in = Unpooled.wrappedBuffer(bytes);
        try {
            RingFrame result = RingFrame.CODEC.decode(in);
            require(!in.isReadable());
            return result;
        } finally {
            in.release();
        }
    }

    private static byte[] sample(int radius, boolean steps) {
        ByteBuf data = Unpooled.buffer(222);
        try {
            data.writeDouble(-3.25).writeDouble(5999.125).writeByte(radius).writeMedium(0xfeb896);
            for (int i = 0; i <= 100; i++) data.writeShort(steps ? i - 64 : 64);
            byte[] bytes = new byte[222];
            data.readBytes(bytes);
            return bytes;
        } finally {
            data.release();
        }
    }

    private static int countVertices(RingFrame frame, int detail) {
        int[] counts = new int[2];
        VertexConsumer vertices = (VertexConsumer) Proxy.newProxyInstance(VertexConsumer.class.getClassLoader(),
            new Class<?>[] { VertexConsumer.class }, (proxy, method, args) -> {
                if (method.getName().equals("addVertex")) {
                    counts[0]++;
                    for (int i = 1; i <= 3; i++) require(Float.isFinite((float) args[i]));
                } else if (method.getName().equals("setColor")) {
                    counts[1]++;
                    require(((int) args[0] & 0xffffff) == frame.color);
                } else throw new AssertionError(method);
                return proxy;
            });
        new RingMesh(frame, 0, 65, 0, 1, 7, detail).render(null, vertices);
        require(counts[0] == counts[1] && counts[0] % 4 == 0);
        return counts[0];
    }

    public static void main(String[] args) throws Exception {
        byte[] server = sample(10, true);
        if (args.length > 0) require(Arrays.equals(server, Files.readAllBytes(Path.of(args[0]))));
        RingFrame frame = decode(server);
        require(frame.radius == 10 && frame.x == -3.25 && frame.z == 5999.125 && frame.color == 0xfeb896);
        for (int i = 0; i <= 100; i++) require(frame.height(i) == i - 64);
        ByteBuf out = Unpooled.buffer(222);
        try {
            RingFrame.CODEC.encode(out, frame);
            for (byte b : server) require(out.readByte() == b);
            require(!out.isReadable());
        } finally {
            out.release();
        }
        for (int i = 0; i < 222; i++) require(decode(Arrays.copyOf(server, i)) == RingFrame.INVALID);
        require(decode(Arrays.copyOf(server, 223)) == RingFrame.INVALID);
        require(decode(sample(9, false)) == RingFrame.INVALID);
        Arrays.fill(server, 0, 8, (byte) -1);
        require(decode(server) == RingFrame.INVALID);
        RingFrame flat = decode(sample(7, false));
        boolean high = Boolean.getBoolean("abilitywar.highDetail");
        require(countVertices(flat, 2) == (high ? 1360 : 480));
        require(countVertices(flat, 1) == (high ? 400 : 200));
        require(countVertices(flat, 0) == 80);
        System.out.println("Ring frame codec and mesh checks passed");
    }
}
