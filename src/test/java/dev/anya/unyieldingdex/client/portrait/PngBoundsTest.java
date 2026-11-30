package dev.anya.unyieldingdex.client.portrait;

import java.io.IOException;
import java.nio.ByteBuffer;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class PngBoundsTest {
    private byte[] header(int width, int height) {
        byte[] bytes = new byte[33];
        byte[] signature = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
        System.arraycopy(signature, 0, bytes, 0, signature.length);
        ByteBuffer.wrap(bytes, 8, 4).putInt(13);
        bytes[12] = 'I'; bytes[13] = 'H'; bytes[14] = 'D'; bytes[15] = 'R';
        ByteBuffer.wrap(bytes, 16, 4).putInt(width);
        ByteBuffer.wrap(bytes, 20, 4).putInt(height);
        return bytes;
    }

    @Test void acceptsBoundedImageBeforeNativeDecode() throws IOException {
        assertEquals(new PngBounds.Size(96, 96), PngBounds.inspect(header(96, 96), 96, 96L * 96));
    }

    @Test void preventsOversizedAndOverflowingAllocations() {
        assertThrows(IOException.class, () -> PngBounds.inspect(header(Integer.MAX_VALUE, 5), 2048, 4_194_304));
        assertThrows(IOException.class, () -> PngBounds.inspect(header(2048, 2048), 2048, 1_048_576));
        assertThrows(IOException.class, () -> PngBounds.inspect(header(-1, 96), 2048, 4_194_304));
        assertThrows(IOException.class, () -> PngBounds.inspect(header(0, 96), 2048, 4_194_304));
    }

    @Test void rejectsTruncatedOrIncorrectHeader() {
        assertThrows(IOException.class, () -> PngBounds.inspect(new byte[8], 96, 9216));
        byte[] bad = header(96, 96); bad[12] = 'X';
        assertThrows(IOException.class, () -> PngBounds.inspect(bad, 96, 9216));
    }
}
