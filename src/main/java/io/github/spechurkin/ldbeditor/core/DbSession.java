package io.github.spechurkin.ldbeditor.core;

import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

/**
 * Storage abstraction over an open LevelDB instance.
 */
public interface DbSession extends AutoCloseable {
    Path path();

    List<DbEntry> readAll(boolean verifyChecksums);

    byte[] get(byte[] key);

    void applyBatch(List<Mutation> mutations, boolean sync);

    @Override
    void close();

    sealed interface Mutation permits Mutation.Put, Mutation.Delete {
        ByteArrayKey key();

        record Put(ByteArrayKey key, byte[] value) implements Mutation {
            public Put {
                Objects.requireNonNull(key, "key");
                Objects.requireNonNull(value, "value");
                value = value.clone();
            }

            @Override
            public byte[] value() {
                return value.clone();
            }
        }

        record Delete(ByteArrayKey key) implements Mutation {
            public Delete {
                Objects.requireNonNull(key, "key");
            }
        }
    }
}
