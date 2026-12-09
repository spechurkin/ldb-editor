package io.github.spechurkin.ldbeditor.core;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class BinaryCodecTest {

    @Test
    void detectsPrintableUtf8AndRejectsBinaryAndNul() {
        byte[] russian = "Привет, мир!\nСтрока 2\tOK".getBytes(StandardCharsets.UTF_8);
        assertTrue(BinaryCodec.isLikelyUtf8Text(russian));
        assertEquals("Привет, мир!\nСтрока 2\tOK", BinaryCodec.tryDecodePrintableUtf8(russian).orElseThrow());

        assertTrue(BinaryCodec.isLikelyUtf8Text(new byte[0]));
        assertEquals("", BinaryCodec.tryDecodePrintableUtf8(new byte[0]).orElseThrow());

        assertFalse(BinaryCodec.isLikelyUtf8Text(new byte[]{0x41, 0x00, 0x42}));
        assertFalse(BinaryCodec.isLikelyUtf8Text(new byte[]{(byte) 0xFF, (byte) 0xFE, 0x01}));
    }

    @Test
    void roundTripsHexWithFlexibleSeparators() {
        byte[] raw = new byte[]{0x00, 0x0A, (byte) 0xFF, 0x1C, 0x7F};
        String hex = BinaryCodec.toHex(raw);
        assertEquals("00 0A FF 1C 7F", hex);

        assertArrayEquals(raw, BinaryCodec.fromHex(hex));
        assertArrayEquals(raw, BinaryCodec.fromHex("0x00:0a-ff, 0X1c\n7f"));
        assertArrayEquals(new byte[0], BinaryCodec.fromHex("   "));
    }

    @Test
    void rejectsMalformedHex() {
        assertThrows(IllegalArgumentException.class, () -> BinaryCodec.fromHex("ABC"));
        assertThrows(IllegalArgumentException.class, () -> BinaryCodec.fromHex("ZZ"));
    }

    @Test
    void formatsPreviewsForTextAndBinary() {
        assertEquals("line1\\nline2", BinaryCodec.preview("line1\nline2".getBytes(StandardCharsets.UTF_8), 50));
        String binPreview = BinaryCodec.preview(new byte[]{0x00, (byte) 0xDE, (byte) 0xAD, (byte) 0xBE}, 50);
        assertTrue(binPreview.startsWith("[BIN 4 B] 00 DE AD BE"));
    }

    @Test
    void comparesKeysUnsignedBytewiseLikeLevelDb() {
        ByteArrayKey low = ByteArrayKey.of(new byte[]{0x7F});
        ByteArrayKey high = ByteArrayKey.of(new byte[]{(byte) 0x80});
        assertTrue(low.compareTo(high) < 0);
    }
}
