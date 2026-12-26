import java.net.URI
import java.nio.file.Files
import java.security.MessageDigest

plugins {
    java
    application
}

group = "io.github.spechurkin.ldbeditor"
version = providers.gradleProperty("releaseVersion").getOrElse("1.0.0")

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

val gprUser = providers.gradleProperty("gpr.user")
    .orElse(providers.environmentVariable("GITHUB_ACTOR"))
    .orNull
val gprKey = providers.gradleProperty("gpr.key")
    .orElse(providers.environmentVariable("GITHUB_TOKEN"))
    .orNull

repositories {
    mavenLocal()
    if (!gprUser.isNullOrBlank() && !gprKey.isNullOrBlank()) {
        maven {
            name = "GitHubPackages"
            url = uri("https://maven.pkg.github.com/spechurkin/leveldb-lib")
            credentials {
                username = gprUser
                password = gprKey
            }
            content {
                includeGroup("io.github.spechurkin")
            }
        }
    }
    mavenCentral()
}

val multiLevelDbVersion = "1.0.0"
val javafxVersion = "25.0.5"
val osName = System.getProperty("os.name").lowercase()
val osArch = System.getProperty("os.arch").lowercase()
val isArm64 = osArch.contains("aarch64") || osArch.contains("arm64")
val isX64 = osArch == "amd64" || osArch == "x86_64" || osArch == "x64"

if (!isArm64 && !isX64) {
    throw GradleException("Unsupported architecture: $osArch (64-bit x86 or ARM required)")
}
if (osName.contains("win") && isArm64) {
    throw GradleException("JavaFX 25 has no official Windows ARM64 build. Use an x64 JDK and the Windows x64 distribution under emulation.")
}

val javafxPlatform = when {
    osName.contains("win") -> "win"
    osName.contains("mac") -> if (isArm64) "mac-aarch64" else "mac"
    osName.contains("linux") -> if (isArm64) "linux-aarch64" else "linux"
    else -> throw GradleException("Unsupported OS for JavaFX: $osName ($osArch)")
}

data class NativeAsset(val archiveName: String, val libFileName: String, val sha256: String)

val nativeAsset = when {
    osName.contains("win") -> NativeAsset(
        "multileveldb-$multiLevelDbVersion-win32-x64.zip",
        "multileveldb.dll",
        "9ebccb7b6e7598a0cd02d7db5be2583aaa697c152065839e479d58ba9d657381"
    )
    osName.contains("mac") && isArm64 -> NativeAsset(
        "multileveldb-$multiLevelDbVersion-darwin-arm64.tar.gz",
        "libmultileveldb.dylib",
        "b699b6e027e4a3e6252225b72984754501c6f32a18ab8c22d2243cdb9f2705b8"
    )
    osName.contains("mac") -> NativeAsset(
        "multileveldb-$multiLevelDbVersion-darwin-x64.tar.gz",
        "libmultileveldb.dylib",
        "889a919db51d9c071ed497188e15f435c6c53adeacc9537390a1e015a681aa28"
    )
    osName.contains("linux") && isArm64 -> NativeAsset(
        "multileveldb-$multiLevelDbVersion-linux-arm64.tar.gz",
        "libmultileveldb.so",
        "5cd6d161b6060a3d06bd018c7fed8da69906f4687faa097269115dd02dc0511c"
    )
    osName.contains("linux") -> NativeAsset(
        "multileveldb-$multiLevelDbVersion-linux-x64.tar.gz",
        "libmultileveldb.so",
        "f8f1fe79906f28e249c6340023097bb773ab437b42acc11eb6214437a0461caa"
    )
    else -> throw GradleException("Unsupported OS/arch for multileveldb native binary: $osName ($osArch)")
}

dependencies {
    implementation("io.github.spechurkin:multileveldb:$multiLevelDbVersion")

    implementation("org.openjfx:javafx-base:$javafxVersion:$javafxPlatform")
    implementation("org.openjfx:javafx-graphics:$javafxVersion:$javafxPlatform")
    implementation("org.openjfx:javafx-controls:$javafxVersion:$javafxPlatform")

    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

application {
    mainClass.set("io.github.spechurkin.ldbeditor.Launcher")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED")
}

val nativeDir = layout.buildDirectory.dir("native")
val nativeCacheDir = layout.buildDirectory.dir("native-cache")
val nativeLibFile = nativeDir.map { it.file(nativeAsset.libFileName) }

val fetchNativeLib = tasks.register("fetchNativeLib") {
    description = "Downloads and SHA-256 verifies the official multileveldb native shared library for the current platform."
    group = "build setup"
    outputs.dir(nativeDir)

    doLast {
        val targetDir = nativeDir.get().asFile
        val libOut = targetDir.resolve(nativeAsset.libFileName)
        if (libOut.exists()) {
            return@doLast
        }
        val cacheDir = nativeCacheDir.get().asFile
        cacheDir.mkdirs()
        val archiveFile = cacheDir.resolve(nativeAsset.archiveName)
        val url = "https://github.com/spechurkin/leveldb-lib/releases/download/v$multiLevelDbVersion/${nativeAsset.archiveName}"

        if (!archiveFile.exists()) {
            logger.lifecycle("Downloading multileveldb native library from $url")
            URI.create(url).toURL().openStream().use { input ->
                Files.copy(input, archiveFile.toPath())
            }
        }

        val digest = MessageDigest.getInstance("SHA-256")
        archiveFile.inputStream().use { input ->
            val buf = ByteArray(8192)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        val actualHash = digest.digest().joinToString("") { "%02x".format(it) }
        if (!actualHash.equals(nativeAsset.sha256, ignoreCase = true)) {
            archiveFile.delete()
            throw GradleException("SHA-256 mismatch for ${nativeAsset.archiveName}: expected ${nativeAsset.sha256}, got $actualHash")
        }

        val extractDir = cacheDir.resolve("extracted")
        extractDir.deleteRecursively()
        val tree = if (nativeAsset.archiveName.endsWith(".zip")) zipTree(archiveFile) else tarTree(resources.gzip(archiveFile))
        copy {
            from(tree)
            into(extractDir)
        }

        val foundLib = extractDir.walkTopDown().firstOrNull { it.isFile && it.name == nativeAsset.libFileName }
            ?: throw GradleException("Could not locate ${nativeAsset.libFileName} inside ${nativeAsset.archiveName}")

        targetDir.mkdirs()
        foundLib.copyTo(libOut, overwrite = true)

        val licensesOut = targetDir.resolve("licenses")
        licensesOut.mkdirs()
        extractDir.walkTopDown()
            .filter { it.isFile && it.name.startsWith("LICENSE") }
            .forEach { it.copyTo(licensesOut.resolve(it.name), overwrite = true) }
    }
}

distributions {
    main {
        contents {
            from(fetchNativeLib) {
                into("native")
            }
        }
    }
}

val appName = "LDB Editor"
val appVendor = "Svyat"
val appDescription = "Desktop LevelDB database explorer and editor"
val macPackageIdentifier = "io.github.spechurkin.ldbeditor"
val winUpgradeUuid = "a6e39b1e-5a8b-4a7d-9f31-42c2a1b4e8d1"
val isWindows = osName.contains("win")
val isMac = osName.contains("mac")
val isLinux = osName.contains("linux")
val jpackageType = providers.gradleProperty("jpackageType")
val jpackageInputDir = layout.buildDirectory.dir("jpackage-input")
val jpackageOutputDir = layout.buildDirectory.dir("dist")
val jdk25Launcher = javaToolchains.launcherFor {
    languageVersion.set(JavaLanguageVersion.of(25))
}

fun jpackageExecutable(): String {
    val exeName = if (isWindows) "jpackage.exe" else "jpackage"
    return jdk25Launcher.get().metadata.installationPath.file("bin/$exeName").asFile.absolutePath
}

fun clearReadOnlyAndDelete(target: java.io.File) {
    if (!target.exists()) return
    target.walkBottomUp().forEach { it.setWritable(true) }
    if (!target.deleteRecursively()) {
        throw GradleException("Failed to delete $target")
    }
}

val prepareJpackageInput = tasks.register<Sync>("prepareJpackageInput") {
    dependsOn(tasks.jar, fetchNativeLib)
    into(jpackageInputDir)
    from(tasks.jar)
    from(configurations.runtimeClasspath)
    from(nativeDir) {
        into("native")
    }
}

val packageAppImage = tasks.register<Exec>("packageAppImage") {
    dependsOn(prepareJpackageInput)
    val inputDir = jpackageInputDir
    val outputDir = jpackageOutputDir
    val mainJarName = tasks.jar.flatMap { it.archiveFileName }
    val appVersion = project.version.toString()
    val mainClassName = application.mainClass

    doFirst {
        val distDir = outputDir.get().asFile
        distDir.mkdirs()
        clearReadOnlyAndDelete(distDir.resolve(appName))

        executable = jpackageExecutable()
        val argsList = mutableListOf(
            "--type", "app-image",
            "--name", appName,
            "--app-version", appVersion,
            "--vendor", appVendor,
            "--description", appDescription,
            "--input", inputDir.get().asFile.absolutePath,
            "--dest", distDir.absolutePath,
            "--main-jar", mainJarName.get(),
            "--main-class", mainClassName.get(),
            "--java-options", "-Dfile.encoding=UTF-8",
            "--java-options", "--enable-native-access=ALL-UNNAMED"
        )
        if (isMac) {
            argsList.addAll(listOf("--mac-package-identifier", macPackageIdentifier))
        }
        args = argsList
    }
    doLast {
        if (isWindows) {
            val exe = outputDir.get().asFile.resolve(appName).resolve("$appName.exe")
            if (exe.exists()) exe.setWritable(true)
        }
    }
}

val packageWindowsZip = tasks.register<Zip>("packageWindowsZip") {
    dependsOn(packageAppImage)
    archiveBaseName.set(appName)
    archiveVersion.set(project.version.toString())
    archiveClassifier.set("windows")
    destinationDirectory.set(jpackageOutputDir)
    from(jpackageOutputDir.map { it.dir(appName) }) {
        into(appName)
    }
}

val packageWindowsInstaller = tasks.register<Exec>("packageWindowsInstaller") {
    dependsOn(packageAppImage)
    mustRunAfter(packageWindowsZip)
    val outputDir = jpackageOutputDir
    val appVersion = project.version.toString()

    doFirst {
        val distDir = outputDir.get().asFile
        distDir.listFiles { f -> f.isFile && f.extension.equals("exe", ignoreCase = true) }
            ?.forEach { clearReadOnlyAndDelete(it) }

        executable = jpackageExecutable()
        args = listOf(
            "--type", "exe",
            "--app-image", distDir.resolve(appName).absolutePath,
            "--name", appName,
            "--app-version", appVersion,
            "--vendor", appVendor,
            "--description", appDescription,
            "--dest", distDir.absolutePath,
            "--win-per-user-install",
            "--win-dir-chooser",
            "--win-menu",
            "--win-menu-group", appName,
            "--win-shortcut",
            "--win-upgrade-uuid", winUpgradeUuid
        )
    }
}

val packagePlatformBundle = tasks.register<Exec>("packagePlatformBundle") {
    dependsOn(prepareJpackageInput)
    val inputDir = jpackageInputDir
    val outputDir = jpackageOutputDir
    val mainJarName = tasks.jar.flatMap { it.archiveFileName }
    val appVersion = project.version.toString()
    val mainClassName = application.mainClass
    val requestedType = jpackageType
    val pkgName = project.name
    val archSuffix = if (isArm64) "arm64" else "x64"

    doFirst {
        val distDir = outputDir.get().asFile
        clearReadOnlyAndDelete(distDir)
        distDir.mkdirs()

        val type = when {
            isLinux -> requestedType.getOrElse("deb")
            isMac -> "dmg"
            else -> throw GradleException("packagePlatformBundle is only used on Linux and macOS")
        }
        val effectiveName = if (isLinux) pkgName else appName

        executable = jpackageExecutable()
        val argsList = mutableListOf(
            "--type", type,
            "--name", effectiveName,
            "--app-version", appVersion,
            "--vendor", appVendor,
            "--description", appDescription,
            "--input", inputDir.get().asFile.absolutePath,
            "--dest", distDir.absolutePath,
            "--main-jar", mainJarName.get(),
            "--main-class", mainClassName.get(),
            "--java-options", "-Dfile.encoding=UTF-8",
            "--java-options", "--enable-native-access=ALL-UNNAMED"
        )
        if (isLinux) {
            argsList.addAll(
                listOf(
                    "--linux-menu-group", "Development;Utility;",
                    "--linux-shortcut"
                )
            )
        } else if (isMac) {
            argsList.addAll(listOf("--mac-package-identifier", macPackageIdentifier))
        }
        args = argsList
    }
    doLast {
        if (isMac) {
            val distDir = outputDir.get().asFile
            val defaultDmg = distDir.resolve("$appName-$appVersion.dmg")
            val archDmg = distDir.resolve("$appName-$appVersion-macos-$archSuffix.dmg")
            if (defaultDmg.exists()) {
                if (archDmg.exists()) archDmg.delete()
                if (!defaultDmg.renameTo(archDmg)) {
                    throw GradleException("Failed to rename $defaultDmg to $archDmg")
                }
            }
        }
    }
}

tasks.register("packageNative") {
    description = "Builds native jpackage bundles/installers for the current platform."
    group = "distribution"
    when {
        isWindows -> dependsOn(packageWindowsZip, packageWindowsInstaller)
        isLinux || isMac -> dependsOn(packagePlatformBundle)
        else -> throw GradleException("Unsupported OS for native packaging: $osName")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(25)
}

fun configureNativeLibForJavaExec(spec: JavaForkOptions) {
    val explicitProp = System.getProperty("multileveldb.library")
    val explicitEnv = System.getenv("MULTILEVELDB_LIBRARY")
    when {
        !explicitProp.isNullOrBlank() -> spec.systemProperty("multileveldb.library", explicitProp)
        explicitEnv.isNullOrBlank() -> spec.systemProperty("multileveldb.library", nativeLibFile.get().asFile.absolutePath)
    }
}

tasks.named<JavaExec>("run") {
    dependsOn(fetchNativeLib)
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    doFirst {
        configureNativeLibForJavaExec(this@named)
    }
}

tasks.test {
    dependsOn(fetchNativeLib)
    useJUnitPlatform()
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    doFirst {
        configureNativeLibForJavaExec(this@test)
    }
}
