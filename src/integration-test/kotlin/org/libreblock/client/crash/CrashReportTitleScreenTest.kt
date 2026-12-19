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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.LibreBlockSIT
import org.libreblock.client.Client
import org.libreblock.client.ClientProcessChild
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.sound.OpenALBackend
import org.libreblock.gui.rendering.sound.SoundBackend
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.nio.ByteBuffer
import java.nio.file.Files
import java.util.concurrent.CompletableFuture

/** A crash on the title screen, without a session, still reports the selected language and the sound cache and stops all sounds. */
@Test(groups = ["rendering"], singleThreaded = true)
class CrashReportTitleScreenTest {

    private class Backend : SoundBackend {
        override val running = true
        override fun acquire(stream: Boolean) = null
        override fun service() = Unit
        override fun releaseAll() = Unit
        override fun listener(position: Vec3d, forward: Vec3f, up: Vec3f) = Unit
    }

    fun `title screen crash has language and sound cache`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        val profiles = createProfiles()
        profiles.eros.general.language = "fr_fr"
        val client = Client(profiles)
        var audio: AudioPlayer? = null
        try {
            client.start(audio = false, assets = false)
            val backend = Backend()
            audio = AudioPlayer(client.rendering).apply { engine.backend = backend }
            cache(audio.backend, 2048)
            client.rendering.audioPlayer = audio

            val section = CrashReportSection("System Details")
            ClientCrashes.clientDetails(section, client)
            assertEquals(section["Current Language"], "fr_fr")
            assertEquals(section["Sound Cache"], "2048 bytes in 1 buffers")
        } finally {
            client.rendering.audioPlayer = null
            client.stop()
            audio?.exit()
        }
    }

    /** The crash sequence ends the process, so it runs in a child: sounds stop after the report was written and before the shutdown. */
    fun `title screen crash stops all sounds`() {
        val home = Files.createTempDirectory("libreblock-title-crash")
        try {
            val (code, output) = ClientProcessChild.run("crash", home)
            assertEquals(code, 255, output)
            val report = home.resolve("report.txt").toFile().readText()
            assertTrue("Title screen test crash" in report, report)
            assertTrue("#@!@# Game crashed! Crash report saved to: #@!@#" in report, report)
            val crashing = output.indexOf("crashing")
            assertTrue(crashing >= 0 && output.indexOf("sounds stopped, shutting down: false", crashing) > crashing, output)
        } finally {
            home.toFile().deleteRecursively()
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun cache(backend: OpenALBackend, bytes: Int) {
        val type = Class.forName("${OpenALBackend::class.java.name}\$StaticBuffer")
        val buffer = type.getDeclaredConstructor(Int::class.java, Int::class.java, ByteBuffer::class.java).apply { isAccessible = true }.newInstance(1, 44100, ByteBuffer.allocate(bytes))
        val buffers = OpenALBackend::class.java.getDeclaredField("buffers").apply { isAccessible = true }.get(backend) as MutableMap<Any, CompletableFuture<Any?>>
        synchronized(buffers) { buffers[minecraft("test")] = CompletableFuture.completedFuture(buffer) }
    }
}
