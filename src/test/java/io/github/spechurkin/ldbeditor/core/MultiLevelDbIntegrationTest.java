package io.github.spechurkin.ldbeditor.core;

import io.github.spechurkin.ldbeditor.bulk.BulkEditPlanner;
import io.github.spechurkin.ldbeditor.bulk.BulkEditSpec;
import io.github.spechurkin.ldbeditor.search.EntryMatcher;
import io.github.spechurkin.ldbeditor.search.SearchQuery;
import io.multileveldb.errors.InvalidArgumentException;
import io.multileveldb.options.Compression;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIf;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end integration tests against the real {@code multileveldb} native shared library.
 */
class MultiLevelDbIntegrationTest {

    static boolean isNativeLibraryAvailable() {
        NativeLibraryManager.applySavedPreferenceIfUnset();
        return NativeLibraryManager.probeCurrent().success();
    }

    @Test
    @EnabledIf("isNativeLibraryAvailable")
    void createsWritesSearchesBulkEditsAndReopensRealDatabase(@TempDir Path tempDir) {
        Path dbDir = tempDir.resolve("sample-ldb");

        try (MultiLevelDbSession session = MultiLevelDbSession.create(dbDir, Compression.SNAPPY)) {
            WorkspaceModel ws = new WorkspaceModel();
            ws.load(session.readAll(true));
            ws.put(ByteArrayKey.ofUtf8("user:1"), BinaryCodec.encodeUtf8("status=active"));
            ws.put(ByteArrayKey.ofUtf8("user:2"), BinaryCodec.encodeUtf8("status=active"));
            ws.put(ByteArrayKey.ofUtf8("meta:ver"), BinaryCodec.encodeUtf8("1"));
            assertEquals(3, ws.commit(session, true));
        }

        // Creating over an existing database must fail via multileveldb errorIfExists
        assertThrows(InvalidArgumentException.class, () -> MultiLevelDbSession.create(dbDir, Compression.SNAPPY));

        try (MultiLevelDbSession reopened = MultiLevelDbSession.open(dbDir, false, Compression.SNAPPY)) {
            WorkspaceModel ws = new WorkspaceModel();
            ws.load(reopened.readAll(true));
            assertEquals(3, ws.totalActiveCount());

            EntryMatcher regex = EntryMatcher.compile(new SearchQuery(
                    "^user:\\d+$", SearchQuery.Mode.REGEX, SearchQuery.Target.KEY, true, false, false
            ));
            List<WorkspaceModel.EntryView> matched = ws.entries(false).stream().filter(regex).toList();
            assertEquals(2, matched.size());

            BulkEditPlanner.Plan plan = BulkEditPlanner.plan(ws, matched, new BulkEditSpec(
                    BulkEditSpec.Operation.REPLACE_IN_VALUE,
                    "status=(\\w+)",
                    "state:$1_verified",
                    true, true, false, false
            ));
            BulkEditPlanner.applyToWorkspace(ws, plan);
            ws.commit(reopened, true);

            assertEquals("state:active_verified", BinaryCodec.decodeUtf8Lossy(reopened.get(BinaryCodec.encodeUtf8("user:1"))));
            assertEquals("state:active_verified", BinaryCodec.decodeUtf8Lossy(reopened.get(BinaryCodec.encodeUtf8("user:2"))));
            assertEquals("1", BinaryCodec.decodeUtf8Lossy(reopened.get(BinaryCodec.encodeUtf8("meta:ver"))));

            // Bulk rename keys and bulk delete persisted cleanly
            BulkEditPlanner.Plan renamePlan = BulkEditPlanner.plan(ws, ws.entries(false).stream().filter(regex).toList(),
                    new BulkEditSpec(BulkEditSpec.Operation.REPLACE_IN_KEY, "^user:", "account:", true, true, false, false));
            assertFalse(renamePlan.hasCollisions());
            BulkEditPlanner.applyToWorkspace(ws, renamePlan);
            ws.commit(reopened, false);

            assertNull(reopened.get(BinaryCodec.encodeUtf8("user:1")));
            assertEquals("state:active_verified", BinaryCodec.decodeUtf8Lossy(reopened.get(BinaryCodec.encodeUtf8("account:1"))));
            assertEquals("state:active_verified", BinaryCodec.decodeUtf8Lossy(reopened.get(BinaryCodec.encodeUtf8("account:2"))));
        }
    }

    @Test
    @EnabledIf("isNativeLibraryAvailable")
    void preservesBinaryKeysEmptyValuesAndHexSearchOnRealDatabase(@TempDir Path tempDir) {
        Path dbDir = tempDir.resolve("binary-ldb");
        byte[] binKey = new byte[]{0x00, 0x01, (byte) 0xFF, 0x7F};
        byte[] binVal = new byte[]{(byte) 0xDE, (byte) 0xAD, 0x00, (byte) 0xBE, (byte) 0xEF};
        byte[] emptyKey = BinaryCodec.encodeUtf8("empty");

        try (MultiLevelDbSession session = MultiLevelDbSession.create(dbDir, Compression.NONE)) {
            WorkspaceModel ws = new WorkspaceModel();
            ws.load(session.readAll(true));
            ws.put(ByteArrayKey.of(binKey), binVal);
            ws.put(ByteArrayKey.of(emptyKey), new byte[0]);
            ws.commit(session, true);
        }

        try (MultiLevelDbSession reopened = MultiLevelDbSession.open(dbDir, false, Compression.NONE)) {
            assertArrayEquals(binVal, reopened.get(binKey));
            byte[] emptyRead = reopened.get(emptyKey);
            assertNotNull(emptyRead);
            assertEquals(0, emptyRead.length);

            WorkspaceModel ws = new WorkspaceModel();
            ws.load(reopened.readAll(true));
            EntryMatcher hexSearch = EntryMatcher.compile(new SearchQuery(
                    "AD 00 BE", SearchQuery.Mode.HEX, SearchQuery.Target.VALUE, false, false, false
            ));
            List<WorkspaceModel.EntryView> found = ws.entries(false).stream().filter(hexSearch).toList();
            assertEquals(1, found.size());
            assertArrayEquals(binKey, found.getFirst().key().bytes());
        }
    }
}
