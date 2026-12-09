# LDB Editor

LDB Editor is a desktop app for exploring and editing LevelDB databases. It gives you a table to work with, a way to inspect binary keys and values, and a chance to review changes before writing them to disk.

It's built with Java 25, JavaFX 25, and [multileveldb](https://github.com/spechurkin/leveldb-lib).

## Getting started

Download a ZIP from [Releases](https://github.com/spechurkin/ldb-editor/releases), extract it, and run:

- Windows: `bin/ldb-editor.bat`
- Linux or macOS: `bin/ldb-editor`

You'll need a 64-bit Java 25 runtime matching the archive's architecture. The archive includes the application, its dependencies, and the native LevelDB library; Java is installed separately.

There are builds for Windows x64, Linux x64 and ARM64, and macOS x64 and ARM64. On Windows ARM64, use the x64 archive and an x64 Java 25 runtime under emulation: JavaFX 25 does not provide official Windows ARM64 binaries.

## What you can do

- Open an existing database or create one with SNAPPY or no compression. Reload it from disk when needed.
- View and edit keys and values as UTF-8 text or hex bytes. Add, duplicate, rename, and delete entries, then review or revert staged changes before saving. Writes are committed as an atomic batch, with an optional synchronous write.
- Search keys, values, or both using contains, prefix, exact, regular expression, or hex-byte matching. You can invert matches and adjust regex case sensitivity and DOTALL mode.
- Edit selected or filtered entries in bulk: replace text (including regex capture groups), set values, add prefixes or suffixes, or delete entries. Preview the results and key collisions before staging changes or writing them directly as an atomic batch. The preview also protects binary entries from unsuitable text operations.
- Switch between English and Russian in the app.

## Building from source

You'll need a 64-bit JDK 25. Gradle looks for `io.github.spechurkin:multileveldb:1.0.0` in your local Maven repository first. It can also use GitHub Packages if you provide credentials, for example in `~/.gradle/gradle.properties`:

```properties
gpr.user=YOUR_GITHUB_USERNAME
gpr.key=YOUR_GITHUB_TOKEN_WITH_READ_PACKAGES
```

Alternatively, set `GITHUB_ACTOR` and `GITHUB_TOKEN` environment variables. Gradle also checks Maven Central.

On Windows, run:

```powershell
# Run the tests, including LevelDB integration tests
.\gradlew.bat test

# Start the app
.\gradlew.bat run

# Create a distribution in build\install\ldb-editor
.\gradlew.bat installDist
```

On Linux and macOS, use `./gradlew` with the same tasks.

## Native library

For `run`, `test`, and distributions, Gradle downloads the native library for your platform from the [multileveldb v1.0.0 release](https://github.com/spechurkin/leveldb-lib/releases/tag/v1.0.0), verifies the archive's SHA-256 checksum, and places the library in `build/native`. Distributions include it in their `native/` directory, along with license notices.

At startup, the app looks for the library in this order:

1. The `multileveldb.library` JVM property.
2. The `MULTILEVELDB_LIBRARY` environment variable.
3. The path saved under **Settings → Native Library (multileveldb)...**.
4. The bundled library.
5. The system library search path.

When running through Gradle, `run` and `test` use the downloaded library by default unless a JVM property or environment variable specifies another path.

## Releases

Pushing a version tag such as `v1.1.1a` starts the release workflow. It builds the Java binding from the `leveldb-lib` v1.0.0 source, runs the tests and builds each distribution on its target platform, then publishes the ZIP files and SHA-256 checksums. Runner availability depends on the repository's GitHub plan.