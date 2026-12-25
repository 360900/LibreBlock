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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.title.Panorama
import java.time.LocalDate
import javax.imageio.ImageIO
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.libreblock.physics.VanillaMath

/** Test vectors of spec ui/screens: common rules, title, pause and death screens. */
class ScreenSpecTest {
    private val screens = listOf(320 to 240, 427 to 240, 480 to 270, 640 to 360, 960 to 540)

    @Test
    fun `gui sizes of the test vectors`() {
        assertEquals(HudSpec.Size(2, 427, 240), HudSpec.scale(854, 480))
        assertEquals(HudSpec.Size(4, 480, 270), HudSpec.scale(1920, 1080))
        assertEquals(HudSpec.Size(3, 640, 360), HudSpec.scale(1920, 1080, 3))
        assertEquals(HudSpec.Size(2, 960, 540), HudSpec.scale(1920, 1080, 2))
    }

    @Test
    fun `frame alignment truncates x and rounds y half up`() {
        assertEquals(59, ScreenSpec.alignX(427, 308))
        assertEquals(189, ScreenSpec.alignX(480, 101))
        assertEquals(162, ScreenSpec.stackX(427, 200, 101))
        assertEquals(103, ScreenSpec.stackX(427, 200, 220))
        assertEquals(12, ScreenSpec.alignY(33, 9))
        assertEquals(7, ScreenSpec.alignY(33, 20))
        assertEquals(13, ScreenSpec.alignY(34, 9))
    }

    @Test
    fun `header and footer layout`() {
        val layout = ScreenSpec.HeaderFooter(427, 240)
        assertEquals(12, layout.titleY)
        assertEquals(214, layout.footerButtonY)
        assertEquals(113, layout.centerX(200))
        assertEquals(63, layout.contentTop(10))
        assertEquals(87, ScreenSpec.HeaderFooter(427, 240, header = 61).contentTop(120))
    }

    @Test
    fun `backgrounds blend linearly`() {
        assertEquals(ScreenSpec.IN_GAME_TOP, ScreenSpec.mix(ScreenSpec.IN_GAME_TOP, ScreenSpec.IN_GAME_BOTTOM, 0.0f))
        assertEquals(ScreenSpec.IN_GAME_BOTTOM, ScreenSpec.mix(ScreenSpec.IN_GAME_TOP, ScreenSpec.IN_GAME_BOTTOM, 1.0f))
        assertEquals(0x80681818.toInt(), ScreenSpec.mix(ScreenSpec.DEATH_TOP, ScreenSpec.DEATH_BOTTOM, 0.5f))
    }

    @Test
    fun `pause variants`() {
        assertFalse(ScreenSpec.pauseShowsMenu(true, true))
        assertTrue(ScreenSpec.pauseShowsMenu(false, true))
        assertTrue(ScreenSpec.pauseShowsMenu(true, false))
    }

    @Test
    fun `title screen corners`() {
        data class Row(val w: Int, val h: Int, val single: Point, val multi: Point, val realms: Point, val iconsY: Int, val icons: List<Int>, val options: Point, val quit: Point)
        val rows = listOf(
            Row(427, 240, Point(113, 108), Point(113, 132), Point(113, 156), 180, listOf(179, 203, 227), Point(113, 204), Point(215, 204)),
            Row(480, 270, Point(140, 115), Point(140, 139), Point(140, 163), 187, listOf(206, 230, 254), Point(140, 211), Point(242, 211)),
            Row(640, 360, Point(220, 138), Point(220, 162), Point(220, 186), 210, listOf(286, 310, 334), Point(220, 234), Point(322, 234)),
            Row(960, 540, Point(380, 183), Point(380, 207), Point(380, 231), 255, listOf(446, 470, 494), Point(380, 279), Point(482, 279)),
        )
        for (row in rows) {
            val layout = ScreenSpec.Title.buttons(row.w, row.h)
            assertEquals(row.single, layout.first)
            assertEquals(row.multi, layout.second)
            assertEquals(row.realms, layout.realms)
            assertEquals(row.iconsY, layout.iconsY)
            assertEquals(row.icons, layout.icons)
            assertEquals(row.options, layout.options)
            assertEquals(row.quit, layout.quit)
        }
    }

    @Test
    fun `demo title screen and decorations`() {
        val demo = ScreenSpec.Title.buttons(427, 240, demo = true)
        assertEquals(Point(113, 108), demo.first)
        assertEquals(Point(113, 132), demo.second)
        assertNull(demo.realms)
        assertEquals(156, demo.iconsY)
        assertEquals(180, demo.options.y)
        assertEquals(180, demo.quit.y)
        assertEquals(Point(85, 30), ScreenSpec.Title.logo(427))
        assertEquals(336.5f, ScreenSpec.Title.splashAnchorX(427))
        assertEquals(Point(2, 230), ScreenSpec.Title.version(240))
        assertEquals(Point(427 - 100 - 2, 230), ScreenSpec.Title.copyright(427, 240, 100))
    }

    @Test
    fun `brand logo group`() {
        val brand = ScreenSpec.Title.brandLogo(427, 240, 162)
        assertEquals(ScreenSpec.Rect(102, 23, 51, 51), brand.icon)
        assertEquals(Point(162, 53), brand.text)
        assertEquals(3, brand.scale)
        assertEquals(324, brand.right)
        assertEquals(74, brand.baseline)
        for ((width, height) in screens) {
            val logo = ScreenSpec.Title.brandLogo(width, height, 162)
            val top = ScreenSpec.Title.top(height)
            assertEquals(ScreenSpec.Title.LOGO_ICON * logo.scale, logo.icon.width)
            assertEquals(logo.icon.width, logo.icon.height)
            assertEquals(logo.baseline, logo.icon.bottom)
            assertEquals(logo.baseline, logo.text.y + ScreenSpec.Title.LOGO_CAP * logo.scale)
            assertEquals(ScreenSpec.Title.LOGO_GAP * logo.scale, logo.text.x - logo.icon.right)
            assertEquals(0, (logo.text.y - logo.icon.y) % logo.scale)
            assertTrue(abs(logo.icon.x - (width - logo.right)) <= 1)
            assertEquals(ScreenSpec.Title.LOGO_BUTTON_GAP, top - logo.baseline)
            assertEquals(ScreenSpec.Title.buttons(width, height).first.y, top)
            assertTrue(logo.icon.y >= 0)
        }
    }

    @Test
    fun `pixel icon texture`() {
        val image = ImageIO.read(javaClass.getResourceAsStream("/assets/libreblock/textures/gui/title/pixel_icon.png"))
        assertEquals(ScreenSpec.Title.LOGO_ICON, image.width)
        assertEquals(ScreenSpec.Title.LOGO_ICON, image.height)
        val colors = setOf(0x10201E, 0xFFF1B8, 0xFFC94D, 0xE39A2A, 0x6FE0BD, 0x1C6B5B, 0x2E9A83)
        for (y in 0 until image.height) for (x in 0 until image.width) {
            val argb = image.getRGB(x, y)
            val alpha = argb ushr 24
            assertTrue(alpha == 0 || alpha == 0xFF && (argb and 0xFFFFFF) in colors, "pixel $x, $y")
            assertEquals(alpha, image.getRGB(image.width - 1 - x, y) ushr 24)
        }
        assertEquals(ScreenSpec.Title.LOGO_OUTLINE, image.getRGB(image.width / 2, 0))
    }

    @Test
    fun `splash beside the wordmark`() {
        val brand = ScreenSpec.Title.brandLogo(427, 240, 162)
        val (rightX, rightY) = ScreenSpec.Title.splashAnchor(427, 240, brand, 20)
        assertEquals(365.9991f, rightX, 1.0e-3f)
        assertEquals(73.5456f, rightY, 1.0e-3f)
        val (belowX, belowY) = ScreenSpec.Title.splashAnchor(427, 240, brand, 100)
        assertEquals(360.4637f, belowX, 1.0e-3f)
        assertEquals(72.3375f, belowY, 1.0e-3f)
        val lines = ScreenSpec.Title.splashLines(javaClass.getResourceAsStream("/assets/libreblock/texts/splashes/en_us.txt")!!.bufferedReader().use { it.readText() })
        val longest = (lines + listOf("Boo! Spooky blocks!", "ABCDEFGHIJKLMNOP IS HERE!")).maxOf { it.length } * 7 + 1
        for ((width, height) in screens + (1920 to 1080)) for (textWidth in (1..longest) + listOf(1000, 10000)) {
            val logo = ScreenSpec.Title.brandLogo(width, height, 162)
            val (x, y) = ScreenSpec.Title.splashAnchor(width, height, logo, textWidth)
            val (minX, minY, maxX, maxY) = ScreenSpec.Title.splashBounds(textWidth).toList()
            assertTrue(x + minX >= 0.0f && x + maxX <= width && y + minY >= 0.0f, "$width x $height, $textWidth: on screen")
            assertTrue(y + maxY < ScreenSpec.Title.top(height), "$width x $height, $textWidth: above the buttons")
            if (textWidth > longest) continue
            val splash = splashCorners(x, y, textWidth)
            assertFalse(overlaps(splash, logo.icon), "$width x $height, $textWidth: clear of the icon")
            if (width == 320 && textWidth > 7) continue
            val glyphs = ScreenSpec.Rect(logo.text.x, logo.text.y, logo.right - logo.text.x, logo.baseline - logo.text.y)
            assertFalse(overlaps(splash, glyphs), "$width x $height, $textWidth: clear of the wordmark")
        }
    }

    private fun splashCorners(x: Float, y: Float, textWidth: Int): List<Pair<Float, Float>> {
        val scale = ScreenSpec.Title.splashScale(0, textWidth)
        val radians = Math.toRadians(ScreenSpec.Title.SPLASH_ANGLE.toDouble())
        val cos = cos(radians).toFloat()
        val sin = sin(radians).toFloat()
        return listOf(-textWidth / 2.0f to -8.0f, textWidth / 2.0f to -8.0f, textWidth / 2.0f to 1.0f, -textWidth / 2.0f to 1.0f)
            .map { (dx, dy) -> x + scale * (dx * cos - dy * sin) to y + scale * (dx * sin + dy * cos) }
    }

    /** Whether the convex [polygon] and [rect] share area, by separating axes (touching edges do not overlap). */
    private fun overlaps(polygon: List<Pair<Float, Float>>, rect: ScreenSpec.Rect): Boolean {
        val box = listOf(rect.x to rect.y, rect.x + rect.width to rect.y, rect.x + rect.width to rect.y + rect.height, rect.x to rect.y + rect.height).map { (x, y) -> x.toFloat() to y.toFloat() }
        val axes = listOf(1.0f to 0.0f, 0.0f to 1.0f) + polygon.zipWithNext().map { (a, b) -> hypot(b.first - a.first, b.second - a.second).let { (b.second - a.second) / it to (a.first - b.first) / it } }
        return axes.all { (ax, ay) ->
            val a = polygon.map { it.first * ax + it.second * ay }
            val b = box.map { it.first * ax + it.second * ay }
            a.max() > b.min() + 1.0e-3f && b.max() > a.min() + 1.0e-3f
        }
    }

    @Test
    fun `splash scale pulses`() {
        assertEquals(1.8f, ScreenSpec.Title.splashScale(0, 68), 1.0e-5f)
        assertEquals(1.7f, ScreenSpec.Title.splashScale(250, 68), 1.0e-5f)
        assertEquals(1.8f, ScreenSpec.Title.splashScale(1000, 68), 1.0e-5f)
    }

    @Test
    fun `title fade`() {
        assertEquals(0.0f, ScreenSpec.Title.widgetAlpha(0))
        assertEquals(0.0f, ScreenSpec.Title.widgetAlpha(1000))
        assertEquals(0.5f, ScreenSpec.Title.widgetAlpha(1500))
        assertEquals(1.0f, ScreenSpec.Title.widgetAlpha(2000))
        assertEquals(1.0f, ScreenSpec.Title.widgetAlpha(5000))
    }

    @Test
    fun `splash selection`() {
        val lines = listOf("a", "b", "c")
        assertEquals("Happy holidays!", ScreenSpec.Title.splash(LocalDate.of(2026, 12, 24), lines, null, Random(1)))
        assertEquals("New year, new blocks!", ScreenSpec.Title.splash(LocalDate.of(2027, 1, 1), lines, null, Random(1)))
        assertEquals("Boo! Spooky blocks!", ScreenSpec.Title.splash(LocalDate.of(2026, 10, 31), lines, null, Random(1)))
        assertNull(ScreenSpec.Title.splash(LocalDate.of(2026, 5, 5), emptyList(), "Steve", Random(1)))
        val many = List(100) { "line $it" }
        val forty = object : Random() {
            var next = 42
            override fun nextBits(bitCount: Int) = 0
            override fun nextInt(until: Int) = next.also { next = 7 }
        }
        assertEquals("STEVE IS HERE!", ScreenSpec.Title.splash(LocalDate.of(2026, 5, 5), many, "Steve", forty))
        val noUser = object : Random() {
            override fun nextBits(bitCount: Int) = 0
            override fun nextInt(until: Int) = 42
        }
        assertEquals("line 42", ScreenSpec.Title.splash(LocalDate.of(2026, 5, 5), many, null, noUser))
    }

    @Test
    fun `splash lines are trimmed and the hidden line is dropped`() {
        val hidden = String(charArrayOf(4222.toChar(), 3.toChar(), 8.toChar(), '2'))
        assertEquals(125780783, hidden.hashCode())
        assertEquals(listOf("first", "second"), ScreenSpec.Title.splashLines(" first \n\n$hidden\nsecond\n"))
    }

    @Test
    fun `pause menu corners`() {
        val small = ScreenSpec.Pause.layout(427, 240, custom = false, world = true)
        assertEquals(166, small.height)
        assertEquals(Point(107, 18), small.origin)
        assertEquals(listOf(Point(111, 68)), small.widgets[ScreenSpec.Pause.Row.BACK])
        assertEquals(listOf(Point(111, 92), Point(217, 92)), small.widgets[ScreenSpec.Pause.Row.ADVANCEMENTS])
        assertEquals(listOf(Point(167, 116), Point(191, 116), Point(215, 116), Point(239, 116)), small.icons)
        assertEquals(listOf(Point(111, 140), Point(217, 140)), small.widgets[ScreenSpec.Pause.Row.OPTIONS])
        assertEquals(listOf(Point(111, 164)), small.widgets[ScreenSpec.Pause.Row.DISCONNECT])

        val large = ScreenSpec.Pause.layout(480, 270, custom = false, world = true)
        assertEquals(Point(134, 26), large.origin)
        assertEquals(listOf(Point(138, 76)), large.widgets[ScreenSpec.Pause.Row.BACK])
        assertEquals(listOf(Point(138, 100), Point(244, 100)), large.widgets[ScreenSpec.Pause.Row.ADVANCEMENTS])
        assertEquals(listOf(Point(194, 124), Point(218, 124), Point(242, 124), Point(266, 124)), large.icons)
        assertEquals(listOf(Point(138, 148), Point(244, 148)), large.widgets[ScreenSpec.Pause.Row.OPTIONS])
        assertEquals(listOf(Point(138, 172)), large.widgets[ScreenSpec.Pause.Row.DISCONNECT])
    }

    @Test
    fun `pause menu with a server button`() {
        val layout = ScreenSpec.Pause.layout(427, 240, custom = true, world = true)
        assertEquals(190, layout.height)
        assertEquals(212, ScreenSpec.Pause.GRID_WIDTH)
        assertEquals(listOf(Point(111, layout.origin.y + 122)), layout.widgets[ScreenSpec.Pause.Row.CUSTOM])
    }

    @Test
    fun `death screen and connecting cancel`() {
        assertEquals(212, ScreenSpec.Death.titleCenter(427))
        assertEquals(Point(113, 132), ScreenSpec.Death.respawn(427, 240))
        assertEquals(Point(113, 156), ScreenSpec.Death.titleScreen(427, 240))
        assertEquals(240, ScreenSpec.Death.titleCenter(480))
        assertEquals(Point(140, 139), ScreenSpec.Death.respawn(480, 270))
        assertEquals(Point(140, 163), ScreenSpec.Death.titleScreen(480, 270))
        assertEquals(Point(113, 192), ScreenSpec.Connect.cancel(427, 240))
    }

    @Test
    fun `confirmation stack`() {
        val (title, message, buttons) = ScreenSpec.Confirm.layout(427, 240, 2)
        val total = 9 + 8 + 18 + 8 + 16 + 20
        assertEquals((240 - total) / 2, title)
        assertEquals(title + 17, message)
        assertEquals(Point(61, message + 18 + 8 + 16), buttons)
        assertEquals(ScreenSpec.Confirm.layout(427, 240, 15), ScreenSpec.Confirm.layout(427, 240, 40))
    }

    @Test
    fun `terrain map and bar`() {
        assertEquals(Point(190, 97), ScreenSpec.Terrain.map(427, 240, 11))
        assertEquals(71, ScreenSpec.Terrain.textTop(240, 11))
        assertEquals(70, ScreenSpec.Terrain.textTop(240, null))
        assertEquals(Point(113, 83), ScreenSpec.Terrain.bar(427, 71))
        assertEquals(100, ScreenSpec.Terrain.barFill(0.5f))
        assertEquals(0.2f, ScreenSpec.Terrain.smooth(0.0f, 1.0f), 1.0e-6f)
        assertEquals(0.36f, ScreenSpec.Terrain.smooth(0.2f, 1.0f), 1.0e-6f)
        assertEquals(0xFF303572.toInt(), ScreenSpec.Terrain.statusColor("terrain"))
        assertEquals(0xFF000000.toInt(), ScreenSpec.Terrain.statusColor(null))
    }

    @Test
    fun `terrain readiness waits for the chunk load start`() {
        assertFalse(ScreenSpec.Terrain.ready(false, 60_000, true, true, true, true))
        assertFalse(ScreenSpec.Terrain.ready(true, 1_000, false, false, false, false))
        assertTrue(ScreenSpec.Terrain.ready(true, 30_000, false, false, false, false))
        assertTrue(ScreenSpec.Terrain.ready(true, 0, true, false, false, false))
        assertTrue(ScreenSpec.Terrain.ready(true, 0, false, true, false, false))
        assertTrue(ScreenSpec.Terrain.ready(true, 0, false, false, true, false))
        assertTrue(ScreenSpec.Terrain.ready(true, 0, false, false, false, true))
    }

    @Test
    fun `loading overlay`() {
        val logo = ScreenSpec.Overlay.logo(427, 240)
        assertEquals(Point(93, 90), logo.left)
        assertEquals(Point(213, 90), logo.right)
        assertEquals(120, logo.halfWidth)
        assertEquals(60, logo.height)
        assertEquals(ScreenSpec.Rect(183, 90, 60, 60), ScreenSpec.Overlay.icon(427, 240))
        val bar = ScreenSpec.Overlay.bar(427, 240)
        assertEquals(93, bar.x)
        assertEquals(333, bar.right)
        assertEquals(194, bar.y)
        assertEquals(204, bar.bottom)
        assertEquals(93 + 119, ScreenSpec.Overlay.barFill(bar, 0.5f))
        assertEquals(Pair(255, 1.0f), ScreenSpec.Overlay.fadeOut(0.5f))
        assertEquals(128, ScreenSpec.Overlay.fadeOut(1.5f)!!.first)
        assertNull(ScreenSpec.Overlay.fadeOut(2.0f))
        assertEquals(Pair(39, 0.0f), ScreenSpec.Overlay.fadeIn(0))
        assertEquals(Pair(255, 1.0f), ScreenSpec.Overlay.fadeIn(500))
        assertEquals(128, ScreenSpec.Overlay.barAlpha(0.5f))
        assertEquals(0.15f, ScreenSpec.Overlay.progress(0.0f, 1.0f, 1.0f), 1.0e-6f)
    }

    @Test
    fun `panorama spin wraps and projects the front face centre`() {
        assertEquals(-179.0f, VanillaMath.wrapDegrees(181.0f), 1.0e-4f)
        assertEquals(179.0f, VanillaMath.wrapDegrees(-181.0f), 1.0e-4f)
        val centre = Panorama.project(Panorama.point(0, 0.5f, 0.5f), 16.0f / 9.0f, 0.0f)!!
        assertEquals(0.0f, centre[0], 1.0e-5f)
        assertTrue(centre[1] > 0.0f)
        assertNull(Panorama.project(Panorama.point(2, 0.5f, 0.5f), 16.0f / 9.0f, 0.0f))
    }
}
