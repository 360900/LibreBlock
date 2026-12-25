/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.crash

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.client.crash.NativeLibraries.Library
import org.libreblock.client.crash.NativeLibraries.LoaderLog
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.util.logging.LogOptions
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.PrintStream
import java.lang.reflect.InvocationTargetException
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit
import java.util.function.Supplier
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.system.exitProcess

/** The native library loading stage: crash report titles, sections, folder checks and which libraries are loaded. */
class NativeLibrariesTest {
    private val ok = { name: String -> Library(name) {} }
    private fun failing(name: String) = Library(name) { throw UnsatisfiedLinkError(name) }

    /** A log that captures nothing, so the tests leave the loader's configuration alone */
    private val quiet = { LoaderLog(true) }

    private fun report(run: () -> Unit) = ClientCrashes.startupReport(NativeLibraries.TITLE, assertFailsWith<Throwable> { run() })

    private fun CrashReport.titles() = sections.map { it.title }

    @Test
    fun `LWJGL system fails`() {
        val report = report { NativeLibraries.sequence(failing("LWJGL system"), { listOf(ok("OpenAL")) }, capture = quiet) }
        assertEquals("Loading library LWJGL system", report.title)
        assertEquals(listOf("Library directory contents", "LWJGL debug log", "Libraries loaded", "Initialization"), report.titles())
        val loaded = report.sections[2]
        assertEquals("", loaded["Loading order"])
        assertEquals("-1", loaded["Loading index"])
        assertEquals("", report.sections[1]["Log"])
    }

    @Test
    fun `third library in the shuffled order fails`() {
        val libraries = listOf(ok("SDL"), failing("STB"), ok("OpenAL"), ok("freetype"))
        val order = listOf(libraries[2], libraries[0], libraries[1], libraries[3])
        val report = report { NativeLibraries.sequence(ok("LWJGL system"), { libraries }, { order }, quiet) }
        assertEquals("Loading library STB", report.title)
        assertEquals("OpenAL,SDL,STB,freetype", report.sections[2]["Loading order"])
        assertEquals("2", report.sections[2]["Loading index"])
    }

    @Test
    fun `any other failure is loading libraries`() {
        val report = report { NativeLibraries.sequence(ok("LWJGL system"), { listOf(ok("STB")) }, { throw IllegalStateException() }, quiet) }
        assertEquals("Loading libraries", report.title)
        assertEquals(listOf("Libraries loaded", "Initialization"), report.titles())
    }

    /** The libraries are discovered after `LWJGL system` loaded: a failing discovery is `Loading libraries`, unless the system library failed first */
    @Test
    fun `discovery after the system library`() {
        var discovered = false
        val system = report { NativeLibraries.sequence(failing("LWJGL system"), { discovered = true; throw NoClassDefFoundError("discovery") }, capture = quiet) }
        assertEquals("Loading library LWJGL system", system.title)
        assertFalse(discovered)
        val discovery = report { NativeLibraries.sequence(ok("LWJGL system"), { throw NoClassDefFoundError("discovery") }, capture = quiet) }
        assertEquals("Loading libraries", discovery.title)
        assertEquals("", discovery.sections[0]["Loading order"])
        assertEquals("-1", discovery.sections[0]["Loading index"])
    }

    @Test
    fun `debug log already enabled`() {
        val report = report { NativeLibraries.sequence(failing("LWJGL system"), { emptyList() }, capture = { LoaderLog(false) }) }
        assertEquals("<LWJGL debug enabled, not capturing>", report.sections[1]["Log"])
    }

    @Test
    fun `loader log only takes the output of the load sequence`() {
        val log = LoaderLog(true)
        log.stream.print("[LWJGL] Loading library: a\n")
        log.stop()
        log.stream.print("[LWJGL] Loading library: b\n")
        assertEquals("[LWJGL] Loading library: a\n", log.text())
    }

    /** Debug output the user enabled without the loader's: the loader output is captured, everything after the sequence goes on to the user's stream */
    @Test
    fun `debug output enabled before is passed on after the load sequence`() {
        val previous = ByteArrayOutputStream()
        val log = LoaderLog.of(debug = true, loader = false, stream = PrintStream(previous, true, StandardCharsets.UTF_8))
        assertTrue(log.capturing)
        log.stream.print("[LWJGL] Loading library: a\n")
        assertEquals("", previous.toString(StandardCharsets.UTF_8))
        log.stop()
        log.stream.print("[LWJGL] [GL] debug message\n")
        assertEquals("[LWJGL] Loading library: a\n", log.text())
        assertEquals("[LWJGL] [GL] debug message\n", previous.toString(StandardCharsets.UTF_8))
    }

    @Test
    fun `log for the debug settings`() {
        assertFalse(LoaderLog.of(debug = true, loader = true, stream = null).capturing)
        assertTrue(LoaderLog.of(debug = false, loader = false, stream = null).capturing)
        assertTrue(LoaderLog.of(debug = false, loader = true, stream = null).capturing)
    }

    @Test
    fun `previous debug stream`() {
        val stream = PrintStream(ByteArrayOutputStream())
        assertSame(stream, LoaderLog.previous(stream))
        assertSame(stream, LoaderLog.previous(Supplier { stream }))
        assertSame(System.err, LoaderLog.previous(null))
        assertSame(System.err, LoaderLog.previous("org.libreblock.NoSuchSupplier"))
    }

    /** Runs [LoaderCaptureProbe] in a process of its own, so no other test has loaded LWJGL before, and returns its output */
    private fun probe(vararg properties: String): String {
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(java, "-Djava.io.tmpdir=${System.getProperty("java.io.tmpdir")}", *properties, "-cp", System.getProperty("java.class.path"), LoaderCaptureProbe::class.java.name).redirectErrorStream(true).start()
        val output = process.inputStream.bufferedReader().readText()
        assertTrue(process.waitFor(60, TimeUnit.SECONDS))
        return output
    }

    /** LWJGL debug mode turned on by the user: the output of the real loader is in the report of a failing library, not on the user's stream */
    @Test
    fun `loader output is captured in debug mode`() {
        val output = probe("-Dorg.lwjgl.util.Debug=true")
        val log = output.substringAfter(LoaderCaptureProbe.START, "<no start marker>").substringBefore(LoaderCaptureProbe.END)
        assertTrue("[LWJGL]" in log, output)
        assertTrue("lwjgl" in log, output)
        assertFalse("[LWJGL] Loading" in output.substringBefore(LoaderCaptureProbe.START), output)
        assertTrue("${LoaderCaptureProbe.CHECKS}true" in output, output)
    }

    /** A normal run leaves LWJGL's debug checks off and prints no debug output; there is nothing to capture */
    @Test
    fun `debug checks stay off in a normal run`() {
        val output = probe()
        assertTrue("${LoaderCaptureProbe.START}${LoaderCaptureProbe.END}" in output, output)
        assertTrue("${LoaderCaptureProbe.CHECKS}false" in output, output)
        assertFalse("[LWJGL]" in output, output)
    }

    @Test
    fun `folder that can not be used`(@TempDir folder: File) {
        NativeLibraries.folder(File(folder, "created").path)
        assertEquals(emptyList(), File(folder, "created").list()!!.toList())
        val file = File(folder, "file").apply { writeText("") }
        val report = report { NativeLibraries.folder(file.path) }
        assertEquals(NativeLibraries.TITLE, report.title)
        assertEquals(listOf("Initialization"), report.titles())
    }

    @Test
    fun `a full or locked cache folder does not stop the start`(@TempDir folder: File) {
        val temp = File(folder, "temp").apply { mkdirs() }
        val taken = File(folder, "file").apply { writeText("") }
        assertEquals(temp, NativeLibraries.unpackFolder(File(taken, "JNA/temp"), temp))
        assertEquals(temp, NativeLibraries.unpackFolder(File(folder, "full"), temp) { it == temp })
        assertNull(NativeLibraries.unpackFolder(File(folder, "cache/JNA/temp"), temp))
        assertNull(NativeLibraries.unpackFolder(File(taken, "JNA/temp"), File(taken, "temp")))
        assertNull(NativeLibraries.unpackFolder(null, temp))
        assertEquals(emptyList(), temp.listFiles()!!.toList() + File(folder, "cache/JNA/temp").listFiles()!!)
    }

    @Test
    fun `JNA fails`(@TempDir folder: File) {
        try {
            val unset = report { NativeLibraries.jna(null) { throw UnsatisfiedLinkError() } }
            assertEquals("Loading JNA", unset.title)
            assertEquals(listOf("Initialization"), unset.titles())
            val set = report { NativeLibraries.jna(folder.path) { throw UnsatisfiedLinkError() } }
            assertEquals(listOf("Library directory contents", "Initialization"), set.titles())
            assertEquals("<empty>", set.sections[0]["Contents of JNA library directory"])
        } finally {
            NativeLibraries.jnaFailure = null
        }
    }

    @Test
    fun `the report never lists the shared temporary folder`(@TempDir folder: File) {
        val previous = System.getProperty(NativeLibraries.JNA_FOLDER)
        val cache = NativeLibraries.cache
        val taken = File(folder, "file").apply { writeText("") }
        try {
            NativeLibraries.cache = { File(taken, "JNA/temp") }
            System.clearProperty(NativeLibraries.JNA_FOLDER)
            val report = report { NativeLibraries.preflight(rendering = false, nativeMemory = false) { throw UnsatisfiedLinkError() } }
            assertEquals(File(System.getProperty("java.io.tmpdir")).path, System.getProperty(NativeLibraries.JNA_FOLDER))
            assertEquals(listOf("Initialization"), report.titles())
        } finally {
            NativeLibraries.cache = cache
            if (previous == null) System.clearProperty(NativeLibraries.JNA_FOLDER) else System.setProperty(NativeLibraries.JNA_FOLDER, previous)
            NativeLibraries.jnaFailure = null
        }
    }

    /** A native library failure comes before the build info is loaded: the report still names the version, read from the build info */
    @Test
    fun `launched version before the build info is loaded`() {
        val field = Class.forName("org.libreblock.properties.LibreBlockPropertiesKt").getDeclaredField("LibreBlockProperties").apply { isAccessible = true }
        val previous = field.get(null)
        try {
            field.set(null, null)
            val report = report { NativeLibraries.folder(File.createTempFile("not-a-folder", null).apply { deleteOnExit() }.path) }
            val version = report.system["Launched Version"]!!
            assertFalse(version.startsWith("~~ERROR~~"), version)
            assertEquals(LibreBlockPropertiesLoader.read()?.general?.name ?: "unknown", version)
        } finally {
            field.set(null, previous)
        }
    }

    /** Once JNA failed to load, the report does not try the system facts that need it again: those groups carry the JNA error, the processor is unknown */
    @Test
    fun `JNA failure report has no JNA backed probes`() {
        try {
            val report = report { NativeLibraries.jna(null) { throw UnsatisfiedLinkError("no jna") } }
            val system = report.system
            assertEquals("~~ERROR~~ UnsatisfiedLinkError: no jna", system["hardware"])
            assertEquals("~~ERROR~~ UnsatisfiedLinkError: no jna", system["software"])
            assertNull(system["Processor Vendor"])
            assertNull(system["Process Loads"])
            assertEquals("<unknown>", system["CPU"])
            assertTrue(system["Memory"] != null)
        } finally {
            NativeLibraries.jnaFailure = null
        }
    }

    @Test
    fun `folder contents`(@TempDir folder: File) {
        assertEquals("<not set>", NativeLibraries.contents(null))
        assertEquals("<multiple directories>", NativeLibraries.contents("a;b"))
        assertEquals("<not a directory>", NativeLibraries.contents(File(folder, "missing").path))
        File(folder, "b").mkdir()
        File(folder, "a.so").writeText("")
        assertEquals("\n\t\ta.so: file\n\t\tb: directory", NativeLibraries.contents(folder.path))
    }

    /** A Linux library path is a list joined by `:`; a list joined by `;` is one on every host */
    @Test
    fun `library path lists`(@TempDir folder: File) {
        assertEquals("<multiple directories>", NativeLibraries.contents("/usr/java/packages/lib:/usr/lib64:/lib64:/lib:/usr/lib", ':'))
        assertEquals("<multiple directories>", NativeLibraries.contents("${folder.path}:${folder.path}", ':'))
        assertEquals("<multiple directories>", NativeLibraries.contents("a;b", ':'))
        assertEquals("<multiple directories>", NativeLibraries.contents("C:\\a;C:\\b", ';'))
        assertEquals("<empty>", NativeLibraries.contents(folder.path, ':'))
    }

    @Test
    fun `only the libraries used and present`() {
        assertEquals(emptyList(), NativeLibraries.libraries(false) { true }.map { it.name })
        assertEquals(listOf("GLFW", "OpenGL", "OpenAL", "STB", "freetype"), NativeLibraries.libraries(true) { true }.map { it.name })
        val optional = setOf("org.lwjgl.openal.ALC", "org.lwjgl.stb.LibSTB", "org.lwjgl.util.freetype.FreeType")
        assertEquals(listOf("GLFW", "OpenGL"), NativeLibraries.libraries(true) { it !in optional }.map { it.name })
    }

    @Test
    fun `Vulkan is probed only when rendering and present`() {
        val lookedUp = mutableListOf<String>()
        val initialized = mutableListOf<String>()
        val present: (String) -> Boolean = { lookedUp += it; true }
        val initialize: (String) -> Unit = { initialized += it }
        NativeLibraries.probeVulkan(false, present, initialize)
        assertTrue(lookedUp.isEmpty())
        NativeLibraries.probeVulkan(true, { false }, initialize)
        assertTrue(initialized.isEmpty())
        NativeLibraries.probeVulkan(true, present, initialize)
        assertEquals(listOf("org.lwjgl.vulkan.VK"), lookedUp)
        assertEquals(lookedUp, initialized)
    }

    @Test
    fun `Vulkan loader probe failure is logged and loading continues`() {
        val output = probe("-Dlibreblock.test.vulkanProbe=true")
        val warning = output.indexOf("Vulkan loader probe failed: java.lang.UnsatisfiedLinkError: no Vulkan")
        assertTrue(warning >= 0, output)
        assertTrue(output.indexOf("OpenGL loaded") > warning, output)
    }

    /** Loads the native library stage from a class loader that has no class of [missing] */
    private class Without(private vararg val missing: String) : ClassLoader(NativeLibrariesTest::class.java.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> = synchronized(getClassLoadingLock(name)) {
            if (missing.any { name.startsWith(it) }) throw ClassNotFoundException(name)
            if (!name.startsWith(NativeLibraries::class.java.name)) return super.loadClass(name, resolve)
            findLoadedClass(name) ?: run {
                val bytes = parent.getResourceAsStream(name.replace('.', '/') + ".class")!!.use { it.readBytes() }
                defineClass(name, bytes, 0, bytes.size)
            }
        }

        val stage: Class<*> = loadClass(NativeLibraries::class.java.name)
        private val instance = stage.getField("INSTANCE").get(null)

        fun call(name: String, vararg arguments: Any?): Any? {
            val method = stage.declaredMethods.single { (it.name == name || it.name.startsWith("$name$")) && !it.name.endsWith("\$default") && it.parameterCount == arguments.size }
            method.isAccessible = true
            try {
                return method.invoke(instance, *arguments)
            } catch (error: InvocationTargetException) {
                throw error.cause!!
            }
        }
    }

    /** `--headless --no-native-memory` uses no LWJGL library: the stage passes without any LWJGL class */
    @Test
    fun `headless without native memory needs no LWJGL`() {
        val loader = Without("org.lwjgl.")
        val noJna: () -> Unit = {}
        assertNull(loader.call("preflight", false, false, noJna))
        val error = assertFailsWith<ReportedException> { loader.call("preflight", true, false, noJna) }
        assertEquals("Loading library LWJGL system", error.report.title)
        val memory = assertFailsWith<ReportedException> { loader.call("preflight", false, true, noJna) }
        assertEquals("Loading library LWJGL system", memory.report.title)
    }

    /** A library that can not load is the system's fault only on musl */
    @Test
    fun `a system without glibc is recognized`(@TempDir folder: File) {
        val musl = File(folder, "musl").apply { writeText("7f1 r-xp 00000000 00:1 1 /usr/lib/jvm/lib/libjli.so\n7f2 r-xp 00000000 00:1 2 /lib/ld-musl-x86_64.so.1\n") }
        val glibc = File(folder, "glibc").apply { writeText("7f2 r-xp 00000000 00:1 2 /usr/lib/ld-linux-x86-64.so.2\n") }
        val error = ReportedException(CrashReport("Loading library OpenAL", UnsatisfiedLinkError("libopenal.so")))
        assertTrue(NativeLibraries.foreign(error, musl))
        assertFalse(NativeLibraries.foreign(error, glibc))
        assertFalse(NativeLibraries.foreign(error, File(folder, "none")))
        assertFalse(NativeLibraries.foreign(IllegalStateException("probe"), musl))
    }

    /** Rendering without the optional sound, image and font libraries in the build: they are not loaded */
    @Test
    fun `rendering without the optional libraries`() {
        val loader = Without("org.lwjgl.openal.", "org.lwjgl.stb.", "org.lwjgl.util.freetype.", "org.lwjgl.util.shaderc.")
        val present = loader.stage.declaredMethods.single { it.name.startsWith("present") && it.parameterCount == 1 }.apply { isAccessible = true }
        val instance = loader.stage.getField("INSTANCE").get(null)
        val names = (loader.call("libraries", true, { type: String -> present.invoke(instance, type) as Boolean }) as List<*>).map { it!!.javaClass.getMethod("getName").invoke(it) }
        assertFalse("OpenAL" in names)
        assertFalse("STB" in names)
        assertFalse("freetype" in names)
        assertTrue(names.all { it == "GLFW" || it == "OpenGL" })
    }
}

/** Loads LWJGL with a library that fails and prints the captured loader output of the report between markers */
object LoaderCaptureProbe {
    const val START = "<<<loader log"
    const val END = "loader log>>>"
    const val CHECKS = "debug checks: "

    @JvmStatic
    fun main(args: Array<String>) {
        if (java.lang.Boolean.getBoolean("libreblock.test.vulkanProbe")) {
            LogOptions.async = false
            NativeLibraries.sequence(NativeLibraries.SYSTEM, {
                NativeLibraries.probeVulkan(rendering = true, present = { true }) { throw UnsatisfiedLinkError("no Vulkan") }
                listOf(Library("OpenGL") { println("OpenGL loaded") })
            })
            exitProcess(0)
        }
        try {
            NativeLibraries.sequence(NativeLibraries.SYSTEM, { listOf(Library("broken") { throw UnsatisfiedLinkError("broken") }) })
        } catch (error: ReportedException) {
            println(START + error.report.sections.first { it.title == "LWJGL debug log" }["Log"] + END)
        }
        org.lwjgl.system.MemoryUtil.memAlloc(16).let { org.lwjgl.system.MemoryUtil.memFree(it) }
        println(CHECKS + org.lwjgl.system.Checks.DEBUG)
        exitProcess(0)
    }
}
