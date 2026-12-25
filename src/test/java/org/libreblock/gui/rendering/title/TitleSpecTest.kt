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

package org.libreblock.gui.rendering.title

import org.junit.jupiter.api.Test
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Point
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec.Title
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer.Companion.alpha
import java.time.LocalDate
import kotlin.random.Random
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.libreblock.physics.VanillaMath

class TitleSpecTest {

    @Test
    fun `panorama faces sample the cubemap layers seen through the X-axis inversion`() {
        for (face in 0 until 6) for ((u, v) in listOf(0.5f to 0.5f, 0.2f to 0.3f, 0.9f to 0.6f)) {
            val point = Panorama.point(face, u, v)
            val (suffix, s, t) = cubemap(point[0], -point[1], -point[2])
            assertEquals(suffix, Panorama.suffix(face))
            assertEquals(u, s, 1.0e-5f)
            assertEquals(v, 1.0f - t, 1.0e-5f)
        }
    }

    /** Layer file suffix and (s, t) sampled for direction (x, y, z), layers +X, -X, +Y, -Y, +Z, -Z holding `_1`, `_3`, `_5`, `_4`, `_0`, `_2`. */
    private fun cubemap(x: Float, y: Float, z: Float): Triple<Int, Float, Float> {
        val ax = kotlin.math.abs(x)
        val ay = kotlin.math.abs(y)
        val az = kotlin.math.abs(z)
        val (suffix, sc, tc, ma) = when {
            ax >= ay && ax >= az -> if (x > 0) listOf(1.0f, -z, -y, ax) else listOf(3.0f, z, -y, ax)
            ay >= az -> if (y > 0) listOf(5.0f, x, z, ay) else listOf(4.0f, x, -z, ay)
            else -> if (z > 0) listOf(0.0f, x, -y, az) else listOf(2.0f, -x, -y, az)
        }
        return Triple(suffix.toInt(), (sc / ma + 1.0f) / 2.0f, (tc / ma + 1.0f) / 2.0f)
    }

    @Test
    fun `panorama spin wraps into -180 to 180`() {
        assertEquals(-179.95f, VanillaMath.wrapDegrees(179.95f + TitleSpec.realTimeDelta(50) * 1.0f * Panorama.SPEED), 1.0e-3f)
    }

    @Test
    fun `panorama frame gaps above 7 ticks clamp to half a tick`() {
        assertEquals(0.5f, TitleSpec.realTimeDelta(400))
        assertEquals(7.0f, TitleSpec.realTimeDelta(350))
        Panorama.update(1_000_000_000L)
        val start = Panorama.spin
        Panorama.update(1_400_000_000L)
        assertEquals(VanillaMath.wrapDegrees(start + 0.05f), Panorama.spin, 1.0e-4f)
        Panorama.update(1_450_000_000L, 0.0f)
        assertEquals(VanillaMath.wrapDegrees(start + 0.05f), Panorama.spin, 1.0e-4f)
    }

    @Test
    fun `panorama spin loses no time to the frame rate`() {
        for (fps in listOf(60, 144, 2000)) {
            val now = 2_000_000_000L
            Panorama.update(now, 0.0f)
            val start = Panorama.spin
            repeat(fps) { Panorama.update(now + (it + 1) * 1_000_000_000L / fps) }
            assertEquals(2.0f, VanillaMath.wrapDegrees(Panorama.spin - start), 1.0e-2f, "$fps frames per second")
        }
    }

    @Test
    fun `title fade keeps widgets hidden for the first second`() {
        assertEquals(0.0f, Title.widgetAlpha(1000))
        assertEquals(0.0f, Title.widgetAlpha(0))
    }

    @Test
    fun `title fade half way floors and ceils alpha differently`() {
        val opacity = Title.widgetAlpha(1500)
        assertEquals(0.5f, opacity)
        assertEquals(127, TitleSpec.alphaFloor(opacity))
        assertEquals(128, TitleSpec.alphaCeil(opacity))
    }

    @Test
    fun `title fade reaches full opacity at 2000 ms`() {
        assertEquals(1.0f, Title.fade(2000))
        assertEquals(1.0f, Title.widgetAlpha(2000))
    }

    @Test
    fun `widget opacity also fades text`() {
        val white = RGBAColor(255, 255, 255, 255)
        assertEquals(127.0f, GUIVertexOptions(alpha = Title.widgetAlpha(1500)).alpha(white).alpha.toFloat(), 1.0f)
        assertEquals(0, GUIVertexOptions(alpha = Title.widgetAlpha(1000)).alpha(white).alpha)
        assertEquals(white, (null as GUIVertexOptions?).alpha(white))
    }

    @Test
    fun `normal title layout`() {
        val layout = Title.buttons(427, 240)
        assertEquals(108, Title.top(240))
        assertEquals(Point(113, 108), layout.first)
        assertEquals(Point(113, 132), layout.second)
        assertEquals(Point(113, 156), layout.realms)
        assertEquals(listOf(179, 203, 227), layout.icons)
        assertEquals(180, layout.iconsY)
        assertEquals(Point(113, 204), layout.options)
        assertEquals(Point(215, 204), layout.quit)
        assertEquals(Point(2, 230), Title.version(240))
        assertEquals(Point(427 - 40 - 2, 230), Title.copyright(427, 240, 40))
    }

    @Test
    fun `demo title layout`() {
        val layout = Title.buttons(427, 240, demo = true)
        assertEquals(Point(113, 108), layout.first)
        assertEquals(Point(113, 132), layout.second)
        assertEquals(156, layout.iconsY)
        assertEquals(180, layout.options.y)
        assertEquals(180, layout.quit.y)
    }

    @Test
    fun `splash bounce`() {
        assertEquals(336.5f, Title.splashAnchorX(427))
        assertEquals(-20.0f, Title.SPLASH_ANGLE)
        assertEquals(1.8f, Title.splashScale(0, 68), 1.0e-5f)
        assertEquals(1.7f, Title.splashScale(250, 68), 1.0e-5f)
        assertEquals(1.8f, Title.splashScale(1000, 68), 1.0e-5f)
    }

    @Test
    fun `date splashes only on their exact days`() {
        val random = Random(1)
        assertEquals("Happy holidays!", Title.splash(LocalDate.of(2026, 12, 24), listOf("a"), "Player", random))
        assertEquals("a", Title.splash(LocalDate.of(2026, 12, 25), listOf("a"), null, random))
        assertEquals("a", Title.splash(LocalDate.of(2026, 12, 26), listOf("a"), null, random))
        assertEquals("New year, new blocks!", Title.splash(LocalDate.of(2027, 1, 1), listOf("a"), null, random))
        assertEquals("Boo! Spooky blocks!", Title.splash(LocalDate.of(2026, 10, 31), listOf("a"), null, random))
    }

    @Test
    fun `splash lines are trimmed and the filtered hash dropped`() {
        val filtered = "bqspboH"
        assertEquals(125780783, filtered.hashCode())
        val lines = Title.splashLines("  one \ntwo\t\n$filtered")
        assertEquals(listOf("one", "two"), lines)
    }

    @Test
    fun `splash picks the username when the first draw is 42`() {
        val lines = List(100) { "line $it" }
        val date = LocalDate.of(2026, 6, 1)
        val seed = (0L until 100_000L).first { Random(it).nextInt(100) == 42 }
        assertEquals("STEVE IS HERE!", Title.splash(date, lines, "Steve", Random(seed)))
        val random = Random(seed)
        assertEquals(lines[random.nextInt(100)], Title.splash(date, lines, null, Random(seed)))
        assertNull(Title.splash(date, emptyList(), "Steve", Random(seed)))
    }

    @Test
    fun `reload overlay uses the title background, black with the monochrome option`() {
        assertEquals(ScreenBackground.PANORAMA_FALLBACK, TitleSpec.reloadBackground(false))
        assertEquals(0xFF000000.toInt(), TitleSpec.reloadBackground(true))
    }

    @Test
    fun `reload overlay logo and bar geometry`() {
        val logo = TitleSpec.ReloadLogo(427, 240)
        assertEquals(60.0, logo.size)
        assertEquals(120, logo.halfWidth)
        assertEquals(TitleSpec.Box(93, 90, 120, 60), logo.left)
        assertEquals(TitleSpec.Box(213, 90, 120, 60), logo.right)
        val bar = TitleSpec.ReloadBar(427, 240, logo.halfWidth, 0.5f)
        assertEquals(93, bar.x0)
        assertEquals(333, bar.x1)
        assertEquals(194, bar.y0)
        assertEquals(204, bar.y1)
        assertEquals(119, bar.fill)
        assertEquals(95, bar.inner.x)
        assertEquals(212, bar.inner.x + bar.inner.width)
        assertEquals(TitleSpec.Box(95, 196, 117, 6), bar.inner)
    }

    @Test
    fun `reload bar low progress fill swaps its corners`() {
        val empty = TitleSpec.ReloadBar(427, 240, 120, 0.0f)
        assertEquals(TitleSpec.Box(93, 196, 2, 6), empty.inner)
        val one = TitleSpec.ReloadBar(427, 240, 120, 1.0f / 238.0f)
        assertEquals(1, one.fill)
        assertEquals(TitleSpec.Box(94, 196, 1, 6), one.inner)
        val two = TitleSpec.ReloadBar(427, 240, 120, 2.0f / 238.0f)
        assertEquals(0, two.inner.width)
    }

    @Test
    fun `reload progress smoothing`() {
        assertEquals(0.2775f, TitleSpec.reloadProgress(0.0f, 1.0f, 2.0f), 1.0e-5f)
        assertEquals(1.0f, TitleSpec.reloadProgress(1.0f, 2.0f, 100.0f))
    }

    @Test
    fun `reload overlay bar moves on its first frame by the realtime delta`() {
        val state = ReloadOverlay.State(fadeIn = false)
        state.update(0, 1.0f, 2.0f)
        assertEquals(0.2775f, state.displayed, 1.0e-5f)
        state.update(50, 1.0f, 0.0f)
        assertEquals(0.2775f, state.displayed, 1.0e-5f)
    }

    @Test
    fun `reload overlay fade in`() {
        val state = ReloadOverlay.State(fadeIn = true)
        state.update(0, 1.0f, 0.0f)
        assertEquals(ReloadOverlay.Frame(true, 39, 0.0f, 255), state.frame(0))
        assertEquals(ReloadOverlay.Frame(true, 128, 0.5f, 255), state.frame(250))
        assertEquals(ReloadOverlay.Frame(false, 255, 1.0f, 255), state.frame(500))
        assertFalse(state.tick(500, true))
        assertFalse(state.tick(999, true))
        assertTrue(state.tick(1000, true))
        assertFalse(state.tick(1050, true))
    }

    @Test
    fun `reload overlay waits for the reload to complete`() {
        val state = ReloadOverlay.State(fadeIn = false)
        state.update(0, 0.5f, 0.0f)
        assertEquals(ReloadOverlay.Frame(false, 255, 1.0f, 255), state.frame(0))
        assertFalse(state.tick(5000, false))
        assertTrue(state.tick(5000, true))
    }

    @Test
    fun `reload overlay fade out`() {
        val state = ReloadOverlay.State(fadeIn = false)
        state.update(0, 1.0f, 0.0f)
        assertTrue(state.tick(0, true))
        assertEquals(ReloadOverlay.Frame(false, 255, 1.0f, 128), state.frame(500))
        assertEquals(ReloadOverlay.Frame(true, 128, 0.5f, -1), state.frame(1500))
        assertTrue(state.update(1999, 1.0f, 0.0f))
        assertFalse(state.update(2000, 1.0f, 0.0f))
    }

    @Test
    fun `reload overlay with fade in keeps an opaque backdrop during the bar fade`() {
        val state = ReloadOverlay.State(fadeIn = true)
        state.update(0, 1.0f, 0.0f)
        assertTrue(state.tick(1000, true))
        assertEquals(ReloadOverlay.Frame(false, 255, 1.0f, 128), state.frame(1500))
        assertEquals(ReloadOverlay.Frame(true, 128, 0.5f, -1), state.frame(2500))
        assertFalse(state.update(3000, 1.0f, 0.0f))
    }
}
