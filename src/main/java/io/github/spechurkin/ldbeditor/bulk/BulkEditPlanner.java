package io.github.spechurkin.ldbeditor.bulk;

import io.github.spechurkin.ldbeditor.core.BinaryCodec;
import io.github.spechurkin.ldbeditor.core.ByteArrayKey;
import io.github.spechurkin.ldbeditor.core.WorkspaceModel;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * Dry-run planner and executor for bulk edits over filtered/selected LevelDB entries.
 * Detects key collisions across renamed targets and existing workspace keys before applying mutations.
 */
public final class BulkEditPlanner {
    private BulkEditPlanner() {
    }

    public static Plan plan(
            WorkspaceModel workspace,
            List<WorkspaceModel.EntryView> targets,
            BulkEditSpec spec
    ) {
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(targets, "targets");
        Objects.requireNonNull(spec, "spec");

        Pattern compiledPattern = compileReplacePatternIfNeeded(spec);
        byte[] fixedSetBytes = resolveFixedSetBytes(spec);

        List<PlannedChange> rawChanges = new ArrayList<>(targets.size());
        for (WorkspaceModel.EntryView entry : targets) {
            if (entry.status() == WorkspaceModel.EntryStatus.DELETED) {
                continue;
            }
            rawChanges.add(computeSingle(entry, spec, compiledPattern, fixedSetBytes));
        }

        List<PlannedChange> resolved = detectCollisions(workspace, rawChanges);

        int modified = 0;
        int renamed = 0;
        int deleted = 0;
        int unchanged = 0;
        int skippedBinary = 0;
        int collisions = 0;
        for (PlannedChange change : resolved) {
            switch (change.kind()) {
                case UPDATE_VALUE -> modified++;
                case RENAME_KEY -> renamed++;
                case DELETE -> deleted++;
                case UNCHANGED -> unchanged++;
                case SKIPPED_BINARY -> skippedBinary++;
                case COLLISION -> collisions++;
            }
        }
        return new Plan(
                Collections.unmodifiableList(resolved),
                modified,
                renamed,
                deleted,
                unchanged,
                skippedBinary,
                collisions
        );
    }

    public static int applyToWorkspace(WorkspaceModel workspace, Plan plan) {
        Objects.requireNonNull(workspace, "workspace");
        Objects.requireNonNull(plan, "plan");
        if (plan.hasCollisions()) {
            throw new IllegalStateException("Cannot apply bulk edit plan with " + plan.collisionCount() + " key collision(s)");
        }

        List<PlannedChange> renames = new ArrayList<>();
        int applied = 0;
        for (PlannedChange change : plan.changes()) {
            switch (change.kind()) {
                case DELETE -> {
                    workspace.delete(change.oldKey());
                    applied++;
                }
                case UPDATE_VALUE -> {
                    workspace.put(change.newKey(), change.newValue());
                    applied++;
                }
                case RENAME_KEY -> renames.add(change);
                case UNCHANGED, SKIPPED_BINARY, COLLISION -> {
                    // no-op
                }
            }
        }
        // Delete all old keys first, then insert all new keys so swap/chain renames never overwrite each other.
        for (PlannedChange rename : renames) {
            workspace.delete(rename.oldKey());
        }
        for (PlannedChange rename : renames) {
            workspace.put(rename.newKey(), rename.newValue());
            applied++;
        }
        return applied;
    }

    private static PlannedChange computeSingle(
            WorkspaceModel.EntryView entry,
            BulkEditSpec spec,
            Pattern compiledPattern,
            byte[] fixedSetBytes
    ) {
        ByteArrayKey oldKey = entry.key();
        byte[] oldVal = entry.displayValue();

        return switch (spec.operation()) {
            case DELETE_ENTRIES -> new PlannedChange(oldKey, null, oldVal, null, ChangeKind.DELETE);

            case SET_VALUE -> {
                if (Arrays.equals(oldVal, fixedSetBytes)) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.UNCHANGED);
                }
                yield new PlannedChange(oldKey, oldKey, oldVal, fixedSetBytes, ChangeKind.UPDATE_VALUE);
            }

            case REPLACE_IN_VALUE -> {
                Optional<String> textOpt = BinaryCodec.tryDecodePrintableUtf8(oldVal);
                if (textOpt.isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.SKIPPED_BINARY);
                }
                String replaced = replaceText(textOpt.get(), compiledPattern, spec.replacement(), spec.useRegex());
                byte[] newBytes = BinaryCodec.encodeUtf8(replaced);
                if (Arrays.equals(oldVal, newBytes)) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.UNCHANGED);
                }
                yield new PlannedChange(oldKey, oldKey, oldVal, newBytes, ChangeKind.UPDATE_VALUE);
            }

            case PREFIX_VALUE -> {
                Optional<String> textOpt = BinaryCodec.tryDecodePrintableUtf8(oldVal);
                if (textOpt.isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.SKIPPED_BINARY);
                }
                if (spec.replacement().isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.UNCHANGED);
                }
                byte[] newBytes = BinaryCodec.encodeUtf8(spec.replacement() + textOpt.get());
                yield new PlannedChange(oldKey, oldKey, oldVal, newBytes, ChangeKind.UPDATE_VALUE);
            }

            case SUFFIX_VALUE -> {
                Optional<String> textOpt = BinaryCodec.tryDecodePrintableUtf8(oldVal);
                if (textOpt.isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.SKIPPED_BINARY);
                }
                if (spec.replacement().isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.UNCHANGED);
                }
                byte[] newBytes = BinaryCodec.encodeUtf8(textOpt.get() + spec.replacement());
                yield new PlannedChange(oldKey, oldKey, oldVal, newBytes, ChangeKind.UPDATE_VALUE);
            }

            case REPLACE_IN_KEY -> {
                Optional<String> keyTextOpt = BinaryCodec.tryDecodePrintableUtf8(oldKey.bytes());
                if (keyTextOpt.isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.SKIPPED_BINARY);
                }
                String replaced = replaceText(keyTextOpt.get(), compiledPattern, spec.replacement(), spec.useRegex());
                ByteArrayKey newKey = ByteArrayKey.ofUtf8(replaced);
                if (newKey.equals(oldKey)) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.UNCHANGED);
                }
                yield new PlannedChange(oldKey, newKey, oldVal, oldVal, ChangeKind.RENAME_KEY);
            }

            case PREFIX_KEY -> {
                Optional<String> keyTextOpt = BinaryCodec.tryDecodePrintableUtf8(oldKey.bytes());
                if (keyTextOpt.isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.SKIPPED_BINARY);
                }
                if (spec.replacement().isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.UNCHANGED);
                }
                ByteArrayKey newKey = ByteArrayKey.ofUtf8(spec.replacement() + keyTextOpt.get());
                yield new PlannedChange(oldKey, newKey, oldVal, oldVal, ChangeKind.RENAME_KEY);
            }

            case SUFFIX_KEY -> {
                Optional<String> keyTextOpt = BinaryCodec.tryDecodePrintableUtf8(oldKey.bytes());
                if (keyTextOpt.isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.SKIPPED_BINARY);
                }
                if (spec.replacement().isEmpty()) {
                    yield new PlannedChange(oldKey, oldKey, oldVal, oldVal, ChangeKind.UNCHANGED);
                }
                ByteArrayKey newKey = ByteArrayKey.ofUtf8(keyTextOpt.get() + spec.replacement());
                yield new PlannedChange(oldKey, newKey, oldVal, oldVal, ChangeKind.RENAME_KEY);
            }
        };
    }

    private static List<PlannedChange> detectCollisions(WorkspaceModel workspace, List<PlannedChange> rawChanges) {
        Set<ByteArrayKey> vacatingKeys = new HashSet<>();
        Map<ByteArrayKey, Integer> destinationCounts = new HashMap<>();

        for (PlannedChange change : rawChanges) {
            if (change.kind() == ChangeKind.RENAME_KEY) {
                vacatingKeys.add(change.oldKey());
                destinationCounts.merge(change.newKey(), 1, Integer::sum);
            }
        }
        if (vacatingKeys.isEmpty()) {
            return rawChanges;
        }

        List<PlannedChange> result = new ArrayList<>(rawChanges.size());
        for (PlannedChange change : rawChanges) {
            if (change.kind() != ChangeKind.RENAME_KEY) {
                result.add(change);
                continue;
            }
            ByteArrayKey targetKey = change.newKey();
            boolean duplicateTarget = destinationCounts.getOrDefault(targetKey, 0) > 1;
            boolean existsInDbAndNotVacating = workspace.containsActiveKey(targetKey) && !vacatingKeys.contains(targetKey);
            if (duplicateTarget || existsInDbAndNotVacating) {
                result.add(new PlannedChange(
                        change.oldKey(),
                        change.newKey(),
                        change.oldValue(),
                        change.newValue(),
                        ChangeKind.COLLISION
                ));
            } else {
                result.add(change);
            }
        }
        return result;
    }

    private static Pattern compileReplacePatternIfNeeded(BulkEditSpec spec) {
        if (spec.operation() != BulkEditSpec.Operation.REPLACE_IN_VALUE
                && spec.operation() != BulkEditSpec.Operation.REPLACE_IN_KEY) {
            return null;
        }
        if (spec.findPattern().isEmpty()) {
            throw new InvalidBulkSpecException("Find pattern must not be empty");
        }
        int flags = 0;
        if (!spec.useRegex()) {
            flags |= Pattern.LITERAL;
        }
        if (!spec.caseSensitive()) {
            flags |= Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE;
        }
        if (spec.useRegex() && spec.regexDotAll()) {
            flags |= Pattern.DOTALL;
        }
        try {
            return Pattern.compile(spec.findPattern(), flags);
        } catch (PatternSyntaxException e) {
            throw new InvalidBulkSpecException("Invalid regex: " + e.getDescription(), e);
        }
    }

    private static byte[] resolveFixedSetBytes(BulkEditSpec spec) {
        if (spec.operation() != BulkEditSpec.Operation.SET_VALUE) {
            return null;
        }
        if (spec.hexInput()) {
            try {
                return BinaryCodec.fromHex(spec.replacement());
            } catch (IllegalArgumentException e) {
                throw new InvalidBulkSpecException(e.getMessage(), e);
            }
        }
        return BinaryCodec.encodeUtf8(spec.replacement());
    }

    private static String replaceText(String input, Pattern pattern, String replacement, boolean useRegex) {
        Matcher matcher = pattern.matcher(input);
        String effectiveReplacement = useRegex ? replacement : Matcher.quoteReplacement(replacement);
        try {
            return matcher.replaceAll(effectiveReplacement);
        } catch (IllegalArgumentException | IndexOutOfBoundsException e) {
            throw new InvalidBulkSpecException("Invalid replacement expression: " + e.getMessage(), e);
        }
    }

    public enum ChangeKind {
        UPDATE_VALUE,
        RENAME_KEY,
        DELETE,
        UNCHANGED,
        SKIPPED_BINARY,
        COLLISION
    }

    public record PlannedChange(
            ByteArrayKey oldKey,
            ByteArrayKey newKey,
            byte[] oldValue,
            byte[] newValue,
            ChangeKind kind
    ) {
        public PlannedChange {
            Objects.requireNonNull(oldKey, "oldKey");
            Objects.requireNonNull(kind, "kind");
            oldValue = oldValue != null ? oldValue.clone() : null;
            newValue = newValue != null ? newValue.clone() : null;
        }
    }

    public record Plan(
            List<PlannedChange> changes,
            int modifiedCount,
            int renamedCount,
            int deletedCount,
            int unchangedCount,
            int skippedBinaryCount,
            int collisionCount
    ) {
        public boolean hasCollisions() {
            return collisionCount > 0;
        }

        public int actionableCount() {
            return modifiedCount + renamedCount + deletedCount;
        }
    }

    public static final class InvalidBulkSpecException extends IllegalArgumentException {
        public InvalidBulkSpecException(String message) {
            super(message);
        }

        public InvalidBulkSpecException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
