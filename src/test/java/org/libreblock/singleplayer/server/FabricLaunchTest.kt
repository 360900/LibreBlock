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


package org.libreblock.singleplayer.server

import org.junit.jupiter.api.Test
import org.libreblock.data.language.OwnText
import org.libreblock.gui.rendering.gui.gui.screen.spec.WorldListSpec.Upgrade
import org.libreblock.singleplayer.process.WorldUpgrade
import org.libreblock.singleplayer.runtime.InstalledLibrary
import org.libreblock.singleplayer.runtime.InstalledRuntime
import org.libreblock.singleplayer.runtime.RuntimeAsset
import org.libreblock.singleplayer.runtime.RuntimeManifest
import java.io.File
import java.nio.file.Path
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FabricLaunchTest {

    @Test
    fun `takes the management port from the listening line only`() {
        assertEquals(25585, FabricServer.listening("[20:17:42] [main/INFO]: Json-RPC Management connection listening on 127.0.0.1:25585", "127.0.0.1"))
        assertNull(FabricServer.listening("[20:17:42] [main/INFO]: Starting json RPC server on 127.0.0.1:25585", "127.0.0.1"))
        assertEquals(41234, FabricServer.listening("Json-RPC Management connection listening on localhost:41234", "localhost"))
        assertEquals(25585, FabricServer.listening("Json-RPC Management connection listening on ::1:25585", "::1"))
        assertNull(FabricServer.listening("Json-RPC Management connection listening on 0.0.0.0:25585", "127.0.0.1"))
        assertNull(FabricServer.listening("Json-RPC Management connection listening on 127.0.0.1:", "127.0.0.1"))
    }

    @Test
    fun `shows world upgrade progress as a percentage`() {
        val vectors = mapOf(0.0f to 0, 0.009f to 0, 0.01f to 1, 0.25f to 25, 0.5f to 50, 0.6f to 60, 1.0f to 100, 1.5f to 100, Float.NaN to 0)
        for ((progress, expected) in vectors) {
            assertEquals("Upgrading the world: $expected%", FabricServer.upgrading(WorldUpgrade(progress)).english)
        }
        for (step in 0..1000) assertEquals(OwnText("singleplayer.progress.upgrading.percent", Upgrade.percentage(step / 1000.0f)), FabricServer.upgrading(WorldUpgrade(step / 1000.0f)))
        assertEquals("Upgrading the world", FabricServer.upgrading(null).english)
        assertEquals("Upgrading the world: 25%, stopping afterwards", FabricServer.upgrading(WorldUpgrade(0.25f), stopping = true).english)
    }

    @Test
    fun `launches the fabric main class with the world's libraries`() {
        val library = RuntimeAsset("asm-9.10.1.jar", "https://maven.example/asm-9.10.1.jar")
        val manifest = RuntimeManifest(
            gameVersion = "26.4",
            java = 25,
            server = RuntimeAsset("server.jar", "https://example.org/server.jar"),
            fabric = RuntimeManifest.Fabric("0.20.1", "net.fabricmc.loader.impl.launch.knot.KnotServer", listOf("-XX:+UnlockDiagnosticVMOptions"), listOf(RuntimeManifest.Library("org.ow2.asm:asm:9.10.1", "org/ow2/asm/asm/9.10.1/asm-9.10.1.jar", library))),
        )
        val runtime = InstalledRuntime(manifest, Path.of("server.jar"), Path.of("unpacked"), listOf(InstalledLibrary("org/ow2/asm/asm/9.10.1/asm-9.10.1.jar", Path.of("asm.jar")), InstalledLibrary("b/b.jar", Path.of("b.jar"))), emptyList())
        val config = ServerConfig(port = 25601, managementPort = 25602, player = "Player")

        assertEquals(
            listOf(
                "java", "-Xmx2048M", "-XX:+UnlockDiagnosticVMOptions", "-XX:ErrorFile=logs/hs_err_pid%p.log", "-Dfabric.gameJarPath=.fabric/server/26.4-server.jar",
                "-cp", "libraries/org/ow2/asm/asm/9.10.1/asm-9.10.1.jar${File.pathSeparator}libraries/b/b.jar",
                "net.fabricmc.loader.impl.launch.knot.KnotServer", "--nogui", "--universe", ".", "--world", "world",
            ),
            FabricServer.command(runtime, config, 2048, Path.of("java")),
        )
        val emoji = FabricServer.command(runtime, config, 2048, Path.of("java"), ClassArchive(Path.of("cds"), "key"), Path.of("worlds", "\uD83D\uDE00 x"))
        assertEquals(listOf("asm.jar", "b.jar").joinToString(File.pathSeparator) { Path.of(it).toAbsolutePath().toString() }, emoji[emoji.indexOf("-cp") + 1])
        assertEquals(emptyList(), emoji.filter { "cds" in it })
        assertEquals(FabricServer.command(runtime, config, 2048, Path.of("java")), FabricServer.command(runtime, config, 2048, Path.of("java"), directory = Path.of("worlds", "\u4E16\u754C")))
        val archive = ClassArchive(Path.of("cds"), "key")
        val command = FabricServer.command(runtime, config, 2048, Path.of("java"), archive)
        assertEquals(listOf("java", "-Xmx2048M", "-XX:+UnlockDiagnosticVMOptions") + archive.options() + "-XX:ErrorFile=logs/hs_err_pid%p.log" + "-Dfabric.gameJarPath=.fabric/server/26.4-server.jar", command.take(6))
        assertEquals(listOf("-Xmx2048M", "-XX:+UnlockDiagnosticVMOptions"), FabricServer.options(runtime, 2048))
    }
}
