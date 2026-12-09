package io.github.spechurkin.ldbeditor.core;

import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.*;

class WorkspaceModelTest {

    @Test
    void tracksAddModifyDeleteRenameAndRevertAccurately() {
        WorkspaceModel model = new WorkspaceModel();
        model.load(List.of(
                new DbEntry(ByteArrayKey.ofUtf8("a"), BinaryCodec.encodeUtf8("1")),
                new DbEntry(ByteArrayKey.ofUtf8("b"), BinaryCodec.encodeUtf8("2"))
        ));

        assertFalse(model.hasUnsavedChanges());
        assertEquals(2, model.totalActiveCount());

        // Modify and revert back to exact original value clears dirty state
        model.put(ByteArrayKey.ofUtf8("a"), BinaryCodec.encodeUtf8("1-edited"));
        assertEquals(1, model.dirtyCount());
        assertEquals(WorkspaceModel.EntryStatus.MODIFIED, model.get(ByteArrayKey.ofUtf8("a")).orElseThrow().status());

        model.put(ByteArrayKey.ofUtf8("a"), BinaryCodec.encodeUtf8("1"));
        assertFalse(model.hasUnsavedChanges());

        // Add then delete unsaved key leaves no tombstone
        model.put(ByteArrayKey.ofUtf8("c"), BinaryCodec.encodeUtf8("3"));
        assertEquals(3, model.totalActiveCount());
        assertEquals(WorkspaceModel.EntryStatus.ADDED, model.get(ByteArrayKey.ofUtf8("c")).orElseThrow().status());
        model.delete(ByteArrayKey.ofUtf8("c"));
        assertTrue(model.get(ByteArrayKey.ofUtf8("c")).isEmpty());
        assertFalse(model.hasUnsavedChanges());

        // Rename stages delete + put
        model.rename(ByteArrayKey.ofUtf8("b"), ByteArrayKey.ofUtf8("b_new"), BinaryCodec.encodeUtf8("2-updated"));
        assertEquals(2, model.dirtyCount());
        assertEquals(WorkspaceModel.EntryStatus.DELETED, model.get(ByteArrayKey.ofUtf8("b")).orElseThrow().status());
        assertEquals(WorkspaceModel.EntryStatus.ADDED, model.get(ByteArrayKey.ofUtf8("b_new")).orElseThrow().status());
        assertEquals(2, model.totalActiveCount());
        assertEquals(2, model.entries(false).size());
        assertEquals(3, model.entries(true).size());
    }

    @Test
    void commitsAtomicallyAndPreservesStagedChangesOnSessionFailure() {
        InMemoryDbSession session = new InMemoryDbSession();
        session.seed("k1", "v1");
        session.seed("k2", "v2");

        WorkspaceModel model = new WorkspaceModel();
        model.load(session.readAll(false));
        model.put(ByteArrayKey.ofUtf8("k1"), BinaryCodec.encodeUtf8("v1-new"));
        model.delete(ByteArrayKey.ofUtf8("k2"));
        model.put(ByteArrayKey.ofUtf8("k3"), BinaryCodec.encodeUtf8("v3"));

        session.failNextWrite = true;
        assertThrows(RuntimeException.class, () -> model.commit(session, true));
        assertTrue(model.hasUnsavedChanges());
        assertEquals(3, model.dirtyCount());

        session.failNextWrite = false;
        int written = model.commit(session, true);
        assertEquals(3, written);
        assertTrue(session.lastSyncFlag);
        assertFalse(model.hasUnsavedChanges());

        assertEquals("v1-new", BinaryCodec.decodeUtf8Lossy(session.get(BinaryCodec.encodeUtf8("k1"))));
        assertNull(session.get(BinaryCodec.encodeUtf8("k2")));
        assertEquals("v3", BinaryCodec.decodeUtf8Lossy(session.get(BinaryCodec.encodeUtf8("k3"))));
    }

    static final class InMemoryDbSession implements DbSession {
        final NavigableMap<ByteArrayKey, byte[]> store = new TreeMap<>();
        boolean failNextWrite = false;
        boolean lastSyncFlag = false;

        void seed(String key, String value) {
            store.put(ByteArrayKey.ofUtf8(key), BinaryCodec.encodeUtf8(value));
        }

        @Override
        public Path path() {
            return Path.of("in-memory");
        }

        @Override
        public List<DbEntry> readAll(boolean verifyChecksums) {
            List<DbEntry> out = new ArrayList<>(store.size());
            store.forEach((k, v) -> out.add(new DbEntry(k, v)));
            return out;
        }

        @Override
        public byte[] get(byte[] key) {
            byte[] val = store.get(ByteArrayKey.of(key));
            return val == null ? null : val.clone();
        }

        @Override
        public void applyBatch(List<Mutation> mutations, boolean sync) {
            if (failNextWrite) {
                throw new RuntimeException("Simulated write failure");
            }
            lastSyncFlag = sync;
            for (Mutation m : mutations) {
                switch (m) {
                    case Mutation.Put put -> store.put(put.key(), put.value());
                    case Mutation.Delete del -> store.remove(del.key());
                }
            }
        }

        @Override
        public void close() {
        }
    }
}
