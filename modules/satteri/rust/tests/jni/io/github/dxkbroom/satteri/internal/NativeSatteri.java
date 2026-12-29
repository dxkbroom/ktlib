package io.github.dxkbroom.satteri.internal;

public final class NativeSatteri {
    public static native String parse(String source, boolean gfm);

    public static void main(String[] args) {
        System.loadLibrary("ktlib_satteri");
        String mdast = parse("# Héllo 🌱\n\nNUL:\u0000\n\n- [x] Done\n", true);
        if (!mdast.contains("Héllo 🌱") || !mdast.contains("NUL:�") || !mdast.contains("\"checked\":true")) {
            throw new AssertionError(mdast);
        }
        try {
            parse("a".repeat(1024 * 1024 + 1), false);
            throw new AssertionError("expected input limit");
        } catch (IllegalArgumentException expected) {
            if (!expected.getMessage().contains("1 MiB")) throw expected;
        }
        System.out.println("JNI: supplementary chars, NUL normalization, GFM and Java exception passed");
    }
}
