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
    private val launcherJar = FixtureServer.launcherJar()
    private val mod = "mod jar".encodeToByteArray()

    @BeforeEach
    fun setup() {
        root = Files.createTempDirectory("libreblock-installer")
    }

    @AfterEach
    fun teardown() {
        server.close()
        root.toFile().deleteRecursively()
    }

    private fun installer() = RuntimeInstaller(root, RuntimeHttp(retryDelay = Duration.ZERO))

    private fun manifest(serverHash: String = FixtureServer.sha1(serverJar), modHash: String = FixtureServer.sha512(mod)) = RuntimeManifest(
        gameVersion = "26.4",
        java = 25,
        server = RuntimeAsset("server.jar", "${server.base}/server.jar", serverHash, serverJar.size.toLong()),
        fabric = RuntimeManifest.Fabric("0.20.1", "1.1.2", RuntimeAsset("fabric-server-mc.26.4-loader.0.20.1-launcher.1.1.2.jar", "${server.base}/launcher.jar")),
        mods = listOf(RuntimeManifest.Mod("lithium", "mc26.4-0.27.0-fabric", RuntimeAsset("lithium-fabric-0.27.0+mc26.4.jar", "${server.base}/lithium.jar", modHash, mod.size.toLong()), "gvQqBUqZ")),
    )

    private fun serveAll() {
        server.serve("/server.jar", serverJar)
        server.serve("/launcher.jar", launcherJar)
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
        assertEquals(root / "runtimes" / "fabric" / "0.20.1" / "fabric-server-mc.26.4-loader.0.20.1-launcher.1.1.2.jar", runtime.launcher)
        assertEquals(listOf(root / "runtimes" / "lithium" / "mc26.4-0.27.0-fabric" / "lithium-fabric-0.27.0+mc26.4.jar"), runtime.mods)
        assertContentEquals(serverJar, Files.readAllBytes(runtime.server))
        assertContentEquals(launcherJar, Files.readAllBytes(runtime.launcher))
        assertContentEquals(mod, Files.readAllBytes(runtime.mods.single()))
        assertEquals(RuntimeInstaller.digest(runtime.launcher, org.libreblock.assets.util.HashTypes.SHA256), Files.readString(runtime.launcher.resolveSibling("${runtime.launcher.fileName}.sha256")))
        assertNoPartialDownloads()
    }

    @Test
    fun `reuses installed runtimes without downloading again`() {
        serveAll()
        val installer = installer()

        val first = installer.install(manifest())
        val second = installer.install(manifest())

        assertEquals(first, second)
        assertEquals(3, server.requests.size)
    }

    @Test
    fun `downloads a file again when it changed on disk`() {
        serveAll()
        val installer = installer()
        val runtime = installer.install(manifest())
        Files.writeString(runtime.server, "tampered!!")
        Files.writeString(runtime.launcher, "tampered")

        installer.install(manifest())

        assertContentEquals(serverJar, Files.readAllBytes(runtime.server))
        assertContentEquals(launcherJar, Files.readAllBytes(runtime.launcher))
        assertEquals(2, server.requests("/server.jar"))
        assertEquals(2, server.requests("/launcher.jar"))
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
    fun `rejects a launcher for another game version`() {
        serveAll()
        server.serve("/launcher.jar", FixtureServer.launcherJar(game = "26.3"))

        assertFailsWith<RuntimeDownloadException> { installer().install(manifest()) }

        assertEquals(3, server.requests("/launcher.jar"))
        assertFalse(Files.exists(root / "runtimes" / "fabric" / "0.20.1" / "fabric-server-mc.26.4-loader.0.20.1-launcher.1.1.2.jar"))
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
    }
}
