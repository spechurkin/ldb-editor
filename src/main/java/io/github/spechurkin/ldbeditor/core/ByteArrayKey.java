package io.github.spechurkin.ldbeditor.core;

import java.util.Arrays;
import java.util.Objects;

/**
 * Immutable byte-array key with unsigned lexicographical ordering matching LevelDB's default comparator.
 */
public final class ByteArrayKey implements Comparable<ByteArrayKey> {
    private final byte[] bytes;
    private final int hash;

    private ByteArrayKey(byte[] copy) {
        this.bytes = copy;
        this.hash = Arrays.hashCode(copy);
    }

    public static ByteArrayKey of(byte[] bytes) {
        Objects.requireNonNull(bytes, "bytes");
        return new ByteArrayKey(bytes.clone());
    }

    public static ByteArrayKey ofUtf8(String text) {
        Objects.requireNonNull(text, "text");
        return new ByteArrayKey(BinaryCodec.encodeUtf8(text));
    }

    public byte[] bytes() {
        return bytes.clone();
    }

    public int length() {
        return bytes.length;
    }

    @Override
    public int compareTo(ByteArrayKey other) {
        return Arrays.compareUnsigned(this.bytes, other.bytes);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof ByteArrayKey that)) return false;
        return this.hash == that.hash && Arrays.equals(this.bytes, that.bytes);
    }

    @Override
    public int hashCode() {
        return hash;
    }

    @Override
    public String toString() {
        return BinaryCodec.preview(bytes, 64);
    }
}
