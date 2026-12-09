package io.github.spechurkin.ldbeditor.core;

import io.multileveldb.Batch;
import io.multileveldb.Cursor;
import io.multileveldb.Database;
import io.multileveldb.Snapshot;
import io.multileveldb.options.Compression;
import io.multileveldb.options.OpenOptions;
import io.multileveldb.options.ReadOptions;
import io.multileveldb.options.WriteOptions;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * {@link DbSession} backed by {@code io.github.spechurkin:multileveldb}.
 */
public final class MultiLevelDbSession implements DbSession {
    private final Path path;
    private final Database database;

    private MultiLevelDbSession(Path path, Database database) {
        this.path = Objects.requireNonNull(path, "path");
        this.database = Objects.requireNonNull(database, "database");
    }

    public static MultiLevelDbSession open(Path path, boolean createIfMissing, Compression compression) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(compression, "compression");
        ensureNativeLibraryReady();
        try (OpenOptions options = new OpenOptions()
                .createIfMissing(createIfMissing)
                .compression(compression)) {
            Database db = Database.open(path, options);
            NativeLibraryManager.markNativeApiBound();
            return new MultiLevelDbSession(path, db);
        }
    }

    public static MultiLevelDbSession create(Path path, Compression compression) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(compression, "compression");
        ensureNativeLibraryReady();
        try (OpenOptions options = new OpenOptions().compression(compression)) {
            Database db = Database.create(path, options);
            NativeLibraryManager.markNativeApiBound();
            return new MultiLevelDbSession(path, db);
        }
    }

    private static void ensureNativeLibraryReady() {
        if (NativeLibraryManager.isNativeApiBound()) {
            return;
        }
        NativeLibraryManager.ProbeResult probe = NativeLibraryManager.probeCurrent();
        if (!probe.success()) {
            throw new NativeLibraryUnavailableException(probe.resolution(), probe.detail());
        }
    }

    @Override
    public Path path() {
        return path;
    }

    @Override
    public List<DbEntry> readAll(boolean verifyChecksums) {
        List<DbEntry> entries = new ArrayList<>();
        try (ReadOptions readOptions = new ReadOptions()
                .verifyChecksums(verifyChecksums)
                .fillCache(false);
             Snapshot snapshot = database.createSnapshot();
             Cursor cursor = database.iterator(readOptions, snapshot)) {
            cursor.seekToFirst();
            while (cursor.isValid()) {
                entries.add(new DbEntry(ByteArrayKey.of(cursor.key()), cursor.value()));
                cursor.next();
            }
            cursor.status();
        }
        return entries;
    }

    @Override
    public byte[] get(byte[] key) {
        return database.get(key);
    }

    @Override
    public void applyBatch(List<Mutation> mutations, boolean sync) {
        Objects.requireNonNull(mutations, "mutations");
        if (mutations.isEmpty()) {
            return;
        }
        try (Batch batch = database.createBatch();
             WriteOptions writeOptions = new WriteOptions().sync(sync)) {
            for (Mutation mutation : mutations) {
                switch (mutation) {
                    case Mutation.Put put -> batch.put(put.key().bytes(), put.value());
                    case Mutation.Delete del -> batch.delete(del.key().bytes());
                }
            }
            database.write(batch, writeOptions);
        }
    }

    @Override
    public void close() {
        database.close();
    }

    public static final class NativeLibraryUnavailableException extends RuntimeException {
        private final NativeLibraryManager.Resolution resolution;

        public NativeLibraryUnavailableException(NativeLibraryManager.Resolution resolution, String detail) {
            super(detail);
            this.resolution = resolution;
        }

        public NativeLibraryManager.Resolution resolution() {
            return resolution;
        }
    }
}
