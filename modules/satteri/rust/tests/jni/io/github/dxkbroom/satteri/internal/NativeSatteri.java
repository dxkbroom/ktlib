package io.github.dxkbroom.satteri.internal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class NativeSatteri {
    public static native byte[] arenaOp(int op, int handle, byte[] input);

    static int handle(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    static int parse(String markdown) {
        byte[] input = markdown.getBytes(StandardCharsets.UTF_8);
        byte[] payload = new byte[input.length + 1];
        payload[0] = 1;
        System.arraycopy(input, 0, payload, 1, input.length);
        return handle(arenaOp(1, 0, payload));
    }

    public static void main(String[] args) {
        System.loadLibrary("ktlib_satteri");
        int mdast = parse("Héllo 🌱");
        int hast = 0;
        try {
            hast = handle(arenaOp(6, mdast, new byte[0]));
            String html = new String(arenaOp(7, hast, new byte[0]), StandardCharsets.UTF_8);
            if (!html.contains("Héllo 🌱")) throw new AssertionError(html);
        } finally {
            if (hast != 0) arenaOp(2, hast, new byte[0]);
            arenaOp(2, mdast, new byte[0]);
        }
        try {
            arenaOp(8, mdast, new byte[0]);
            throw new AssertionError("expected released handle failure");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("Unknown arena handle")) throw expected;
        }
        try {
            arenaOp(1, 0, new byte[]{1, (byte) 0xff});
            throw new AssertionError("expected invalid UTF-8 failure");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("Invalid Markdown UTF-8")) throw expected;
        }
        System.out.println("JNI: byte-array Unicode transport and native errors translated to Java exceptions");
    }
}
