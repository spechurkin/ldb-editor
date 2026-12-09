package io.github.spechurkin.ldbeditor.search;

import io.github.spechurkin.ldbeditor.core.BinaryCodec;
import io.github.spechurkin.ldbeditor.core.WorkspaceModel;

import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Compiles a {@link SearchQuery} into a reusable predicate over {@link WorkspaceModel.EntryView}.
 */
public final class EntryMatcher implements Predicate<WorkspaceModel.EntryView> {
    private final SearchQuery query;
    private final Predicate<byte[]> bytePredicate;

    private EntryMatcher(SearchQuery query, Predicate<byte[]> bytePredicate) {
        this.query = query;
        this.bytePredicate = bytePredicate;
    }

    public static EntryMatcher compile(SearchQuery query) {
        Objects.requireNonNull(query, "query");
        if (query.isEmpty()) {
            return new EntryMatcher(query, bytes -> true);
        }
        Predicate<byte[]> predicate = switch (query.mode()) {
            case CONTAINS -> textPredicate(query.query(), query.caseSensitive(),
                    (text, needle) -> text.contains(needle));
            case PREFIX -> textPredicate(query.query(), query.caseSensitive(),
                    (text, needle) -> text.startsWith(needle));
            case EXACT -> textPredicate(query.query(), query.caseSensitive(),
                    String::equals);
            case REGEX -> regexPredicate(query.query(), query.caseSensitive(), query.regexDotAll());
            case HEX -> hexPredicate(query.query());
        };
        return new EntryMatcher(query, predicate);
    }

    private static Predicate<byte[]> textPredicate(
            String rawNeedle,
            boolean caseSensitive,
            TextMatchOp op
    ) {
        String needle = caseSensitive ? rawNeedle : rawNeedle.toLowerCase(Locale.ROOT);
        return bytes -> {
            Optional<String> textOpt = BinaryCodec.tryDecodePrintableUtf8(bytes);
            if (textOpt.isEmpty()) {
                return false;
            }
            String candidate = caseSensitive ? textOpt.get() : textOpt.get().toLowerCase(Locale.ROOT);
            return op.matches(candidate, needle);
        };
    }

    private static Predicate<byte[]> regexPredicate(String patternText, boolean caseSensitive, boolean dotAll) {
        int flags = 0;
        if (!caseSensitive) {
            flags |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        }
        if (dotAll) {
            flags |= Pattern.DOTALL;
        }
        Pattern pattern;
        try {
            pattern = Pattern.compile(patternText, flags);
        } catch (PatternSyntaxException e) {
            throw new InvalidQueryException(e.getDescription(), e);
        }
        return bytes -> {
            Optional<String> textOpt = BinaryCodec.tryDecodePrintableUtf8(bytes);
            return textOpt.isPresent() && pattern.matcher(textOpt.get()).find();
        };
    }

    private static Predicate<byte[]> hexPredicate(String hexQuery) {
        byte[] needle;
        try {
            needle = BinaryCodec.fromHex(hexQuery);
        } catch (IllegalArgumentException e) {
            throw new InvalidQueryException(e.getMessage(), e);
        }
        if (needle.length == 0) {
            return bytes -> true;
        }
        return bytes -> containsSubarray(bytes, needle);
    }

    private static boolean containsSubarray(byte[] haystack, byte[] needle) {
        if (needle.length > haystack.length) {
            return false;
        }
        int limit = haystack.length - needle.length;
        outer:
        for (int i = 0; i <= limit; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    @Override
    public boolean test(WorkspaceModel.EntryView entry) {
        Objects.requireNonNull(entry, "entry");
        if (query.isEmpty()) {
            return true;
        }
        boolean matched = switch (query.target()) {
            case KEY -> bytePredicate.test(entry.key().bytes());
            case VALUE -> bytePredicate.test(entry.displayValue());
            case KEY_AND_VALUE -> bytePredicate.test(entry.key().bytes()) || bytePredicate.test(entry.displayValue());
        };
        return query.invertMatch() != matched;
    }

    @FunctionalInterface
    private interface TextMatchOp {
        boolean matches(String candidate, String needle);
    }

    public static final class InvalidQueryException extends IllegalArgumentException {
        public InvalidQueryException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
