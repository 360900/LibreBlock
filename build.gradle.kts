/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

import de.bixilon.kutil.array.ByteArrayUtil.toHex
import de.bixilon.kutil.base64.Base64Util.fromBase64
import de.bixilon.kutil.base64.Base64Util.toBase64
import de.bixilon.kutil.exception.ExceptionUtil.ignoreAll
import de.bixilon.kutil.hash.HashUtil
import de.bixilon.kutil.os.Architectures
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import de.bixilon.kutil.primitive.BooleanUtil.toBoolean
import de.bixilon.kutil.stream.InputStreamUtil.copy
import de.bixilon.kutil.stream.InputStreamUtil.readAsString
import de.bixilon.kutil.string.WhitespaceUtil.removeMultipleWhitespaces
import de.bixilon.kutil.string.WhitespaceUtil.trimWhitespaces
import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.artifacts.component.ProjectComponentIdentifier
import org.gradle.api.tasks.testing.logging.TestExceptionFormat
import org.gradle.api.tasks.testing.logging.TestLogEvent
import org.gradle.jvm.tasks.Jar
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import java.io.FileInputStream
import java.io.FileNotFoundException
import java.io.IOException
import java.lang.management.ManagementFactory
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpRequest.BodyPublishers
import java.net.http.HttpResponse
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.stream.Collectors
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream


plugins {
    kotlin("jvm") version "2.4.0"
    `jvm-test-suite`
    application
    id("com.github.ben-manes.versions") version "0.54.0"
}

fun getProperty(name: String): String {
    val value = property(name) ?: throw NullPointerException("Can not find $name property")
    return value.toString()
}

val MAX_TEST_FORKS = 2
val JAVA_VERSION = 25 // the parity tests run 26.4's server and data generator on it too

group = "org.libreblock"
version = "0.1-pre"
var stable = false

val lwjglVersion = getProperty("lwjgl.version")
val nettyVersion = getProperty("netty.version")
val jacksonVersion = getProperty("jackson.version")
val kutilVersion = getProperty("kutil.version")

val updates = findProperty("libreblock.updates")?.toBoolean() ?: false

val os = findProperty("platform")?.let { OSTypes[it] } ?: PlatformInfo.OS
val architecture = findProperty("architecture")?.let { Architectures[it] } ?: PlatformInfo.ARCHITECTURE

logger.info("Building for ${os.name.lowercase()}, ${architecture.name.lowercase()}")

repositories {
    mavenCentral()
    maven("https://repo.viaversion.com") { content { includeGroup("com.viaversion") } }
}

buildscript {
    dependencies {
        classpath("de.bixilon:kutil:1.31")
    }
}

enum class Rendering {
    OPENGL,
    ;
}

val renderings = findProperty("rendering")?.let { it.toString().split(",", ";").map { Rendering.valueOf(it.lowercase()) }.toSet() } ?: Rendering.values().toSet()
logger.info("Render system backends: $renderings")

var lwjglNatives = ""
var zstdNatives = ""

when (os) {
    OSTypes.LINUX -> {
        lwjglNatives += "linux"
        zstdNatives += "linux"

        when (architecture) {
            Architectures.AMD64 -> {
                zstdNatives += "_amd64"
            }

            Architectures.AARCH64, Architectures.ARM -> {
                lwjglNatives += "-arm64"
                zstdNatives += "_aarch64"
            }

            else -> throw IllegalArgumentException("Can not determinate linux natives on $architecture")
        }
    }

    OSTypes.MAC -> {
        lwjglNatives += "macos"
        zstdNatives += "darwin"

        when (architecture) {
            Architectures.AMD64, Architectures.X86 -> {
                zstdNatives += "_x86_64"
            }

            Architectures.AARCH64, Architectures.ARM -> {
                lwjglNatives += "-arm64"
                zstdNatives += "_aarch64"
            }

            else -> throw IllegalArgumentException("Can not determinate macos natives on $architecture")
        }
    }

    OSTypes.WINDOWS -> {
        lwjglNatives += "windows"
        zstdNatives += "win"

        when (architecture) {
            Architectures.AMD64 -> {
                zstdNatives += "_amd64"
            }

            Architectures.X86 -> {
                lwjglNatives += "-x86"
                zstdNatives += "_x86"
            }

            Architectures.AARCH64, Architectures.ARM -> {
                lwjglNatives += "-arm64"
                zstdNatives += "_aarch64"
            }

            else -> throw IllegalArgumentException("Can not determinate windows natives on $architecture")
        }
    }

    else -> {
        throw IllegalArgumentException("Can not determinate natives for $os on $architecture")
    }
}

// JLine and JNA ship the natives of all platforms in one jar, packages take only those of their target
val targetNatives = run {
    val (jline, jna) = when (os) {
        OSTypes.LINUX -> "Linux" to "linux"
        OSTypes.MAC -> "Mac" to "darwin"
        OSTypes.WINDOWS -> "Windows" to "win32"
        else -> throw IllegalArgumentException("Can not determinate natives for $os")
    }
    val (jlineArchitecture, jnaArchitecture) = when (architecture) {
        Architectures.AMD64 -> "x86_64" to "x86-64"
        Architectures.X86 -> "x86" to "x86"
        Architectures.AARCH64 -> "arm64" to "aarch64"
        Architectures.ARM -> "arm" to "arm"
        else -> throw IllegalArgumentException("Can not determinate natives for $architecture")
    }
    listOf("org/jline/nativ/$jline/$jlineArchitecture/", "com/sun/jna/$jna-$jnaArchitecture/")
}
val bundledNative = Regex("""(?:org/jline/nativ|com/sun/jna)/.+\.(?:so|dll|jnilib|a)""")

fun foreignNative(path: String) = bundledNative.matches(path) && targetNatives.none(path::startsWith)

fun stripForeignNatives(distribution: File) {
    for (jar in distribution.resolve("lib").listFiles { file -> file.extension == "jar" }.orEmpty()) {
        if (ZipFile(jar).use { zip -> zip.entries().asSequence().none { foreignNative(it.name) } }) continue
        val bytes = jar.readBytes()
        ZipOutputStream(jar.outputStream().buffered()).use { output -> // the file keeps its permissions
            val input = ZipInputStream(bytes.inputStream())
            for (entry in generateSequence { input.nextEntry }) {
                if (foreignNative(entry.name)) continue
                output.putNextEntry(ZipEntry(entry.name).apply { time = entry.time })
                input.copyTo(output)
                output.closeEntry()
            }
        }
    }
}


/**
 * How many test JVMs run at once: each has two processors and [memory] GiB, beside the 5 that Gradle, the compiler and the system take. So there is one where memory is short, on a machine or in a container with 8 GB for example.
 * `-Plibreblock.testForks=N` sets another number.
 */
fun testForks(memory: Double): Int {
    findProperty("libreblock.testForks")?.let { return it.toString().toInt().coerceAtLeast(1) }
    val total = (ManagementFactory.getOperatingSystemMXBean() as com.sun.management.OperatingSystemMXBean).totalMemorySize / (1L shl 30).toDouble() // a container's limit counts
    return minOf(MAX_TEST_FORKS, Runtime.getRuntime().availableProcessors() / 2, ((total - 5.0) / memory).toInt()).coerceAtLeast(1)
}

testing {
    suites {
        named<JvmTestSuite>("test") {
            useJUnitJupiter("5.14.4")

            dependencies {
                implementation(project())
                implementation("de.bixilon:kutil:$kutilVersion")
                implementation("org.jetbrains.kotlin:kotlin-test:2.4.0")
                implementation("com.github.ajalt.clikt:clikt:5.1.0")
                implementation("org.lwjgl:lwjgl-shaderc:$lwjglVersion")
            }

            targets {
                all {
                    testTask.configure {
                        environment("ALSOFT_DRIVERS", "null") // tests never make sound
                        environment("LIBGL_ALWAYS_SOFTWARE", "true") // nor use the graphics card
                        maxParallelForks = testForks(1.5)
                        filter {
                            isFailOnNoMatchingTests = true
                        }
                        testLogging {
                            exceptionFormat = TestExceptionFormat.FULL
                            showExceptions = true
                            showStandardStreams = true
                            events(
                                TestLogEvent.PASSED,
                                TestLogEvent.FAILED,
                                TestLogEvent.SKIPPED,
                                TestLogEvent.STANDARD_OUT,
                                TestLogEvent.STANDARD_ERROR,
                            )
                        }
                    }
                }
            }
            sources {
                kotlin {
                    setSrcDirs(listOf("src/test/java", "src/test-common/kotlin"))
                }
                resources {
                    setSrcDirs(listOf("src/test/resources", "src/test-common/resources"))
                }
            }
        }


        register<JvmTestSuite>("integrationTest") {
            useTestNG("7.12.0")

            dependencies {
                implementation(project())

                implementation("org.objenesis:objenesis:3.5")

                // ToDo: Include dependencies from project
                implementation("de.bixilon:kutil:$kutilVersion")
                implementation("it.unimi.dsi:fastutil-core:8.5.18")
                implementation("com.github.ajalt.clikt:clikt:5.1.0")
                implementation("dnsjava:dnsjava:3.6.5")
                implementation("com.viaversion:viaversion-common:5.13.0")
                implementation("org.lwjgl:lwjgl:$lwjglVersion")

                implementation("de.bixilon:mbf-kotlin:1.0.3") { exclude("com.github.luben", "zstd-jni") }

                // netty
                netty("buffer")
                netty("handler")

                jacksonCore("core")
                jacksonCore("databind")
                jackson("module", "kotlin")
                jackson("datatype", "jsr310")
            }

            targets {
                all {
                    testTask.configure {
                        environment("ALSOFT_DRIVERS", "null") // tests never make sound
                        maxHeapSize = "2G"
                        maxParallelForks = testForks(3.5)
                        filter {
                            isFailOnNoMatchingTests = true
                        }
                        testLogging {
                            exceptionFormat = TestExceptionFormat.FULL
                            showExceptions = true
                            showStandardStreams = true
                            events(
                                TestLogEvent.PASSED,
                                TestLogEvent.FAILED,
                                TestLogEvent.SKIPPED,
                                TestLogEvent.STANDARD_OUT,
                                TestLogEvent.STANDARD_ERROR,
                            )
                        }
                        options {
                            val options = this as TestNGOptions
                            options.preserveOrder = true
                        }
                    }
                }
            }
            sources {
                kotlin {
                    setSrcDirs(listOf("src/integration-test/kotlin", "src/test-common/kotlin"))
                }
                resources {
                    setSrcDirs(listOf("src/integration-test/resources", "src/test-common/resources"))
                }
            }
        }
        register<JvmTestSuite>("benchmark") {
            useTestNG("7.7.1")

            dependencies {
                implementation(project())

                implementation("org.objenesis:objenesis:3.5")

                // ToDo: Include dependencies from project
                implementation("de.bixilon:kutil:$kutilVersion")
            }

            targets {
                all {
                    testTask.configure {
                        filter {
                            isFailOnNoMatchingTests = false
                        }
                        testLogging {
                            exceptionFormat = TestExceptionFormat.FULL
                            showExceptions = true
                            showStandardStreams = true
                            events(
                                TestLogEvent.PASSED,
                                TestLogEvent.FAILED,
                                TestLogEvent.SKIPPED,
                                TestLogEvent.STANDARD_OUT,
                                TestLogEvent.STANDARD_ERROR,
                            )
                        }
                    }
                }
            }
            sources {
                kotlin {
                    setSrcDirs(listOf("src/benchmark/kotlin"))
                }
            }
        }
        register<JvmTestSuite>("parityTest") { // needs network and a vanilla server, not part of check
            useTestNG("7.12.0")

            dependencies {
                implementation(project())
                implementation("de.bixilon:kutil:$kutilVersion")
                jacksonCore("databind")
            }

            targets {
                all {
                    testTask.configure {
                        maxHeapSize = "2G"
                        outputs.upToDateWhen { false }
                        systemProperty("libreblock.parity.home", layout.buildDirectory.dir("parity-home").get().asFile.path)
                        filter {
                            isFailOnNoMatchingTests = true
                        }
                        testLogging {
                            exceptionFormat = TestExceptionFormat.FULL
                            showExceptions = true
                            showStandardStreams = true
                            events(TestLogEvent.PASSED, TestLogEvent.FAILED, TestLogEvent.SKIPPED)
                        }
                    }
                }
            }
            sources {
                kotlin {
                    setSrcDirs(listOf("src/parity-test/kotlin"))
                }
            }
        }
    }
}

fun DependencyHandler.jacksonCore(name: String) {
    implementation("com.fasterxml.jackson.core:jackson-$name:$jacksonVersion")
}


fun DependencyHandler.jackson(group: String, name: String) {
    implementation("com.fasterxml.jackson.$group:jackson-$group-$name:$jacksonVersion")
}

fun JvmComponentDependencies.jacksonCore(name: String) {
    implementation("com.fasterxml.jackson.core:jackson-$name:$jacksonVersion")
}

fun JvmComponentDependencies.jackson(group: String, name: String) {
    implementation("com.fasterxml.jackson.$group:jackson-$group-$name:$jacksonVersion")
}

fun JvmComponentDependencies.netty(name: String) {
    implementation("io.netty:netty-$name:$nettyVersion")
}

fun DependencyHandler.netty(name: String) {
    implementation("io.netty:netty-$name:$nettyVersion")
}

fun DependencyHandler.lwjgl(name: String? = null, classpath: Boolean = true) {
    var artifactId = "lwjgl"
    if (name != null) {
        artifactId += "-$name"
    }
    if (classpath) {
        implementation("org.lwjgl:$artifactId:$lwjglVersion")
        runtimeOnly("org.lwjgl:$artifactId:$lwjglVersion:natives-$lwjglNatives")
    } else {
        compileOnly("org.lwjgl:$artifactId:$lwjglVersion")
    }
}

dependencies {
    implementation("org.slf4j:slf4j-api:2.0.18")
    implementation("dnsjava:dnsjava:3.6.5")
    implementation("com.github.ajalt.clikt:clikt:5.1.0")
    implementation("org.jline:jline:4.1.3")
    implementation("org.l33tlabs.twl:pngdecoder:1.0")
    implementation("com.github.oshi:oshi-core:7.2.1")
    implementation("com.github.luben:zstd-jni:1.5.7-10:$zstdNatives")
    implementation("org.kamranzafar:jtar:2.3")
    implementation("it.unimi.dsi:fastutil-core:8.5.18")
    implementation("org.objenesis:objenesis:3.5")
    implementation("com.ibm.icu:icu4j:79.1")
    implementation("com.viaversion:viaversion-common:5.13.0") // joins servers of older releases
    implementation("com.google.guava:guava:33.5.0-jre") // ViaVersion expects it from the platform

    compileOnly("org.jspecify:jspecify:1.0.0")


    // jackson
    jacksonCore("core")
    jacksonCore("databind")
    jackson("module", "kotlin")
    jackson("datatype", "jsr310")


    // de.bixilon
    implementation("de.bixilon:kutil:$kutilVersion")
    implementation("de.bixilon:jiibles:1.2")
    implementation("de.bixilon:mbf-kotlin:1.0.3") { exclude("com.github.luben", "zstd-jni") }

    // netty
    netty("buffer")
    netty("handler")


    // lwjgl
    implementation(platform("org.lwjgl:lwjgl-bom:$lwjglVersion"))
    lwjgl()
    lwjgl("openal")
    lwjgl("stb")
    lwjgl("freetype")
    lwjgl("shaderc")
    lwjgl("spvc")

    val glfw = Rendering.OPENGL in renderings
    lwjgl("glfw", classpath = glfw)

    lwjgl("opengl", classpath = Rendering.OPENGL in renderings)

    // kotlin
    implementation(kotlin("reflect", "2.4.0"))


    // platform specific
    if (os == OSTypes.LINUX) {
        val nettyNatives = when (architecture) {
            Architectures.AMD64, Architectures.X86 -> "x86_64"
            Architectures.ARM, Architectures.AARCH64 -> "aarch_64"
            else -> throw IllegalArgumentException("Can not determinate netty natives for $architecture")
        }
        implementation("io.netty:netty-transport-native-epoll:$nettyVersion:linux-$nettyNatives")
    } else {
        compileOnly("io.netty:netty-transport-native-epoll:$nettyVersion")
    }
}

tasks.test {
    useJUnitPlatform()
    systemProperty("junit.jupiter.extensions.autodetection.enabled", "true") // OfflineExtension
}

tasks.withType<Test> {
    val home = layout.buildDirectory.dir("test-home").get().asFile.path // keep tests out of the user's dirs
    environment("XDG_DATA_HOME", "$home/data")
    environment("XDG_CONFIG_HOME", "$home/config")
    environment("LIBREBLOCK_CRASH_WINDOW", "off") // nor open windows; the tests of the windows have their own displays
    environment("LIBREBLOCK_NARRATOR", "off") // tests never speak through the system speech service
    environment("LIBREBLOCK_DEFAULT_PACK", "off") // tests do not depend on a download
    environment("LIBREBLOCK_DEFAULT_SOUNDS", "off")
    val temporary = layout.buildDirectory.dir("tmp/test-jvm").get().asFile // test temp files stay in the build folder, not the shared /tmp
    systemProperty("java.io.tmpdir", temporary.path)
    environment("TMPDIR", temporary.path)
    doFirst { temporary.mkdirs() }
}

fun getEnv(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

data class GitStatus(
    val commit: String,
    val branch: String?,
    val clean: Boolean,
    val tag: String?,
)

fun loadGitFromEnv(): GitStatus? {
    val commit = getEnv("CI_COMMIT_SHA") ?: return null
    val branch = getEnv("CI_COMMIT_BRANCH") ?: return null
    val tag = getEnv("CI_COMMIT_TAG")
    return GitStatus(commit, branch, true, tag)
}

val hasGit by lazy { project.rootDir.resolve(".git").exists() }

fun executeGit(vararg args: String): String? {
    if (!hasGit) return null

    val output = providers.exec {
        commandLine("git", *args)
        workingDir = project.rootDir
        isIgnoreExitValue = true
    }
    if (output.result.get().exitValue != 0) return null
    return output.standardOutput.asText.get()
        .trimWhitespaces()
        .trim { it == '\n' || it == '\r' }
        .removeMultipleWhitespaces()
        .takeIf { it.isNotBlank() }
}

fun loadGitFromGit(): GitStatus? {
    val commit = executeGit("rev-parse", "HEAD") ?: return null
    val branch = executeGit("branch", "--show-current") // none on a detached head, a checked out tag for example
    val clean = executeGit("status", "--porcelain", "--untracked-files=no") == null // like git describe --dirty
    val tag = executeGit("describe", "--exact-match", "--tags")

    return GitStatus(commit, branch, clean, tag)
}

val git by lazy { loadGitFromEnv() ?: ignoreAll { loadGitFromGit() } }
val GitStatus.commitShort get() = commit.substring(0, 10)


fun loadGit() {
    val git = git ?: return
    var nextVersion = if (git.tag != null) {
        stable = true
        git.tag
    } else {
        git.commitShort
    }
    if (!git.clean) {
        nextVersion += "-dirty"
    }
    if (project.version != nextVersion) {
        project.version = nextVersion
        logger.info("Version changed to ${project.version}")
    }
}
loadGit()


val versionJsonTask = tasks.register("versionJson") {
    val general = mapOf("name" to project.version.toString(), "stable" to stable, "updates" to updates)
    val commit = git?.let { mapOf("branch" to it.branch, "commit" to it.commit, "commit_short" to it.commitShort, "dirty" to !it.clean) }
    val output = layout.buildDirectory.file("generated/version/version.json")

    // the date is that of the last build with a change: with a new one every time, all that comes after would never be up to date
    inputs.property("general", general)
    inputs.property("git", commit.toString())
    inputs.files(sourceSets.main.map { it.allSource })
    outputs.file(output)

    doLast {
        val info: MutableMap<String, Any> = mutableMapOf("general" to general + ("date" to Instant.now().toEpochMilli() / 1000))
        commit?.let { info["git"] = it }
        output.get().asFile.writeText(groovy.json.JsonOutput.toJson(info))
    }
}

tasks.named<Copy>("processResources") {
    from("Credits.md") {
        into("assets/libreblock/texts")
        rename { "credits.md" }
    }
    from("LICENSE.md") { into("META-INF/libreblock") }
    from("licenses") { into("META-INF/libreblock/licenses") }
    from(versionJsonTask) { into("assets/libreblock") }
    // ToDo: verify and minify jsons
}

// The integration tests see what is internal, like the unit tests do; only to compile, their runtime classpath stays as it is.
// They compile against the classes: the name of the jar changes with every commit, which would compile all of them again.
for (name in listOf("compileTestKotlin", "compileIntegrationTestKotlin")) {
    tasks.named<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>(name) {
        val classes = sourceSets.main.get().output.classesDirs
        val jar = tasks.named<Jar>("jar").flatMap { it.archiveFile }
        val dependencies = files(libraries.from.toList())
        libraries.setFrom(classes, dependencies.filter { it != jar.get().asFile })
        friendPaths.setFrom(classes)
    }
}

kotlin {
    jvmToolchain(JAVA_VERSION)
    compilerOptions {
        languageVersion.set(KotlinVersion.KOTLIN_2_4)
        freeCompilerArgs.add("-Xskip-prerelease-check")
        freeCompilerArgs.add("-Xallow-unstable-dependencies")
        freeCompilerArgs.add("-Xwarning-level=NOTHING_TO_INLINE:disabled")
    }
}

tasks.withType<JavaCompile> {
    options.encoding = StandardCharsets.UTF_8.name()
}

tasks.withType<Test>().configureEach { jvmArgs("--enable-native-access=ALL-UNNAMED") }

application {
    mainClass.set("org.libreblock.LibreBlock")
    applicationDefaultJvmArgs = listOf("--enable-native-access=ALL-UNNAMED", "-XX:MaxGCPauseMillis=10") // lwjgl, zstd and netty load natives
}

tasks.startScripts {
    val findJava = file("packaging/find-java.sh")
    val gc = file("packaging/gc.sh")
    val malloc = file("packaging/malloc.sh")
    val locale = file("packaging/locale.sh")
    val errorFile = file("packaging/error-file.sh")
    val call = "JAVACMD=\$(java_command $JAVA_VERSION \"\$APP_HOME\") || exit 1\n"
    val gcCall = "DEFAULT_JVM_OPTS=\"\$DEFAULT_JVM_OPTS \$(gc_option \"\$(memory_kib)\" \"\$JAVA_OPTS \$LIBREBLOCK_OPTS\")\"\n"
    val mallocCall = "malloc_limits\n"
    val localeCall = "utf8_locale\n"
    val errorCall = "DEFAULT_JVM_OPTS=\"\$DEFAULT_JVM_OPTS \$(error_option \"\$@\")\"\n"
    inputs.files(findJava, gc, malloc, locale, errorFile)
    inputs.property("call", call + gcCall + mallocCall + localeCall + errorCall)
    doLast {
        val start = "# Determine the Java command to use to start the JVM."
        val end = "# Increase the maximum file descriptors if we can."
        val collect = "# Collect all arguments for the java command:"
        val text = unixScript.readText()
        val from = text.indexOf(start)
        val to = text.indexOf(end)
        val options = text.indexOf(collect)
        require(from >= 0 && to > from && options > to) { "No place for the Java check in the start script" }
        unixScript.writeText(text.substring(0, from) + "$start\n" + findJava.readText() + call + "\n" + text.substring(to, options) + gc.readText() + gcCall + malloc.readText() + mallocCall + locale.readText() + localeCall + errorFile.readText() + errorCall + "\n" + text.substring(options))
    }
}

// Every distributed library needs its entry in licenses/components.json, for exactly the version that its license was read of.
val checkLicenses = tasks.register("checkLicenses") {
    group = "verification"
    description = "Verify that licenses/ has the license texts of every distributed library."
    val folder = file("licenses")
    val libraries = configurations.runtimeClasspath.flatMap { it.incoming.artifacts.resolvedArtifacts }.map { artifacts ->
        artifacts.map { artifact ->
            when (val id = artifact.id.componentIdentifier) {
                is ModuleComponentIdentifier -> "${id.group}:${id.module}:${id.version}"
                is ProjectComponentIdentifier -> id.projectName
                else -> id.displayName
            }
        }.distinct().sorted()
    }
    inputs.property("libraries", libraries)
    inputs.dir(folder)
    inputs.file("LICENSE.md")
    val output = layout.buildDirectory.file("tmp/checkLicenses.txt")
    outputs.file(output)
    doLast {
        @Suppress("UNCHECKED_CAST")
        val components = groovy.json.JsonSlurper().parse(folder.resolve("components.json")) as List<Map<String, Any?>>
        fun Map<String, Any?>.list(key: String) = (this[key] as List<*>?)?.map { it.toString() } ?: emptyList()
        val distributed = libraries.get()
        val names = distributed.associateBy { it.substringBeforeLast(':') }
        val listed = components.flatMap { it.list("libraries") }.toSet()
        val used = components.flatMap { it.list("files") }.toSet()

        val errors = distributed.filter { it !in listed }.map { "$it has no entry" }.toMutableList()
        for (component in components) {
            for (library in component.list("inside")) {
                val other = names[library.substringBeforeLast(':')] ?: continue
                if (other != library) errors += "${component["name"]} is listed inside $library, but $other is distributed"
            }
            if (component.list("files").isEmpty() || component["license"] == null || component["copyright"] == null) errors += "${component["name"]} needs its license, copyright and files"
        }
        used.filter { !folder.resolve(it).isFile }.forEach { errors += "the text $it is missing" }
        folder.list()!!.filter { it != "components.json" && it !in used }.forEach { errors += "the text $it belongs to no component" }
        if (errors.isNotEmpty()) throw GradleException("licenses/components.json does not match what is distributed, see doc/contributing/Development.md:\n" + errors.joinToString("\n") { "- $it" })
        output.get().asFile.writeText(distributed.joinToString("\n"))
    }
}
tasks.check { dependsOn(checkLicenses) }
tasks.assemble { dependsOn(checkLicenses) }

distributions.main {
    contents {
        from("LICENSE.md")
        from("licenses") { into("licenses") }
    }
}

// Sync rewrites files in place: a client still running from the install would read its jars at stale offsets (NoClassDefFoundError), unlinked ones stay intact
tasks.installDist {
    dependsOn(checkLicenses)
    doFirst { destinationDir.deleteRecursively() }
    doLast { stripForeignNatives(destinationDir) }
}

var destination: File? = null

val fatJar = tasks.register("fatJar", fun Jar.() {
    dependsOn(checkLicenses)
    destination = destinationDirectory.get().asFile
    archiveBaseName.set("${project.name}-fat-${os.name.lowercase()}-${architecture.name.lowercase()}")
    manifest {
        attributes["Implementation-Title"] = project.name.replaceFirstChar { it.uppercaseChar() }
        attributes["Implementation-Version"] = project.version
        attributes["Main-Class"] = application.mainClass
        attributes["Enable-Native-Access"] = "ALL-UNNAMED"
        attributes["Multi-Release"] = "true" // lwjgl uses sun.misc.Unsafe without its classes for newer java
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    exclude("META-INF/maven/**")

    if (os != OSTypes.WINDOWS) {
        exclude("com/sun/jna/platform/win32/**")
        exclude("com/sun/jna/platform/wince/**")
        exclude("org/lwjgl/system/windows/**")
        exclude("oshi/software/os/windows/**")
        exclude("oshi/hardware/platform/windows/**")
        exclude("oshi/driver/windows/**")
    }
    if (os != OSTypes.MAC) {
        exclude("com/sun/jna/platform/mac/**")
        exclude("org/lwjgl/system/macosx/**")
        exclude("oshi/software/os/mac/**")
        exclude("oshi/hardware/platform/mac/**")
        exclude("oshi/driver/mac/**")
    }
    if (os != OSTypes.UNIX) {
        exclude("com/sun/jna/platform/bsd/**")
        exclude("oshi/software/os/unix/**")
        exclude("oshi/hardware/platform/unix/**")
        exclude("oshi/driver/unix/**")
        exclude("org/lwjgl/system/freebsd/**")
    }
    if (os != OSTypes.MAC && os != OSTypes.UNIX) {
        exclude("com/sun/jna/platform/unix/**")
    }
    if (os != OSTypes.LINUX) {
        exclude("com/sun/jna/platform/linux/**")
        exclude("org/lwjgl/system/linux/**")
        exclude("oshi/software/os/linux/**")
        exclude("oshi/hardware/platform/linux/**")
        exclude("oshi/driver/linux/**")
    }

    // TODO: This is bad! dnsjava is a multi release jar, and that a class is only present with java>18. See https://github.com/dnsjava/dnsjava/issues/329 and https://github.com/Bixilon/Minosoft/issues/33
    exclude("META-INF/services/java.net.spi.InetAddressResolverProvider")
    exclude { foreignNative(it.path) }
    from(configurations.runtimeClasspath.get().map { if (it.isDirectory) it else zipTree(it) })
    with(tasks["jar"] as CopySpec)
})


// Trimmed runtime for self-contained packages. The hosted server also uses java.compiler through Fabric's mixin loader.
val JLINK_MODULES = listOf(
    "java.base", "java.compiler", "java.desktop", "java.instrument", "java.management", "java.naming", "java.net.http", "java.sql", "jdk.httpserver", "jdk.jfr", "jdk.unsupported",
    "jdk.crypto.ec", "jdk.localedata", "jdk.charsets", "jdk.zipfs", "jdk.management",
)

val bundledRuntime = layout.buildDirectory.dir("runtime")
val jlinkRuntime = tasks.register<Exec>("jlinkRuntime") {
    val output = bundledRuntime.get().asFile
    inputs.property("modules", JLINK_MODULES)
    outputs.dir(output)
    doFirst { output.deleteRecursively() }
    executable = javaToolchains.launcherFor { languageVersion = JavaLanguageVersion.of(JAVA_VERSION) }.get().metadata.installationPath.file("bin/jlink").asFile.path
    args("--add-modules", JLINK_MODULES.joinToString(","), "--strip-debug", "--no-man-pages", "--no-header-files", "--compress", "zip-6", "--output", output.path)
}

val testBundledRuntime = tasks.register<Exec>("testBundledRuntime") {
    group = "verification"
    description = "Verify that the bundled JVM provides the compiler API required by hosted worlds."
    dependsOn(jlinkRuntime)
    val javaName = if (PlatformInfo.OS == OSTypes.WINDOWS) "java.exe" else "java"
    executable = bundledRuntime.get().file("bin/$javaName").asFile.path
    args("--describe-module", "java.compiler")
}

// installDist with the runtime in runtime/; packaging/ wraps it into distro packages
val runtimeImage = tasks.register<Sync>("runtimeImage") {
    group = "distribution"
    dependsOn(testBundledRuntime, checkLicenses)
    with(distributions.main.get().contents)
    from(jlinkRuntime) { into("runtime") }
    doFirst { destinationDir.walk().forEach { it.setWritable(true) }; destinationDir.deleteRecursively() } // jlink marks legal files read-only; see installDist
    doLast {
        if (!destinationDir.resolve("runtime/legal/java.base/LICENSE").isFile) throw GradleException("The Java runtime has no license texts: use a JDK whose modules have a legal folder")
        stripForeignNatives(destinationDir)
    }
    into(layout.buildDirectory.dir("image/${project.name}"))
}

val packageFiles = files("packaging", ".github/workflows", "gradle.properties", "licenses")

val unitTest = tasks.named<Test>("test") {
    inputs.files(packageFiles)
    filter { excludeTestsMatching("*.BundledNativesTest") } // packageTest
}

tasks.register<Test>("packageTest") {
    group = "verification"
    description = "Verify the natives in the Linux fat jar, and in the runtime image if it is for this machine."
    onlyIf("the target is Linux") { os == OSTypes.LINUX }
    testClassesDirs = unitTest.get().testClassesDirs
    classpath = unitTest.get().classpath
    useJUnitPlatform()
    filter { includeTestsMatching("*.BundledNativesTest") }
    testLogging { exceptionFormat = TestExceptionFormat.FULL }
    inputs.files(packageFiles)
    val jar = fatJar.flatMap { it.archiveFile }
    inputs.file(jar)
    systemProperty("libreblock.architecture", architecture.name)
    systemProperty("libreblock.fatJar", jar.get().asFile.path)
    if (PlatformInfo.OS == os && PlatformInfo.ARCHITECTURE == architecture) {
        dependsOn(runtimeImage)
        val image = runtimeImage.get().destinationDir
        inputs.dir(image)
        systemProperty("libreblock.runtimeImage", image.path)
    }
}

tasks.register("assetsProperties", fun JavaExec.() {
    dependsOn("processResources", "compileKotlin", "compileJava")
    classpath(project.configurations.runtimeClasspath.get(), tasks["jar"])
    standardOutput = System.out
    mainClass.set("org.libreblock.assets.properties.version.generator.AssetsPropertiesGenerator")
})

tasks.register("upload") {
    dependsOn("fatJar")
    doLast {
        val base = (destination ?: File("build/libs"))
        val file = base.resolve("${project.name}-fat-${os.name.lowercase()}-${architecture.name.lowercase()}-${project.version}.jar")
        if (!file.exists()) throw FileNotFoundException("Release file to upload was not found???: $file, available: ${base.listFiles()}")
        val key = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(System.getenv("RELEASE_KEY").fromBase64()))

        val digest = MessageDigest.getInstance(HashUtil.SHA_512)
        val sign = Signature.getInstance("SHA512withRSA")
        sign.initSign(key)
        val stream = FileInputStream(file)
        stream.copy(digest = digest, signature = sign)

        val sha512 = digest.digest().toHex()
        val signature = sign.sign().toBase64()

        stream.close()

        val data = mapOf(
            "size" to file.length(),
            "sha512" to sha512,
            "signature" to signature,
            "os" to os.name.lowercase(),
            "architecture" to architecture.name.lowercase(),
        )
        val url = System.getenv("LIBREBLOCK_API") + "/api/v1/releases/upload/${project.version}?"
        val client = HttpClient.newHttpClient()
        val request = HttpRequest.newBuilder()
            .uri(URI.create(data.entries.stream().map { it.key + "=" + URLEncoder.encode(it.value.toString(), StandardCharsets.UTF_8) }.collect(Collectors.joining("&", url, ""))))
            .header("Authorization", "Bearer " + System.getenv("LIBREBLOCK_TOKEN"))
            .PUT(BodyPublishers.ofFile(file.toPath()))

        val response = client.send(request.build(), HttpResponse.BodyHandlers.ofString())
        if (response.statusCode() != 200) throw IOException("Could not upload: $response")
    }
}

tasks.register<Exec>("nsight") {
    dependsOn("processResources", "compileKotlin", "compileJava")
    // thanks: https://hub.jmonkeyengine.org/t/gradle-nvidia-nsight-graphics/48130
    val run = tasks.named<JavaExec>("run").get()
    val home = run.javaLauncher.get().metadata.installationPath.asFile.absolutePath


    commandLine = listOf(
        System.getenv("NGFX"),
        "--activity=Frame Debugger",
        "--wait-hotkey",
        "--dir", ".",
        "--output-dir", ".",
        "--exe", "$home/bin/java",
        "--args",
        "-classpath " + sourceSets.main.get().runtimeClasspath.asPath + " " + application.mainClass.get() + " --no-cursor-catch --connect --address 127.0.0.1 --no-title",
    )
}
