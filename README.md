# LDB Editor

## Release downloads

Release `v1.1.1a` provides ZIP distributions for Windows x64, Linux x64 and ARM64, and macOS x64 and ARM64. Each archive contains the application, its dependencies, and the platform's native LevelDB library. A 64-bit Java 25 runtime for the same architecture must be installed separately. Extract the archive and run `bin/ldb-editor.bat` on Windows or `bin/ldb-editor` on Linux and macOS. On Windows ARM64, use the Windows x64 archive with an x64 Java 25 runtime under Windows emulation: the official JavaFX 25 artifacts do not provide Windows ARM64 binaries.

The tag-triggered GitHub Actions workflow runs tests and builds each distribution on its target platform, then publishes the archives and SHA-256 checksums. The repository must have access to the `multileveldb` GitHub package; when its default `GITHUB_TOKEN` lacks access, configure a `GPR_TOKEN` Actions secret with permission to read the package. Runner availability depends on the repository's GitHub plan.

Desktop LevelDB editor built with Java 25, JavaFX 25, and `io.github.spechurkin:multileveldb:1.0.0`.

## Features

- **Database lifecycle**: Open existing LevelDB directories, create new databases (`SNAPPY` or `NONE` compression),
  reload from disk, and close safely with unsaved-change prompts.
- **Binary-safe editing & atomic writes**: Inspect and edit keys and values in UTF-8 or Hex mode, rename keys,
  add/duplicate/delete entries, revert individual or all staged edits, and commit atomically via `Batch` (regular or
  synchronous `WriteOptions.sync(true)`).
- **Search & filtering**: Filter by Key, Value, or Key & Value using `Contains`, `Prefix`, `Exact`, `Regex`
  (case-sensitive / `DOTALL`), or `Hex` byte sequence, plus match inversion and live syntax validation.
- **Bulk editing on filtered/selected entries**:
    - Replace in value / key (literal or Regex with `$1`/`$2` capture groups)
    - Set value (UTF-8 or Hex), prepend/append prefix/suffix to key or value, or bulk delete
    - Live dry-run preview table with key collision detection and binary-entry protection
    - Stage changes for review or write directly to LevelDB in an atomic batch
- **Localization**: Runtime Russian (`ru`) and English (`en`) UI via `ResourceBundle`.

## Prerequisites & Dependency Resolution

- JDK 25 (64-bit)
- `io.github.spechurkin:multileveldb:1.0.0` resolved from:
    - **GitHub Packages** (`https://maven.pkg.github.com/spechurkin/leveldb-lib`) when `gpr.user`/`gpr.key` Gradle
      properties or `GITHUB_ACTOR`/`GITHUB_TOKEN` env vars are set
    - **Local Maven repository** (`~/.m2`) as fallback

Example `~/.gradle/gradle.properties` for GitHub Packages:

```properties
gpr.user=YOUR_GITHUB_USERNAME
gpr.key=YOUR_GITHUB_TOKEN_WITH_READ_PACKAGES
```

## Native Library (`multileveldb`)

`build.gradle.kts` automatically downloads and SHA-256-verifies the official `v1.0.0` native archive for your
OS/architecture (`win32-x64`, `win32-arm64`, `linux-x64`, `linux-arm64`, `darwin-x64`, `darwin-arm64`)
from [GitHub Releases](https://github.com/spechurkin/leveldb-lib/releases/tag/v1.0.0) via the `fetchNativeLib` task,
wires it into `run` and `test`, and bundles it (with BSD notices) into `installDist` under `native/`.

Lookup priority at runtime:

1. JVM property `-Dmultileveldb.library=<path>`
2. Environment variable `MULTILEVELDB_LIBRARY`
3. In-app saved setting (**Settings -> Native Library (multileveldb)...**)
4. Bundled distribution library (`native/multileveldb.dll` / `libmultileveldb.so` / `libmultileveldb.dylib`)
5. System `PATH` / JNA search path

## Build & Run

```powershell
# Run all tests (including real LevelDB integration tests)
.\gradlew.bat test

# Launch the application
.\gradlew.bat run

# Build standalone distribution with bundled native library under build\install\ldb-editor
.\gradlew.bat installDist
```
