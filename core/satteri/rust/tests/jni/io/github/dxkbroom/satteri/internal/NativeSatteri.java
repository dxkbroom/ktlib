package io.github.dxkbroom.satteri.internal;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

public final class NativeSatteri {
    public static native byte[] parse(byte[] input, int flags);
    public static native byte[] close(int handle);
    public static native byte[] convert(int handle, byte[] options);
    public static native byte[] render(int handle);
    public static native byte[] materialize(int handle);
    public static native byte[] relation(int handle, byte[] input);
    public static native byte[] textContent(int handle, byte[] input);
    public static native byte[] frontmatter(int handle);
    public static native byte[] parseRender(byte[] input, int flags, byte[] options);

    static int handle(byte[] bytes) {
        return ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).getInt();
    }

    static int parse(String markdown) {
        return handle(parse(markdown.getBytes(StandardCharsets.UTF_8), 0));
    }

    public static void main(String[] args) {
        System.loadLibrary("ktlib_satteri");
        int mdast = parse("Héllo 🌱");
        int hast = 0;
        try {
            byte[] root = relation(mdast, new byte[4]);
            if (root.length != 9) throw new AssertionError("relation length");
            for (byte value : root) if (value != (byte) 0xff) throw new AssertionError("root sentinel");
            byte[] input = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putInt(0).putInt(3).array();
            if (!new String(textContent(mdast, input), StandardCharsets.UTF_8).equals("Héllo 🌱"))
                throw new AssertionError("textContent Unicode");
            if (!java.util.Arrays.equals(frontmatter(mdast), new byte[5])) throw new AssertionError("absent metadata");
            hast = handle(convert(mdast, new byte[0]));
            String html = new String(render(hast), StandardCharsets.UTF_8);
            if (!html.contains("Héllo 🌱")) throw new AssertionError(html);
        } finally {
            if (hast != 0) close(hast);
            close(mdast);
        }
        try {
            materialize(mdast);
            throw new AssertionError("expected released handle failure");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("Unknown arena handle")) throw expected;
        }
        try {
            parse(new byte[]{(byte) 0xff}, 0);
            throw new AssertionError("expected invalid UTF-8 failure");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("Invalid Markdown UTF-8")) throw expected;
        }
        byte[] fused = parseRender("Héllo 🌱".getBytes(StandardCharsets.UTF_8), Integer.MIN_VALUE, new byte[0]);
        if (!new String(fused, StandardCharsets.UTF_8).contains("Héllo 🌱")) throw new AssertionError("fused transport");
        int metadataHandle = handle(parse("---\ntitle: Héllo 🌱\n---\n".getBytes(StandardCharsets.UTF_8), 1 << 7));
        try {
            byte[] metadata = frontmatter(metadataHandle);
            ByteBuffer view = ByteBuffer.wrap(metadata).order(ByteOrder.LITTLE_ENDIAN);
            if (view.get() != 1 || view.getInt() != metadata.length - 5
                || !new String(metadata, 5, metadata.length - 5, StandardCharsets.UTF_8).equals("title: Héllo 🌱"))
                throw new AssertionError("frontmatter framing");
        } finally {
            close(metadataHandle);
        }
        System.out.println("JNI: named relation/text/frontmatter Unicode transport and native errors translated to Java exceptions");
    }
}
