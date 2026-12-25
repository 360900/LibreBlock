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
package org.libreblock.gui.rendering.textures

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import javax.imageio.ImageIO

/** An image that only ImageIO can decode is read from memory: a cache file on the disk needs a shutdown hook, which a closing client refuses. */
class TextureCacheTest {

    private fun image(): ByteArray {
        val image = BufferedImage(3, 2, BufferedImage.TYPE_USHORT_GRAY)
        image.raster.setSample(1, 1, 0, 0xFFFF)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    @Test
    fun `a texture is read while the program ends`(@TempDir dir: Path) {
        val file = Files.write(dir.resolve("image.png"), image())
        val output = dir.resolve("output").toFile()
        val java = File(System.getProperty("java.home"), "bin/java").path
        val process = ProcessBuilder(java, "-Djava.awt.headless=true", "-Djava.io.tmpdir=$dir", "-cp", System.getProperty("java.class.path"), Child::class.java.name, file.toString())
            .redirectErrorStream(true).redirectOutput(output).start()
        try {
            assertEquals(true, process.waitFor(60, TimeUnit.SECONDS))
        } finally {
            process.destroyForcibly()
        }
        assertEquals("read 3x2", output.readText().trim().lines().last())
    }

    object Child {
        @JvmStatic
        fun main(args: Array<String>) {
            val bytes = Files.readAllBytes(Path.of(args[0]))
            Runtime.getRuntime().addShutdownHook(Thread {
                val line = try {
                    (ByteArrayInputStream(bytes).readTexture(RGBA8Buffer).size).let { size: Vec2i -> "read ${size.x}x${size.y}" }
                } catch (error: Throwable) {
                    error.toString()
                }
                println(line)
            })
        }
    }
}
