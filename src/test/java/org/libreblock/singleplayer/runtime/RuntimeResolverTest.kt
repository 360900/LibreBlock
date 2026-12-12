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
import java.nio.file.Files
import java.nio.file.Path
import java.time.Duration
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
        server.serve("/v2/versions/installer", server.fixture("fabric_installer.json"))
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
        assertEquals("1.1.2", manifest.fabric.installer)
        assertEquals("${server.base}/v2/versions/loader/26.4/0.20.1/1.1.2/server/jar", manifest.fabric.launcher.url)
        assertEquals(listOf("lithium", "DepProj1", "PinProj1"), manifest.mods.map { it.project })
        assertEquals(listOf("mc26.4-0.27.0-fabric", "2.1.0", "1.0.0"), manifest.mods.map { it.version })
        assertEquals(listOf("gvQqBUqZ", "DepProj1", "PinProj1"), manifest.mods.map { it.id })
        assertEquals(listOf("ferrite-core"), manifest.missing)
        assertEquals(1234L, manifest.checked)
        assertEquals("26.4+fabric.0.20.1", manifest.serverVersion)
        val query = server.requests.first { it.path == "/modrinth/project/lithium/version" }.query
        assertTrue("loaders=[\"fabric\"]" in query && "game_versions=[\"26.4\"]" in query, query)
        assertEquals(0, server.requests("/v2/versions/loader/26.4/0.20.1/1.1.2/server/jar"))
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
        assertEquals(0, server.requests.size)

        updates = true
        now += 60_000
        assertEquals(manifest, runtime.resolve("26.4"))
        assertEquals(0, server.requests.size)

        now += 25L * 60 * 60 * 1000
        server.routes.clear()
        assertEquals(manifest, runtime.resolve("26.4"))
        assertTrue(server.requests.isNotEmpty())
        assertNotEquals(null, RuntimeManifest.load(root, "26.4"))
        assertEquals(null, RuntimeManifest.load(root, "26.3"))
    }
}
