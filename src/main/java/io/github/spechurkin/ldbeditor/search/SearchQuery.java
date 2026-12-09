package io.github.spechurkin.ldbeditor.search;

import java.util.Objects;

/**
 * Filter specification for searching LevelDB entries by key, value, or both.
 */
public record SearchQuery(
        String query,
        Mode mode,
        Target target,
        boolean caseSensitive,
        boolean regexDotAll,
        boolean invertMatch
) {
    public SearchQuery {
        query = query == null ? "" : query;
        Objects.requireNonNull(mode, "mode");
        Objects.requireNonNull(target, "target");
    }

    public static SearchQuery matchAll() {
        return new SearchQuery("", Mode.CONTAINS, Target.KEY_AND_VALUE, false, false, false);
    }

    public boolean isEmpty() {
        return query.isEmpty();
    }

    public enum Mode {
        CONTAINS,
        PREFIX,
        EXACT,
        REGEX,
        HEX
    }

    public enum Target {
        KEY_AND_VALUE,
        KEY,
        VALUE
    }
}
