package io.github.spechurkin.ldbeditor.search;

import io.github.spechurkin.ldbeditor.core.BinaryCodec;
import io.github.spechurkin.ldbeditor.core.ByteArrayKey;
import io.github.spechurkin.ldbeditor.core.DbEntry;
import io.github.spechurkin.ldbeditor.core.WorkspaceModel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EntryMatcherTest {
    private List<WorkspaceModel.EntryView> entries;

    @BeforeEach
    void setUp() {
        WorkspaceModel model = new WorkspaceModel();
        model.load(List.of(
                new DbEntry(ByteArrayKey.ofUtf8("user:101"), BinaryCodec.encodeUtf8("{\"role\":\"admin\",\"note\":\"line1\nline2\"}")),
                new DbEntry(ByteArrayKey.ofUtf8("user:202"), BinaryCodec.encodeUtf8("{\"role\":\"guest\"}")),
                new DbEntry(ByteArrayKey.ofUtf8("config:theme"), BinaryCodec.encodeUtf8("Dark")),
                new DbEntry(ByteArrayKey.of(new byte[]{0x01, 0x02, (byte) 0xFF}), new byte[]{(byte) 0xDE, (byte) 0xAD, (byte) 0xBE, (byte) 0xEF})
        ));
        entries = model.entries(false);
    }

    @Test
    void filtersByRegexAcrossKeysAndValuesWithCaseAndDotAll() {
        EntryMatcher byKeyRegex = EntryMatcher.compile(new SearchQuery(
                "^user:\\d{3}$", SearchQuery.Mode.REGEX, SearchQuery.Target.KEY, false, false, false
        ));
        assertEquals(2, entries.stream().filter(byKeyRegex).count());

        EntryMatcher multilineWithoutDotAll = EntryMatcher.compile(new SearchQuery(
                "line1.line2", SearchQuery.Mode.REGEX, SearchQuery.Target.VALUE, true, false, false
        ));
        assertEquals(0, entries.stream().filter(multilineWithoutDotAll).count());

        EntryMatcher multilineWithDotAll = EntryMatcher.compile(new SearchQuery(
                "line1.line2", SearchQuery.Mode.REGEX, SearchQuery.Target.VALUE, true, true, false
        ));
        assertEquals(1, entries.stream().filter(multilineWithDotAll).count());
    }

    @Test
    void filtersByContainsPrefixExactAndInvert() {
        EntryMatcher prefix = EntryMatcher.compile(new SearchQuery(
                "user:", SearchQuery.Mode.PREFIX, SearchQuery.Target.KEY, true, false, false
        ));
        assertEquals(2, entries.stream().filter(prefix).count());

        EntryMatcher invertedPrefix = EntryMatcher.compile(new SearchQuery(
                "user:", SearchQuery.Mode.PREFIX, SearchQuery.Target.KEY, true, false, true
        ));
        assertEquals(2, entries.stream().filter(invertedPrefix).count());

        EntryMatcher exactCaseInsensitive = EntryMatcher.compile(new SearchQuery(
                "dark", SearchQuery.Mode.EXACT, SearchQuery.Target.VALUE, false, false, false
        ));
        assertEquals(1, entries.stream().filter(exactCaseInsensitive).count());

        EntryMatcher exactCaseSensitive = EntryMatcher.compile(new SearchQuery(
                "dark", SearchQuery.Mode.EXACT, SearchQuery.Target.VALUE, true, false, false
        ));
        assertEquals(0, entries.stream().filter(exactCaseSensitive).count());
    }

    @Test
    void filtersBinaryEntriesUsingHexMode() {
        EntryMatcher hexMatcher = EntryMatcher.compile(new SearchQuery(
                "AD BE", SearchQuery.Mode.HEX, SearchQuery.Target.VALUE, false, false, false
        ));
        List<WorkspaceModel.EntryView> matched = entries.stream().filter(hexMatcher).toList();
        assertEquals(1, matched.size());
        assertArrayEquals(new byte[]{0x01, 0x02, (byte) 0xFF}, matched.getFirst().key().bytes());
    }

    @Test
    void rejectsInvalidRegexAndHexQueries() {
        assertThrows(EntryMatcher.InvalidQueryException.class, () -> EntryMatcher.compile(
                new SearchQuery("[unclosed", SearchQuery.Mode.REGEX, SearchQuery.Target.KEY_AND_VALUE, false, false, false)
        ));
        assertThrows(EntryMatcher.InvalidQueryException.class, () -> EntryMatcher.compile(
                new SearchQuery("0G", SearchQuery.Mode.HEX, SearchQuery.Target.KEY_AND_VALUE, false, false, false)
        ));
    }
}
