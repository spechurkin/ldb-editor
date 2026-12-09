package io.github.spechurkin.ldbeditor.core;

import java.util.Objects;

/**
 * Immutable LevelDB key-value record.
 */
public record DbEntry(ByteArrayKey key, byte[] value) {
    public DbEntry(ByteArrayKey key, byte[] value) {
        this.key = Objects.requireNonNull(key, "key");
        this.value = Objects.requireNonNull(value, "value").clone();
    }

    @Override
    public byte[] value() {
        return value.clone();
    }
}
