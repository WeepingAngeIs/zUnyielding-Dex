package dev.anya.unyieldingdex.client.portrait;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.Arrays;

/** Check dimensions before a native decoder allocates pixel storage. */
final class PngBounds {
    private static final byte[] SIGNATURE = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    record Size(int width, int height) { }
    static Size inspect(byte[] bytes, int maximumDimension, long maximumPixels) throws IOException {
        if (bytes.length < 33 || !Arrays.equals(SIGNATURE, Arrays.copyOf(bytes, 8))
                || ByteBuffer.wrap(bytes, 8, 4).getInt() != 13
                || bytes[12] != 'I' || bytes[13] != 'H' || bytes[14] != 'D' || bytes[15] != 'R') {
            throw new IOException("Invalid PNG header");
        }
        int width = ByteBuffer.wrap(bytes, 16, 4).getInt();
        int height = ByteBuffer.wrap(bytes, 20, 4).getInt();
        if (width <= 0 || height <= 0 || width > maximumDimension || height > maximumDimension
                || (long) width * height > maximumPixels) throw new IOException("PNG dimensions exceed bounds");
        return new Size(width, height);
    }
}
