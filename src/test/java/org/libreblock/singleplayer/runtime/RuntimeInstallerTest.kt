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

package org.libreblock.singleplayer.runtime

import de.bixilon.kutil.file.PathUtil.div
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RuntimeInstallerTest {
    private val server = FixtureServer()
    private lateinit var root: Path
    private val serverJar = "server jar".encodeToByteArray()
    private val asm = "asm jar".encodeToByteArray()
    private val loader = "loader jar".encodeToByteArray()
    private val mod = "mod jar".encodeToByteArray()
    private val unpacks = AtomicInteger()

    @BeforeEach
    fun setup() {
        root = Files.createTempDirectory("libreblock-installer")
    }

    @AfterEach
    fun teardown() {
        server.close()
        root.toFile().deleteRecursively()
    }

    private fun installer() = RuntimeInstaller(root, RuntimeHttp(retryDelay = Duration.ZERO)) { server, target ->
        unpacks.incrementAndGet()
        Files.createDirectories(target / "libraries" / "com" / "example")
        Files.write(target / "libraries" / "com" / "example" / "lib.jar", Files.readAllBytes(server))
        Files.createDirectories(target / "versions" / "26.4")
        Files.writeString(target / "versions" / "26.4" / "server-26.4.jar", "game")
    }

    private fun manifest(serverHash: String = FixtureServer.sha1(serverJar), modHash: String = FixtureServer.sha512(mod), asmHash: String = FixtureServer.sha512(asm)) = RuntimeManifest(
        gameVersion = "26.4",
        java = 25,
        server = RuntimeAsset("server.jar", "${server.base}/server.jar", serverHash, serverJar.size.toLong()),
        fabric = RuntimeManifest.Fabric(
            "0.20.1",
            "net.fabricmc.loader.impl.launch.knot.KnotServer",
            listOf("-XX:+UnlockDiagnosticVMOptions"),
            listOf(
                RuntimeManifest.Library("org.ow2.asm:asm:9.10.1", "org/ow2/asm/asm/9.10.1/asm-9.10.1.jar", RuntimeAsset("asm-9.10.1.jar", "${server.base}/maven/asm.jar", asmHash, asm.size.toLong())),
                RuntimeManifest.Library("net.fabricmc:fabric-loader:0.20.1", "net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar", RuntimeAsset("fabric-loader-0.20.1.jar", "${server.base}/maven/loader.jar")),
            ),
        ),
        mods = listOf(RuntimeManifest.Mod("lithium", "mc26.4-0.27.0-fabric", RuntimeAsset("lithium-fabric-0.27.0+mc26.4.jar", "${server.base}/lithium.jar", modHash, mod.size.toLong()), "gvQqBUqZ")),
    )

    private fun serveAll() {
        server.serve("/server.jar", serverJar)
        server.serve("/maven/asm.jar", asm)
        server.serve("/maven/loader.jar", loader)
        server.serve("/lithium.jar", mod)
    }

    private fun assertNoPartialDownloads() {
        Files.walk(root).use { files -> assertTrue(files.noneMatch { it.fileName.toString().endsWith(".part") }) }
    }

    @Test
    fun `installs verified runtimes into the data layout`() {
        serveAll()

        val runtime = installer().install(manifest())

        assertEquals(root / "runtimes" / "server" / "26.4" / "server.jar", runtime.server)
        assertEquals(
            listOf(
                InstalledLibrary("org/ow2/asm/asm/9.10.1/asm-9.10.1.jar", root / "runtimes" / "libraries" / "org" / "ow2" / "asm" / "asm" / "9.10.1" / "asm-9.10.1.jar"),
                InstalledLibrary("net/fabricmc/fabric-loader/0.20.1/fabric-loader-0.20.1.jar", root / "runtimes" / "libraries" / "net" / "fabricmc" / "fabric-loader" / "0.20.1" / "fabric-loader-0.20.1.jar"),
            ),
            runtime.libraries,
        )
        assertEquals(listOf(root / "runtimes" / "lithium" / "mc26.4-0.27.0-fabric" / "lithium-fabric-0.27.0+mc26.4.jar"), runtime.mods)
        assertEquals(root / "runtimes" / "server" / "26.4" / "unpacked", runtime.unpacked)
        assertContentEquals(serverJar, Files.readAllBytes(runtime.server))
        assertContentEquals(asm, Files.readAllBytes(runtime.libraries[0].file))
        assertContentEquals(loader, Files.readAllBytes(runtime.libraries[1].file))
        assertContentEquals(mod, Files.readAllBytes(runtime.mods.single()))
        assertContentEquals(serverJar, Files.readAllBytes(runtime.unpacked / "libraries" / "com" / "example" / "lib.jar"))
        assertFalse(Files.exists(runtime.libraries[0].file.resolveSibling("asm-9.10.1.jar.sha256")))
        assertEquals(RuntimeInstaller.digest(runtime.libraries[1].file, org.libreblock.assets.util.HashTypes.SHA256), Files.readString(runtime.libraries[1].file.resolveSibling("fabric-loader-0.20.1.jar.sha256")))
        assertNoPartialDownloads()
    }

    @Test
    fun `downloads the server, the libraries and the mods at once`() {
        serveAll()
        val mods = CountDownLatch(1)
        server.routes["/lithium.jar"] = { mods.countDown(); FixtureServer.Response(200, mod) }
        server.routes["/server.jar"] = { assertTrue(mods.await(10, TimeUnit.SECONDS)); FixtureServer.Response(200, serverJar) }

        val runtime = installer().install(manifest())

        assertContentEquals(serverJar, Files.readAllBytes(runtime.server))
        assertEquals(1, server.requests("/server.jar"))
    }

    @Test
    fun `reuses installed runtimes without downloading again`() {
        serveAll()
        val installer = installer()

        val first = installer.install(manifest())
        val second = installer.install(manifest())

        assertEquals(first, second)
        assertEquals(4, server.requests.size)
        assertEquals(1, unpacks.get())
    }

    @Test
    fun `downloads a file again when it changed on disk`() {
        serveAll()
        val installer = installer()
        val runtime = installer.install(manifest())
        Files.writeString(runtime.server, "tampered!!")
        Files.writeString(runtime.libraries[0].file, "tampered")
        Files.writeString(runtime.libraries[1].file, "tampered")

        installer.install(manifest())

        assertContentEquals(serverJar, Files.readAllBytes(runtime.server))
        assertContentEquals(asm, Files.readAllBytes(runtime.libraries[0].file))
        assertContentEquals(loader, Files.readAllBytes(runtime.libraries[1].file))
        assertEquals(2, server.requests("/server.jar"))
        assertEquals(2, server.requests("/maven/asm.jar"))
        assertEquals(2, server.requests("/maven/loader.jar"))
    }

    @Test
    fun `deletes and retries a download with the wrong hash`() {
        serveAll()

        assertFailsWith<RuntimeDownloadException> { installer().install(manifest(serverHash = FixtureServer.sha1("other".encodeToByteArray()))) }

        assertEquals(3, server.requests("/server.jar"))
        assertFalse(Files.exists(root / "runtimes" / "server" / "26.4" / "server.jar"))
        assertNoPartialDownloads()
    }

    @Test
    fun `rejects a mod with the wrong sha512`() {
        serveAll()

        assertFailsWith<RuntimeDownloadException> { installer().install(manifest(modHash = FixtureServer.sha512("other".encodeToByteArray()))) }

        assertEquals(3, server.requests("/lithium.jar"))
        assertNoPartialDownloads()
    }

    @Test
    fun `rejects a library with the wrong published hash`() {
        serveAll()

        assertFailsWith<RuntimeDownloadException> { installer().install(manifest(asmHash = FixtureServer.sha512("other".encodeToByteArray()))) }

        assertEquals(3, server.requests("/maven/asm.jar"))
        assertFalse(Files.exists(root / "runtimes" / "libraries" / "org" / "ow2" / "asm" / "asm" / "9.10.1" / "asm-9.10.1.jar"))
    }

    @Test
    fun `unpacks the server once per server jar`() {
        serveAll()
        val installer = installer()
        val runtime = installer.install(manifest())
        Files.delete(runtime.unpacked / ".complete")

        installer.install(manifest())

        assertEquals(2, unpacks.get())
        assertEquals(FixtureServer.sha1(serverJar), Files.readString(runtime.unpacked / ".complete"))
        assertFailsWith<RuntimeVerificationException> {
            RuntimeInstaller(root / "other", RuntimeHttp(retryDelay = Duration.ZERO)) { _, _ -> }.unpack(runtime.server, manifest())
        }
    }

    @Test
    fun `succeeds when a retry gets the right file`() {
        serveAll()
        val calls = AtomicInteger()
        server.routes["/server.jar"] = { FixtureServer.Response(200, if (calls.incrementAndGet() == 1) "corrupt!!!".encodeToByteArray() else serverJar) }

        val runtime = installer().install(manifest())

        assertContentEquals(serverJar, Files.readAllBytes(runtime.server))
        assertEquals(2, server.requests("/server.jar"))
    }

    @Test
    fun `retries transient http errors`() {
        serveAll()
        val calls = AtomicInteger()
        server.routes["/server.jar"] = { if (calls.incrementAndGet() == 1) FixtureServer.Response(503) else FixtureServer.Response(200, serverJar) }

        installer().install(manifest())

        assertEquals(2, server.requests("/server.jar"))
    }

    @Test
    fun `does not retry permanent http errors`() {
        serveAll()
        server.routes["/server.jar"] = { FixtureServer.Response(404) }

        assertFailsWith<RuntimeDownloadException> { installer().install(manifest()) }

        assertEquals(1, server.requests("/server.jar"))
        assertFalse(Files.exists(root / "runtimes" / "server" / "26.4" / "server.jar"))
    }

    @Test
    fun `keeps directory names inside the runtime folder`() {
        assertEquals("_", RuntimeInstaller.directoryName(".."))
        assertEquals("a_b", RuntimeInstaller.directoryName("a/b"))
        assertEquals("mc26.4-0.27.0+fabric", RuntimeInstaller.directoryName("mc26.4-0.27.0+fabric"))
    }

    @Test
    fun `saves and loads the manifest`() {
        val manifest = manifest()
        RuntimeManifest.save(manifest, root)

        assertEquals(manifest, RuntimeManifest.load(root, "26.4"))
        assertEquals(null, RuntimeManifest.load(root, "26.5"))
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("server.jar", "http://example.org/server.jar") }
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("../server.jar", "https://example.org/server.jar") }
        assertFailsWith<IllegalArgumentException> { RuntimeAsset("server.jar", "https://example.org/server.jar", "abc") }
        assertFailsWith<IllegalArgumentException> { RuntimeManifest.Library("a:b:1", "a/../b.jar", RuntimeAsset("b.jar", "https://example.org/b.jar")) }
    }

    /** A disk that fills up while the server unpacks. */
    @Test
    fun `an unpacking that failed leaves only its log`() {
        serveAll()
        val runtime = installer().install(manifest())
        val other = root / "other"
        val failing = RuntimeInstaller(other, RuntimeHttp(retryDelay = Duration.ZERO)) { _, target ->
            Files.writeString(target / "unpack.log", "No space left on device")
            Files.write(Files.createDirectories(target / "libraries" / "com") / "lib.jar", ByteArray(100))
            throw java.io.IOException("No space left on device")
        }
        assertFailsWith<java.io.IOException> { failing.unpack(runtime.server, manifest()) }
        assertEquals(listOf("unpack.log"), Files.list(other / "runtimes" / "server" / "26.4" / "unpacked").use { files -> files.map { it.fileName.toString() }.toList() })
    }
}
