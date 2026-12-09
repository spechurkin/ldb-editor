package io.github.spechurkin.ldbeditor.core;

import java.util.*;

/**
 * In-memory working view over a LevelDB snapshot with staged edits, individual/global revert,
 * and atomic {@link DbSession#applyBatch(List, boolean)} persistence.
 */
public final class WorkspaceModel {
    private final NavigableMap<ByteArrayKey, byte[]> baseline = new TreeMap<>();
    private final Map<ByteArrayKey, StagedChange> staged = new LinkedHashMap<>();

    public void load(List<DbEntry> entries) {
        Objects.requireNonNull(entries, "entries");
        baseline.clear();
        staged.clear();
        for (DbEntry entry : entries) {
            baseline.put(entry.key(), entry.value());
        }
    }

    public void clear() {
        baseline.clear();
        staged.clear();
    }

    public int totalActiveCount() {
        int count = baseline.size();
        for (Map.Entry<ByteArrayKey, StagedChange> e : staged.entrySet()) {
            boolean inBaseline = baseline.containsKey(e.getKey());
            if (e.getValue() instanceof StagedChange.Put && !inBaseline) {
                count++;
            } else if (e.getValue() instanceof StagedChange.Delete && inBaseline) {
                count--;
            }
        }
        return count;
    }

    public int dirtyCount() {
        return staged.size();
    }

    public boolean hasUnsavedChanges() {
        return !staged.isEmpty();
    }

    public boolean containsActiveKey(ByteArrayKey key) {
        StagedChange change = staged.get(key);
        if (change instanceof StagedChange.Put) return true;
        if (change instanceof StagedChange.Delete) return false;
        return baseline.containsKey(key);
    }

    public Optional<EntryView> get(ByteArrayKey key) {
        Objects.requireNonNull(key, "key");
        byte[] orig = baseline.get(key);
        StagedChange change = staged.get(key);
        if (change == null) {
            return orig == null ? Optional.empty() : Optional.of(new EntryView(key, orig, orig, EntryStatus.UNCHANGED));
        }
        if (change instanceof StagedChange.Put(byte[] value)) {
            EntryStatus status = orig == null ? EntryStatus.ADDED : EntryStatus.MODIFIED;
            return Optional.of(new EntryView(key, value, orig, status));
        }
        return orig == null ? Optional.empty() : Optional.of(new EntryView(key, null, orig, EntryStatus.DELETED));
    }

    public List<EntryView> entries(boolean includeDeleted) {
        TreeSet<ByteArrayKey> allKeys = new TreeSet<>(baseline.keySet());
        allKeys.addAll(staged.keySet());
        List<EntryView> result = new ArrayList<>(allKeys.size());
        for (ByteArrayKey key : allKeys) {
            Optional<EntryView> viewOpt = get(key);
            if (viewOpt.isEmpty()) continue;
            EntryView view = viewOpt.get();
            if (!includeDeleted && view.status() == EntryStatus.DELETED) {
                continue;
            }
            result.add(view);
        }
        return Collections.unmodifiableList(result);
    }

    public void put(ByteArrayKey key, byte[] value) {
        Objects.requireNonNull(key, "key");
        Objects.requireNonNull(value, "value");
        byte[] copy = value.clone();
        byte[] orig = baseline.get(key);
        if (orig != null && Arrays.equals(orig, copy)) {
            staged.remove(key);
        } else {
            staged.put(key, new StagedChange.Put(copy));
        }
    }

    public void delete(ByteArrayKey key) {
        Objects.requireNonNull(key, "key");
        if (baseline.containsKey(key)) {
            staged.put(key, new StagedChange.Delete());
        } else {
            staged.remove(key);
        }
    }

    public void rename(ByteArrayKey oldKey, ByteArrayKey newKey, byte[] newValue) {
        Objects.requireNonNull(oldKey, "oldKey");
        Objects.requireNonNull(newKey, "newKey");
        Objects.requireNonNull(newValue, "newValue");
        if (oldKey.equals(newKey)) {
            put(newKey, newValue);
            return;
        }
        delete(oldKey);
        put(newKey, newValue);
    }

    public void revert(ByteArrayKey key) {
        Objects.requireNonNull(key, "key");
        staged.remove(key);
    }

    public void revertAll() {
        staged.clear();
    }

    public List<DbSession.Mutation> pendingMutations() {
        if (staged.isEmpty()) {
            return List.of();
        }
        List<DbSession.Mutation> mutations = new ArrayList<>(staged.size());
        for (Map.Entry<ByteArrayKey, StagedChange> entry : staged.entrySet()) {
            ByteArrayKey key = entry.getKey();
            StagedChange change = entry.getValue();
            if (change instanceof StagedChange.Put(byte[] value)) {
                mutations.add(new DbSession.Mutation.Put(key, value));
            } else {
                mutations.add(new DbSession.Mutation.Delete(key));
            }
        }
        return Collections.unmodifiableList(mutations);
    }

    /**
     * Atomically writes all staged mutations to {@code session} and advances the baseline only on success.
     */
    public int commit(DbSession session, boolean sync) {
        Objects.requireNonNull(session, "session");
        List<DbSession.Mutation> mutations = pendingMutations();
        if (mutations.isEmpty()) {
            return 0;
        }
        session.applyBatch(mutations, sync);
        for (DbSession.Mutation mutation : mutations) {
            switch (mutation) {
                case DbSession.Mutation.Put put -> baseline.put(put.key(), put.value());
                case DbSession.Mutation.Delete del -> baseline.remove(del.key());
            }
        }
        staged.clear();
        return mutations.size();
    }

    public enum EntryStatus {
        UNCHANGED,
        ADDED,
        MODIFIED,
        DELETED
    }

    private sealed interface StagedChange permits StagedChange.Put, StagedChange.Delete {
        record Put(byte[] value) implements StagedChange {
        }

        record Delete() implements StagedChange {
        }
    }

    public record EntryView(
            ByteArrayKey key,
            byte[] value,
            byte[] originalValue,
            EntryStatus status
    ) {
        public EntryView {
            Objects.requireNonNull(key, "key");
            Objects.requireNonNull(status, "status");
            value = value != null ? value.clone() : null;
            originalValue = originalValue != null ? originalValue.clone() : null;
        }

        /**
         * Effective bytes for inspection/filtering: current value when active, or original value when staged for deletion.
         */
        public byte[] displayValue() {
            return value != null ? value.clone() : (originalValue != null ? originalValue.clone() : new byte[0]);
        }

        public int displaySize() {
            return value != null ? value.length : (originalValue != null ? originalValue.length : 0);
        }
    }
}
