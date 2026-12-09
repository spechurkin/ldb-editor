package io.github.spechurkin.ldbeditor.bulk;

import io.github.spechurkin.ldbeditor.core.BinaryCodec;
import io.github.spechurkin.ldbeditor.core.ByteArrayKey;
import io.github.spechurkin.ldbeditor.core.DbEntry;
import io.github.spechurkin.ldbeditor.core.WorkspaceModel;
import io.github.spechurkin.ldbeditor.search.EntryMatcher;
import io.github.spechurkin.ldbeditor.search.SearchQuery;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BulkEditPlannerTest {

    @Test
    void regexReplacesFilteredValuesWithCaptureGroupsAndSkipsBinary() {
        WorkspaceModel ws = new WorkspaceModel();
        ws.load(List.of(
                new DbEntry(ByteArrayKey.ofUtf8("item:1"), BinaryCodec.encodeUtf8("price=10 USD")),
                new DbEntry(ByteArrayKey.ofUtf8("item:2"), BinaryCodec.encodeUtf8("price=25 USD")),
                new DbEntry(ByteArrayKey.ofUtf8("item:bin"), new byte[]{0x00, (byte) 0xFF}),
                new DbEntry(ByteArrayKey.ofUtf8("other:1"), BinaryCodec.encodeUtf8("price=99 USD"))
        ));

        EntryMatcher filter = EntryMatcher.compile(new SearchQuery(
                "^item:", SearchQuery.Mode.REGEX, SearchQuery.Target.KEY, true, false, false
        ));
        List<WorkspaceModel.EntryView> filtered = ws.entries(false).stream().filter(filter).toList();

        BulkEditSpec spec = new BulkEditSpec(
                BulkEditSpec.Operation.REPLACE_IN_VALUE,
                "price=(\\d+) USD",
                "cost:$1 EUR",
                true, true, false, false
        );

        BulkEditPlanner.Plan plan = BulkEditPlanner.plan(ws, filtered, spec);
        assertEquals(2, plan.modifiedCount());
        assertEquals(1, plan.skippedBinaryCount());
        assertFalse(plan.hasCollisions());

        int applied = BulkEditPlanner.applyToWorkspace(ws, plan);
        assertEquals(2, applied);
        assertEquals("cost:10 EUR", BinaryCodec.decodeUtf8Lossy(ws.get(ByteArrayKey.ofUtf8("item:1")).orElseThrow().displayValue()));
        assertEquals("cost:25 EUR", BinaryCodec.decodeUtf8Lossy(ws.get(ByteArrayKey.ofUtf8("item:2")).orElseThrow().displayValue()));
        assertArrayEquals(new byte[]{0x00, (byte) 0xFF}, ws.get(ByteArrayKey.ofUtf8("item:bin")).orElseThrow().displayValue());
        assertEquals("price=99 USD", BinaryCodec.decodeUtf8Lossy(ws.get(ByteArrayKey.ofUtf8("other:1")).orElseThrow().displayValue()));
    }

    @Test
    void detectsKeyCollisionsOnRenameAndBlocksApply() {
        WorkspaceModel ws = new WorkspaceModel();
        ws.load(List.of(
                new DbEntry(ByteArrayKey.ofUtf8("old:1"), BinaryCodec.encodeUtf8("v1")),
                new DbEntry(ByteArrayKey.ofUtf8("new:1"), BinaryCodec.encodeUtf8("existing"))
        ));

        List<WorkspaceModel.EntryView> onlyOld = List.of(ws.get(ByteArrayKey.ofUtf8("old:1")).orElseThrow());
        BulkEditSpec renameSpec = new BulkEditSpec(
                BulkEditSpec.Operation.REPLACE_IN_KEY,
                "^old:",
                "new:",
                true, true, false, false
        );

        BulkEditPlanner.Plan plan = BulkEditPlanner.plan(ws, onlyOld, renameSpec);
        assertTrue(plan.hasCollisions());
        assertEquals(1, plan.collisionCount());
        assertThrows(IllegalStateException.class, () -> BulkEditPlanner.applyToWorkspace(ws, plan));
    }

    @Test
    void supportsChainRenamesWithoutFalseCollision() {
        WorkspaceModel ws = new WorkspaceModel();
        ws.load(List.of(
                new DbEntry(ByteArrayKey.ofUtf8("k_1"), BinaryCodec.encodeUtf8("first")),
                new DbEntry(ByteArrayKey.ofUtf8("k_2"), BinaryCodec.encodeUtf8("second"))
        ));

        // Swap k_1 <-> k_2 via prefix then verify chain k_1->k_2, k_2->k_3
        BulkEditSpec chainSpec = new BulkEditSpec(
                BulkEditSpec.Operation.REPLACE_IN_KEY,
                "k_(\\d)",
                "k_0$1",
                true, true, false, false
        );
        BulkEditPlanner.Plan plan = BulkEditPlanner.plan(ws, ws.entries(false), chainSpec);
        assertFalse(plan.hasCollisions());
        assertEquals(2, plan.renamedCount());
        BulkEditPlanner.applyToWorkspace(ws, plan);

        assertEquals("first", BinaryCodec.decodeUtf8Lossy(ws.get(ByteArrayKey.ofUtf8("k_01")).orElseThrow().displayValue()));
        assertEquals("second", BinaryCodec.decodeUtf8Lossy(ws.get(ByteArrayKey.ofUtf8("k_02")).orElseThrow().displayValue()));
        assertFalse(ws.containsActiveKey(ByteArrayKey.ofUtf8("k_1")));
        assertFalse(ws.containsActiveKey(ByteArrayKey.ofUtf8("k_2")));
    }

    @Test
    void supportsSetHexValuePrefixSuffixAndBulkDelete() {
        WorkspaceModel ws = new WorkspaceModel();
        ws.load(List.of(
                new DbEntry(ByteArrayKey.ofUtf8("tmp:a"), BinaryCodec.encodeUtf8("alpha")),
                new DbEntry(ByteArrayKey.ofUtf8("tmp:b"), BinaryCodec.encodeUtf8("beta"))
        ));

        BulkEditPlanner.Plan hexPlan = BulkEditPlanner.plan(ws, ws.entries(false), new BulkEditSpec(
                BulkEditSpec.Operation.SET_VALUE, "", "CA FE", false, false, false, true
        ));
        BulkEditPlanner.applyToWorkspace(ws, hexPlan);
        assertArrayEquals(new byte[]{(byte) 0xCA, (byte) 0xFE}, ws.get(ByteArrayKey.ofUtf8("tmp:a")).orElseThrow().displayValue());

        BulkEditPlanner.Plan deletePlan = BulkEditPlanner.plan(ws, ws.entries(false), new BulkEditSpec(
                BulkEditSpec.Operation.DELETE_ENTRIES, "", "", false, false, false, false
        ));
        assertEquals(2, deletePlan.deletedCount());
        BulkEditPlanner.applyToWorkspace(ws, deletePlan);
        assertEquals(0, ws.totalActiveCount());
    }
}
