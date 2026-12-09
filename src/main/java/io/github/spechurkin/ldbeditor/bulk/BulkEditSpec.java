package io.github.spechurkin.ldbeditor.bulk;

import java.util.Objects;

/**
 * Specification for a bulk edit operation applied to filtered or selected entries.
 */
public record BulkEditSpec(
        Operation operation,
        String findPattern,
        String replacement,
        boolean useRegex,
        boolean caseSensitive,
        boolean regexDotAll,
        boolean hexInput
) {
    public BulkEditSpec {
        Objects.requireNonNull(operation, "operation");
        findPattern = findPattern == null ? "" : findPattern;
        replacement = replacement == null ? "" : replacement;
    }

    public enum Operation {
        REPLACE_IN_VALUE,
        SET_VALUE,
        PREFIX_VALUE,
        SUFFIX_VALUE,
        REPLACE_IN_KEY,
        PREFIX_KEY,
        SUFFIX_KEY,
        DELETE_ENTRIES
    }
}
