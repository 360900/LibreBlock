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

import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.ConnectException
import java.net.URI
import java.nio.channels.ClosedChannelException
import java.nio.channels.UnresolvedAddressException
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class RuntimeResolverTest {
    private val server = FixtureServer()
    private val http = RuntimeHttp(retryDelay = Duration.ZERO)
    private lateinit var root: Path
    private var serverJar = "server jar".encodeToByteArray()

    @BeforeEach
    fun setup() {
        root = Files.createTempDirectory("libreblock-resolver")
        val version = server.fixture("26.4.json", mapOf("server_sha1" to FixtureServer.sha1(serverJar), "server_size" to serverJar.size.toString()))
        val versionSha1 = FixtureServer.sha1(version)
        server.serve("/mc/game/version_manifest_v2.json", server.fixture("version_manifest_v2.json", mapOf("version_sha1" to versionSha1)))
        server.serve("/v1/packages/$versionSha1/26.4.json", version)
        server.serve("/v2/versions/loader/26.4", server.fixture("fabric_loader.json"))
        server.serve("/v2/versions/loader/26.4/0.20.1/server/json", server.fixture("fabric_profile.json", ASM))
        server.serve("/modrinth/project/lithium/version", server.fixture("modrinth_lithium.json"))
        server.serve("/modrinth/project/DepProj1/version", server.fixture("modrinth_dependency.json"))
        server.serve("/modrinth/version/PinVer01", server.fixture("modrinth_pinned.json"))
        server.serve("/modrinth/project/ferrite-core/version", server.fixture("modrinth_empty.json"))
    }

    @AfterEach
    fun teardown() {
        server.close()
        root.toFile().deleteRecursively()
    }

    private fun resolver(projects: List<String> = RuntimeResolver.MODS) = RuntimeResolver(
        http = http,
        projects = projects,
        versionManifest = "${server.base}/mc/game/version_manifest_v2.json",
        fabricMeta = server.base,
        modrinth = "${server.base}/modrinth",
        clock = { 1234L },
    )

    @Test
    fun `resolves the server, fabric and the mods with their required dependencies`() {
        val manifest = resolver().resolve("26.4")

        assertEquals("26.4", manifest.gameVersion)
        assertEquals(25, manifest.java)
        assertEquals(FixtureServer.sha1(serverJar), manifest.server.hash)
        assertEquals("0.20.1", manifest.fabric.loader)
        assertEquals("net.fabricmc.loader.impl.launch.knot.KnotServer", manifest.fabric.mainClass)
        assertEquals(listOf("org.ow2.asm:asm:9.10.1", "net.fabricmc:fabric-loader:0.20.1"), manifest.fabric.libraries.map { it.name })
        assertEquals(listOf("lithium", "DepProj1", "PinProj1"), manifest.mods.map { it.project })
        assertEquals(listOf("mc26.4-0.27.0-fabric", "2.1.0", "1.0.0"), manifest.mods.map { it.version })
        assertEquals(listOf("gvQqBUqZ", "DepProj1", "PinProj1"), manifest.mods.map { it.id })
        assertEquals(listOf("ferrite-core"), manifest.missing)
        assertEquals(1234L, manifest.checked)
        assertEquals("26.4+fabric.0.20.1", manifest.serverVersion)
        val query = server.requests.first { it.path == "/modrinth/project/lithium/version" }.query
        assertTrue("loaders=[\"fabric\"]" in query && "game_versions=[\"26.4\"]" in query, query)
        assertEquals(0, server.requests("/maven/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar"))
    }

    @Test
    fun `asks the server, fabric and mod sources at once`() {
        val asked = CountDownLatch(2)
        val manifest = server.routes["/mc/game/version_manifest_v2.json"]!!
        val loaders = server.routes["/v2/versions/loader/26.4"]!!
        val lithium = server.routes["/modrinth/project/lithium/version"]!!
        server.routes["/v2/versions/loader/26.4"] = { asked.countDown(); loaders() }
        server.routes["/modrinth/project/lithium/version"] = { asked.countDown(); lithium() }
        server.routes["/mc/game/version_manifest_v2.json"] = { assertTrue(asked.await(10, TimeUnit.SECONDS)); manifest() }

        assertEquals("0.20.1", resolver().resolve("26.4").fabric.loader)
        assertEquals(1, server.requests("/mc/game/version_manifest_v2.json"))
    }

    @Test
    fun `leaves out a mod whose required dependency has no release`() {
        server.serve("/modrinth/project/DepProj1/version", server.fixture("modrinth_empty.json"))

        val manifest = resolver().resolve("26.4")

        assertTrue(manifest.mods.isEmpty())
        assertEquals(listOf("lithium", "ferrite-core"), manifest.missing)
    }

    @Test
    fun `rejects a version json with the wrong sha1`() {
        val versionSha1 = FixtureServer.sha1(server.fixture("26.4.json", mapOf("server_sha1" to FixtureServer.sha1(serverJar), "server_size" to serverJar.size.toString())))
        server.serve("/v1/packages/$versionSha1/26.4.json", "{\"id\":\"26.4\"}".encodeToByteArray())

        assertFailsWith<RuntimeDownloadException> { resolver().resolve("26.4") }
        assertEquals(3, server.requests("/v1/packages/$versionSha1/26.4.json"))
    }

    @Test
    fun `fails without a stable loader`() {
        server.serve("/v2/versions/loader/26.4", "[]".encodeToByteArray())

        assertFailsWith<RuntimeDownloadException> { resolver().resolve("26.4") }
    }

    @Test
    fun `reuses the installed runtime unless updates are due`() {
        var now = 1234L
        var updates = false
        val runtime = FabricRuntime(root, http, RuntimeInstaller(root, http), resolver(), { updates }, { now })
        val manifest = runtime.resolve("26.4")
        RuntimeManifest.save(manifest, root)
        server.requests.clear()

        assertEquals(manifest, runtime.resolve("26.4"))
        assertEquals(listOf("/modrinth/project/ferrite-core/version"), server.requests.map { it.path })
        server.requests.clear()

        updates = true
        now += 60_000
        assertEquals(manifest, runtime.resolve("26.4"))
        assertEquals(listOf("/modrinth/project/ferrite-core/version"), server.requests.map { it.path })

        now += 25L * 60 * 60 * 1000
        server.routes.clear()
        assertEquals(manifest, runtime.resolve("26.4"))
        assertTrue(server.requests.isNotEmpty())
        assertNotEquals(null, RuntimeManifest.load(root, "26.4"))
        assertEquals(null, RuntimeManifest.load(root, "26.3"))
    }

    @Test
    fun `checks a missing mod again at each start`() {
        val runtime = FabricRuntime(root, http, RuntimeInstaller(root, http), resolver(), { false }, { 1234L })
        val manifest = runtime.resolve("26.4")
        RuntimeManifest.save(manifest, root)

        server.routes.clear()
        assertEquals(manifest, runtime.resolve("26.4"))

        server.serve("/modrinth/project/ferrite-core/version", server.fixture("modrinth_dependency.json"))
        val found = runtime.resolve("26.4")
        assertEquals(emptyList(), found.missing)
        assertEquals(manifest.mods, found.mods)
        assertEquals(manifest.checked, found.checked)

        RuntimeManifest.save(manifest.copy(missing = emptyList()), root)
        server.requests.clear()
        runtime.resolve("26.4")
        assertEquals(0, server.requests.size)
    }

    @Test
    fun `a failed download names its reason`() {
        // as the HTTP client reports them: without a message, the reason among the causes
        fun reason(cause: Throwable) = RuntimeHttp().reason(URI.create("https://files.invalid/list.json"), ConnectException().apply { initCause(cause) }).english
        assertEquals("unknown host files.invalid", reason(ConnectException().apply { initCause(UnresolvedAddressException()) }))
        assertEquals("ClosedChannelException", reason(ClosedChannelException()))
        assertEquals("no route", reason(IOException("no route")))
    }

    private companion object {
        val ASM_JAR = "asm jar".encodeToByteArray()
        val ASM = mapOf(
            "asm_sha1" to FixtureServer.sha1(ASM_JAR),
            "asm_sha256" to FixtureServer.sha256(ASM_JAR),
            "asm_sha512" to FixtureServer.sha512(ASM_JAR),
            "asm_size" to ASM_JAR.size.toString(),
        )
    }
}
