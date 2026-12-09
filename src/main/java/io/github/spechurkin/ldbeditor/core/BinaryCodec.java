package io.github.spechurkin.ldbeditor.core;

import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CharsetDecoder;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

/**
 * Binary-safe UTF-8 and hexadecimal conversion helpers for LevelDB keys and values.
 */
public final class BinaryCodec {
    private static final char[] HEX_UPPER = "0123456789ABCDEF".toCharArray();

    private BinaryCodec() {
    }

    public static byte[] encodeUtf8(String text) {
        Objects.requireNonNull(text, "text");
        return text.getBytes(StandardCharsets.UTF_8);
    }

    /**
     * Decodes bytes as strict UTF-8 without replacement characters, rejecting NUL or non-whitespace control chars.
     */
    public static Optional<String> tryDecodePrintableUtf8(byte[] data) {
        Objects.requireNonNull(data, "data");
        if (data.length == 0) {
            return Optional.of("");
        }
        CharsetDecoder decoder = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT);
        try {
            CharBuffer decoded = decoder.decode(ByteBuffer.wrap(data));
            String text = decoded.toString();
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c == '\0' || (c < 0x20 && c != '\t' && c != '\n' && c != '\r') || c == 0x7F) {
                    return Optional.empty();
                }
            }
            return Optional.of(text);
        } catch (CharacterCodingException e) {
            return Optional.empty();
        }
    }

    public static boolean isLikelyUtf8Text(byte[] data) {
        return tryDecodePrintableUtf8(data).isPresent();
    }

    public static String decodeUtf8Lossy(byte[] data) {
        Objects.requireNonNull(data, "data");
        return new String(data, StandardCharsets.UTF_8);
    }

    public static String toHex(byte[] data) {
        Objects.requireNonNull(data, "data");
        if (data.length == 0) {
            return "";
        }
        StringBuilder sb = new StringBuilder(data.length * 3 - 1);
        for (int i = 0; i < data.length; i++) {
            if (i > 0) sb.append(' ');
            int b = data[i] & 0xFF;
            sb.append(HEX_UPPER[b >>> 4]).append(HEX_UPPER[b & 0x0F]);
        }
        return sb.toString();
    }

    public static String toCompactHex(byte[] data) {
        Objects.requireNonNull(data, "data");
        StringBuilder sb = new StringBuilder(data.length * 2);
        for (byte value : data) {
            int b = value & 0xFF;
            sb.append(HEX_UPPER[b >>> 4]).append(HEX_UPPER[b & 0x0F]);
        }
        return sb.toString();
    }

    /**
     * Parses hexadecimal text into bytes, ignoring spaces, line breaks, colons, hyphens, commas, and 0x prefixes.
     */
    public static byte[] fromHex(String hex) {
        Objects.requireNonNull(hex, "hex");
        StringBuilder clean = new StringBuilder(hex.length());
        int len = hex.length();
        for (int i = 0; i < len; i++) {
            char c = hex.charAt(i);
            if (Character.isWhitespace(c) || c == ':' || c == '-' || c == ',') {
                continue;
            }
            if (c == '0' && i + 1 < len && (hex.charAt(i + 1) == 'x' || hex.charAt(i + 1) == 'X')) {
                i++;
                continue;
            }
            if (Character.digit(c, 16) < 0) {
                throw new IllegalArgumentException("Invalid hex character '" + c + "' at index " + i);
            }
            clean.append(c);
        }
        if ((clean.length() & 1) != 0) {
            throw new IllegalArgumentException("Hex input must contain an even number of digits (got " + clean.length() + ")");
        }
        byte[] result = new byte[clean.length() / 2];
        for (int i = 0; i < result.length; i++) {
            int hi = Character.digit(clean.charAt(i * 2), 16);
            int lo = Character.digit(clean.charAt(i * 2 + 1), 16);
            result[i] = (byte) ((hi << 4) | lo);
        }
        return result;
    }

    /**
     * Single-line preview for tables: escapes line breaks for text, renders hex prefix for binary.
     */
    public static String preview(byte[] data, int maxChars) {
        Objects.requireNonNull(data, "data");
        if (data.length == 0) {
            return "";
        }
        Optional<String> utf8 = tryDecodePrintableUtf8(data);
        if (utf8.isPresent()) {
            String singleLine = utf8.get()
                    .replace("\r\n", "\\n")
                    .replace("\n", "\\n")
                    .replace("\r", "\\r")
                    .replace("\t", "\\t");
            if (singleLine.length() <= maxChars) {
                return singleLine;
            }
            return singleLine.substring(0, Math.max(1, maxChars - 1)) + "…";
        }
        int previewBytes = Math.min(data.length, Math.max(4, maxChars / 3));
        byte[] slice = new byte[previewBytes];
        System.arraycopy(data, 0, slice, 0, previewBytes);
        String hex = toHex(slice);
        String suffix = data.length > previewBytes ? " …" : "";
        return String.format(Locale.ROOT, "[BIN %d B] %s%s", data.length, hex, suffix);
    }
}
