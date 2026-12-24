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

package org.libreblock.gui.rendering.util

import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import java.awt.image.BufferedImage
import java.nio.file.Files
import java.nio.file.Path
import java.time.LocalDateTime
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import javax.imageio.ImageIO
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class ScreenshotTest {

    @Test
    fun `collision naming skips existing files starting at _2`(@TempDir dir: Path) {
        val time = LocalDateTime.of(2026, 12, 11, 2, 35, 58)
        val first = ScreenshotTaker.nextFile(dir, time)
        assertEquals("2026-12-11_02.35.58.png", first.name)

        val second = ScreenshotTaker.nextFile(dir, time)
        assertEquals("2026-12-11_02.35.58_2.png", second.name)

        val third = ScreenshotTaker.nextFile(dir, time)
        assertEquals("2026-12-11_02.35.58_3.png", third.name)
    }

    @Test
    fun `downscale 2 averages rgb with truncation flips vertically and sets alpha 255`(@TempDir dir: Path) {
        val buffer = RGBA8Buffer(Vec2i(4, 4))
        buffer.setRGBA(0, 0, 10, 0, 0, 128)
        buffer.setRGBA(1, 0, 20, 0, 0, 128)
        buffer.setRGBA(0, 1, 30, 0, 0, 128)
        buffer.setRGBA(1, 1, 41, 0, 0, 128)

        val image = ScreenshotTaker.convert(buffer, downscale = 2)
        assertEquals(2, image.width)
        assertEquals(2, image.height)

        val out = dir.resolve("downscaled.png").toFile()
        ScreenshotTaker.encodePng(out, image)

        val decoded = ImageIO.read(out)
        assertEquals(2, decoded.width)
        assertEquals(2, decoded.height)
        assertTrue(decoded.colorModel.hasAlpha())

        val argb = decoded.getRGB(0, 1)
        assertEquals(255, (argb ushr 24) and 0xFF)
        assertEquals(25, (argb ushr 16) and 0xFF)
        assertEquals(0, (argb ushr 8) and 0xFF)
        assertEquals(0, argb and 0xFF)
    }

    @Test
    fun `downscale 1 flips rows and forces alpha to 255`() {
        val buffer = RGBA8Buffer(Vec2i(2, 2))
        buffer.setRGBA(0, 0, 11, 22, 33, 0)
        buffer.setRGBA(1, 1, 44, 55, 66, 77)

        val image = ScreenshotTaker.convert(buffer, downscale = 1)
        assertEquals(0xFF0B1621.toInt(), image.getRGB(0, 1))
        assertEquals(0xFF2C3742.toInt(), image.getRGB(1, 0))
    }

    @Test
    fun `rejects non divisible dimensions and clamps huge encoded height`() {
        val buffer = RGBA8Buffer(Vec2i(3, 4))
        assertFailsWith<IllegalArgumentException> {
            ScreenshotTaker.convert(buffer, downscale = 2)
        }
        assertEquals(Int.MAX_VALUE / 65536 / 4, ScreenshotTaker.clampedEncodedHeight(65536, 16384))
        assertEquals(1080, ScreenshotTaker.clampedEncodedHeight(1920, 1080))
    }

    @Test
    fun `feedback chat messages use screenshot translations and underlined open file link`(@TempDir dir: Path) {
        val translator = LanguageFile(
            "en_us",
            "minecraft",
            mutableMapOf(
                "screenshot.success" to "Saved screenshot as %s",
                "screenshot.failure" to "Couldn't save screenshot: %s",
            ),
        )
        val file = dir.resolve("2026-12-11_02.35.58_3.png").toFile()
        val success = ScreenshotTaker.successMessage(translator, file)
        assertEquals("Saved screenshot as 2026-12-11_02.35.58_3.png", success.message)

        val link = (success as? BaseComponent)?.parts?.filterIsInstance<TextComponent>()?.find { it.message == file.name }
        assertNotNull(link)
        assertTrue(FormattingCodes.UNDERLINED in link.formatting)
        assertEquals(OpenFileClickEvent(file.absoluteFile), link.clickEvent)

        val failure = ScreenshotTaker.failureMessage(translator, "disk full")
        assertEquals("Couldn't save screenshot: disk full", failure.message)
    }

    @Test
    fun `thumbnail retries at most once per second`() {
        assertFalse(ScreenshotTaker.thumbnailDue(done = false, lastAttemptMs = 9_500L, nowMs = 10_000L))
        assertTrue(ScreenshotTaker.thumbnailDue(done = false, lastAttemptMs = 9_000L, nowMs = 10_000L))
        assertFalse(ScreenshotTaker.thumbnailDue(done = true, lastAttemptMs = 0L, nowMs = 10_000L))
    }

    @Test
    fun `world thumbnail center crops to square and resizes to 64x64`() {
        val buffer = RGBA8Buffer(Vec2i(120, 80))
        for (y in 0 until 80) {
            for (x in 20 until 100) {
                buffer.setRGBA(x, y, 200, 100, 50, 255)
            }
        }
        val image = ScreenshotTaker.convert(buffer, 1)
        val thumb = ScreenshotTaker.createThumbnail(image)
        assertEquals(64, thumb.width)
        assertEquals(64, thumb.height)
        val center = thumb.getRGB(32, 32)
        assertEquals(200, (center ushr 16) and 0xFF)
        assertEquals(100, (center ushr 8) and 0xFF)
        assertEquals(50, center and 0xFF)
    }

    @Test
    fun `world thumbnail resizes with the stb filter, not bilinear`() {
        val image = java.awt.image.BufferedImage(128, 128, java.awt.image.BufferedImage.TYPE_INT_ARGB)
        for (y in 0 until 128) for (x in 0 until 128) image.setRGB(x, y, if (x == 64 || x == 65) -1 else 0xFF000000.toInt())
        val thumb = ScreenshotTaker.createThumbnail(image)
        val line = thumb.getRGB(32, 10) and 0xFF
        val beside = thumb.getRGB(31, 10) and 0xFF
        assertTrue(line in 1..254, "line $line")
        assertTrue(beside in 1..254, "beside $beside")
        assertEquals(255, (thumb.getRGB(31, 10) ushr 24) and 0xFF)
    }

    @Test
    fun `an image is complete at every moment`(@TempDir dir: Path) {
        val file = dir.resolve("icon.png")
        val image = BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB)
        ScreenshotTaker.encodePng(file.toFile(), image)
        val size = Files.size(file)
        val writing = AtomicBoolean(true)
        val incomplete = AtomicInteger()
        val reader = Thread { while (writing.get()) if (file.toFile().length() != size) incomplete.incrementAndGet() }.apply { start() }
        repeat(500) { ScreenshotTaker.encodePng(file.toFile(), image) }
        writing.set(false)
        reader.join()
        assertEquals(0, incomplete.get())
    }
}
