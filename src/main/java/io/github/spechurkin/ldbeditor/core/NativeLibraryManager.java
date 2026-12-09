package io.github.spechurkin.ldbeditor.core;

import com.sun.jna.Native;
import com.sun.jna.NativeLibrary;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.CodeSource;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.prefs.Preferences;

/**
 * Resolves, probes, and persists the native multileveldb shared library path before
 * {@code io.multileveldb.internal.NativeApi} triggers static class initialization.
 */
public final class NativeLibraryManager {
    public static final String SYS_PROP = "multileveldb.library";
    public static final String ENV_VAR = "MULTILEVELDB_LIBRARY";
    private static final String PREF_KEY = "native.library.path";

    private static final Preferences PREFS = Preferences.userNodeForPackage(NativeLibraryManager.class);
    private static final AtomicBoolean NATIVE_API_BOUND = new AtomicBoolean(false);

    private NativeLibraryManager() {
    }

    public enum Source {
        SYSTEM_PROPERTY,
        ENVIRONMENT,
        SAVED_PREFERENCE,
        BUNDLED,
        SYSTEM_SEARCH_PATH
    }

    public record Resolution(String target, Source source) {
    }

    public record ProbeResult(boolean success, Resolution resolution, String detail) {
    }

    /**
     * Applies any persisted or bundled library path to {@code multileveldb.library} if neither the system property
     * nor environment variable was supplied externally. Call during startup before touching {@code Database}.
     */
    public static void applySavedPreferenceIfUnset() {
        String prop = normalize(System.getProperty(SYS_PROP));
        if (prop != null) return;
        String env = normalize(System.getenv(ENV_VAR));
        if (env != null) return;
        String saved = getSavedPath().orElse(null);
        if (saved != null) {
            System.setProperty(SYS_PROP, saved);
            return;
        }
        findBundledLibrary().ifPresent(path -> System.setProperty(SYS_PROP, path.toString()));
    }

    public static Optional<String> getSavedPath() {
        return Optional.ofNullable(normalize(PREFS.get(PREF_KEY, null)));
    }

    /**
     * Persists a user-chosen library path (or clears it when blank). Updates {@code multileveldb.library}
     * immediately when the native API has not yet bound in this JVM process.
     *
     * @return true if a restart is needed because the native API was already bound earlier in this session
     */
    public static boolean savePath(String pathOrNull) {
        String clean = normalize(pathOrNull);
        if (clean == null) {
            PREFS.remove(PREF_KEY);
            if (!NATIVE_API_BOUND.get()) {
                Optional<Path> bundled = findBundledLibrary();
                if (bundled.isPresent()) {
                    System.setProperty(SYS_PROP, bundled.get().toString());
                } else {
                    System.clearProperty(SYS_PROP);
                }
            }
        } else {
            PREFS.put(PREF_KEY, clean);
            if (!NATIVE_API_BOUND.get()) {
                System.setProperty(SYS_PROP, clean);
            }
        }
        return NATIVE_API_BOUND.get();
    }

    public static Resolution currentResolution() {
        String prop = normalize(System.getProperty(SYS_PROP));
        String saved = getSavedPath().orElse(null);
        Path bundled = findBundledLibrary().orElse(null);
        if (prop != null) {
            if (saved != null && saved.equals(prop)) {
                return new Resolution(prop, Source.SAVED_PREFERENCE);
            }
            if (bundled != null && bundled.toString().equals(prop)) {
                return new Resolution(prop, Source.BUNDLED);
            }
            return new Resolution(prop, Source.SYSTEM_PROPERTY);
        }
        String env = normalize(System.getenv(ENV_VAR));
        if (env != null) {
            return new Resolution(env, Source.ENVIRONMENT);
        }
        if (saved != null) {
            return new Resolution(saved, Source.SAVED_PREFERENCE);
        }
        if (bundled != null) {
            return new Resolution(bundled.toString(), Source.BUNDLED);
        }
        return new Resolution("multileveldb", Source.SYSTEM_SEARCH_PATH);
    }

    public static Optional<Path> findBundledLibrary() {
        String libName = platformLibraryFileName();
        Path codeDir = locateCodeDirectory();
        if (codeDir != null) {
            Path distSibling = codeDir.getParent() != null
                    ? codeDir.getParent().resolve("native").resolve(libName)
                    : null;
            if (distSibling != null && Files.isRegularFile(distSibling)) {
                return Optional.of(distSibling.toAbsolutePath().normalize());
            }
            Path localNative = codeDir.resolve("native").resolve(libName);
            if (Files.isRegularFile(localNative)) {
                return Optional.of(localNative.toAbsolutePath().normalize());
            }
        }
        Path cwdBundled = Path.of("native", libName);
        if (Files.isRegularFile(cwdBundled)) {
            return Optional.of(cwdBundled.toAbsolutePath().normalize());
        }
        Path buildBundled = Path.of("build", "native", libName);
        if (Files.isRegularFile(buildBundled)) {
            return Optional.of(buildBundled.toAbsolutePath().normalize());
        }
        return Optional.empty();
    }

    public static boolean isNativeApiBound() {
        return NATIVE_API_BOUND.get();
    }

    public static void markNativeApiBound() {
        NATIVE_API_BOUND.set(true);
    }

    /**
     * Probes a candidate library target without touching {@code io.multileveldb.Database} so failed probes
     * never poison {@code NativeApi.<clinit>}.
     */
    public static ProbeResult probe(String candidatePath) {
        String clean = normalize(candidatePath);
        Resolution res = clean == null
                ? new Resolution("multileveldb", Source.SYSTEM_SEARCH_PATH)
                : new Resolution(clean, Source.SAVED_PREFERENCE);
        return probeResolution(res);
    }

    public static ProbeResult probeCurrent() {
        return probeResolution(currentResolution());
    }

    private static ProbeResult probeResolution(Resolution resolution) {
        if (Native.POINTER_SIZE != 8) {
            return new ProbeResult(false, resolution, "64-bit JVM required");
        }
        if (resolution.source() != Source.SYSTEM_SEARCH_PATH) {
            Path p = Path.of(resolution.target());
            if (!Files.exists(p)) {
                return new ProbeResult(false, resolution, "File not found: " + resolution.target());
            }
            if (Files.isDirectory(p)) {
                return new ProbeResult(false, resolution, "Path is a directory, expected shared library file: " + resolution.target());
            }
        }
        try {
            NativeLibrary lib = NativeLibrary.getInstance(resolution.target());
            var abiFn = lib.getFunction("ml_abi_version");
            int abi = abiFn.invokeInt(new Object[0]);
            int major = abi >>> 16;
            if (major != 1) {
                return new ProbeResult(false, resolution, "Incompatible native library ABI version: " + major);
            }
            return new ProbeResult(true, resolution, lib.getFile() != null ? lib.getFile().getAbsolutePath() : resolution.target());
        } catch (Throwable t) {
            String msg = t.getMessage() != null ? t.getMessage() : t.getClass().getSimpleName();
            return new ProbeResult(false, resolution, msg);
        }
    }

    private static String platformLibraryFileName() {
        String os = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);
        if (os.contains("win")) return "multileveldb.dll";
        if (os.contains("mac")) return "libmultileveldb.dylib";
        return "libmultileveldb.so";
    }

    private static Path locateCodeDirectory() {
        try {
            CodeSource cs = NativeLibraryManager.class.getProtectionDomain().getCodeSource();
            if (cs == null || cs.getLocation() == null) return null;
            Path p = Path.of(cs.getLocation().toURI());
            return Files.isDirectory(p) ? p : p.getParent();
        } catch (URISyntaxException | IllegalArgumentException | SecurityException e) {
            return null;
        }
    }

    private static String normalize(String value) {
        if (value == null) return null;
        String trimmed = value.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
