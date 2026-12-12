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
import org.junit.jupiter.api.Test
import org.libreblock.assets.util.HashTypes
import java.nio.file.Files
import java.time.Instant
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RuntimeSourcesTest {
    private val server = FixtureServer()

    @AfterEach
    fun teardown() = server.close()

    private fun text(name: String, values: Map<String, String> = emptyMap()) = server.fixture(name, values).decodeToString()

    @Test
    fun `finds the version json in the manifest`() {
        val version = GameServerSource.version(text("version_manifest_v2.json", mapOf("version_sha1" to "3a6156214e8e872d28b5b9e8a0ec6d668db7508c")), "26.4")

        assertEquals("${server.base}/v1/packages/3a6156214e8e872d28b5b9e8a0ec6d668db7508c/26.4.json", version.url)
        assertEquals("3a6156214e8e872d28b5b9e8a0ec6d668db7508c", version.hash)
        assertEquals(HashTypes.SHA1, version.hashType)
    }

    @Test
    fun `rejects a version missing from the manifest`() {
        assertFailsWith<RuntimeDownloadException> { GameServerSource.version(text("version_manifest_v2.json"), "1.0") }
    }

    @Test
    fun `reads the server download and the java version`() {
        val release = GameServerSource.release(text("26.4.json", mapOf("server_sha1" to "61082a6d523bb729ae1e775a0c3c74bdee576c27", "server_size" to "64185881")))

        assertEquals("26.4", release.version)
        assertEquals(25, release.java)
        assertEquals("server.jar", release.server.name)
        assertEquals("${server.base}/v1/objects/61082a6d523bb729ae1e775a0c3c74bdee576c27/server.jar", release.server.url)
        assertEquals("61082a6d523bb729ae1e775a0c3c74bdee576c27", release.server.hash)
        assertEquals(64185881, release.server.size)
    }

    @Test
    fun `rejects a version without a server or java version`() {
        assertFailsWith<RuntimeDownloadException> { GameServerSource.release("""{"id":"26.4","downloads":{},"javaVersion":{"majorVersion":25}}""") }
        assertFailsWith<RuntimeDownloadException> { GameServerSource.release("""{"id":"26.4","downloads":{"server":{"sha1":"61082a6d523bb729ae1e775a0c3c74bdee576c27","url":"https://example.org/server.jar"}}}""") }
    }

    @Test
    fun `picks the newest stable fabric loader and installer`() {
        assertEquals("0.20.1", FabricSource.newestLoader(text("fabric_loader.json")))
        assertEquals("1.1.2", FabricSource.newestInstaller(text("fabric_installer.json")))
        assertNull(FabricSource.newestLoader("[]"))
        assertNull(FabricSource.newestInstaller("""[{"version":"1.2.0-beta.1","stable":false}]"""))
    }

    @Test
    fun `builds the fabric server jar endpoint`() {
        val launcher = FabricSource.launcher("https://meta.fabricmc.net", "26.4", "0.20.1", "1.1.2")

        assertEquals("https://meta.fabricmc.net/v2/versions/loader/26.4/0.20.1/1.1.2/server/jar", launcher.url)
        assertEquals("fabric-server-mc.26.4-loader.0.20.1-launcher.1.1.2.jar", launcher.name)
        assertNull(launcher.hash)
        assertEquals("https://meta.fabricmc.net/v2/versions/loader/26.4", FabricSource.loaders("https://meta.fabricmc.net", "26.4").toString())
        assertEquals("https://meta.fabricmc.net/v2/versions/installer", FabricSource.installers("https://meta.fabricmc.net").toString())
    }

    @Test
    fun `verifies the launcher's install properties`() {
        val jar = Files.createTempFile("libreblock-launcher", ".jar")
        try {
            Files.write(jar, FixtureServer.launcherJar())
            FabricSource.verifyLauncher(jar, "26.4", "0.20.1")

            assertFailsWith<RuntimeVerificationException> { FabricSource.verifyLauncher(jar, "26.3", "0.20.1") }
            assertFailsWith<RuntimeVerificationException> { FabricSource.verifyLauncher(jar, "26.4", "0.20.0") }
            Files.write(jar, FixtureServer.launcherJar(mainClass = false))
            assertFailsWith<RuntimeVerificationException> { FabricSource.verifyLauncher(jar, "26.4", "0.20.1") }
            Files.writeString(jar, "<html>not a jar</html>")
            assertFailsWith<RuntimeVerificationException> { FabricSource.verifyLauncher(jar, "26.4", "0.20.1") }
        } finally {
            Files.deleteIfExists(jar)
        }
    }

    @Test
    fun `builds the modrinth queries`() {
        assertEquals(
            "https://api.modrinth.com/v2/project/lithium/version?loaders=%5B%22fabric%22%5D&game_versions=%5B%2226.4%22%5D",
            ModrinthSource.versions(ModrinthSource.API, "lithium", "26.4").toString(),
        )
        assertEquals("https://api.modrinth.com/v2/version/PinVer01", ModrinthSource.version(ModrinthSource.API, "PinVer01").toString())
    }

    @Test
    fun `selects the newest listed fabric release for the game version`() {
        val version = ModrinthSource.select(text("modrinth_lithium.json"), "26.4")!!

        assertEquals("LiRel002", version.id)
        assertEquals("gvQqBUqZ", version.project)
        assertEquals("mc26.4-0.27.0-fabric", version.number)
        assertEquals(Instant.parse("2026-12-08T16:30:23.991630Z"), version.published)
        assertEquals("lithium-fabric-0.27.0+mc26.4.jar", version.file.name)
        assertEquals("${server.base}/data/lithium-fabric-0.27.0+mc26.4.jar", version.file.url)
        assertEquals("d".repeat(128), version.file.hash)
        assertEquals(HashTypes.SHA512, version.file.hashType)
        assertEquals(922379, version.file.size)
        assertEquals(listOf(ModrinthVersion.Dependency("DepProj1", null), ModrinthVersion.Dependency("PinProj1", "PinVer01")), version.dependencies)
    }

    @Test
    fun `finds no release for another game version or an empty list`() {
        assertNull(ModrinthSource.select(text("modrinth_lithium.json"), "26.5"))
        assertNull(ModrinthSource.select(text("modrinth_empty.json"), "26.4"))
        assertEquals("LiRel001", ModrinthSource.select(text("modrinth_lithium.json"), "26.3")?.id)
    }

    @Test
    fun `skips files without a sha512`() {
        val json = text("modrinth_dependency.json").replace("\"sha512\"", "\"sha256\"")
        assertNull(ModrinthSource.select(json, "26.4"))
    }

    @Test
    fun `parses a single version`() {
        val version = ModrinthSource.parse(text("modrinth_pinned.json"))!!

        assertEquals("PinVer01", version.id)
        assertEquals("pinned-1.0.0.jar", version.file.name)
        assertTrue(version.dependencies.single().project == "gvQqBUqZ")
    }
}
