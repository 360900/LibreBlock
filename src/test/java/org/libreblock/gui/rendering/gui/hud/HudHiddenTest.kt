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

package org.libreblock.gui.rendering.gui.hud

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayManager
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.DefaultOverlays
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.FireOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.TotemOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.*
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ToastSpec.Visibility
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** The hide-HUD flag, test vectors of other/corrections-1 section 1. */
class HudHiddenTest {

    @Test
    fun `camera overlays are skipped, world screen overlays stay`() {
        for (overlay in listOf(VignetteOverlay, EquippableOverlay, SpyglassOverlay, PowderSnowOverlay, PortalOverlay, NauseaOverlay, TotemOverlay)) {
            assertTrue(overlay in DefaultOverlays.HUD)
            assertFalse(OverlayManager.drawn(overlay in DefaultOverlays.HUD, hudHidden = true, levelLoading = false))
        }
        for (overlay in listOf(WallOverlay, WaterOverlay, FireOverlay)) {
            assertFalse(overlay in DefaultOverlays.HUD)
            assertTrue(OverlayManager.drawn(overlay in DefaultOverlays.HUD, hudHidden = true, levelLoading = false))
        }
    }

    @Test
    fun `scope scale keeps approaching 1_125 while hidden`() {
        var scale = 0.5f
        repeat(40) { scale = HudSpec.spyglassScale(scale, 1.0f) }
        assertEquals(1.125f, scale, 1.0e-4f)
    }

    @Test
    fun `toast stage draws nothing while hidden`() {
        assertFalse(ToastSpec.drawn(false))
        assertTrue(ToastSpec.drawn(true))
    }

    @Test
    fun `toast timers run while hidden and show it in the state reached`() {
        val animation = ToastSpec.Animation()
        val wanted = { time: Long -> if (time < ToastSpec.duration(1.0)) Visibility.SHOW else Visibility.HIDE }
        val sounds = ArrayList<String>()
        for (now in 0L..3000L step 50) {
            val flipped = if (animation.update(now, wanted)) animation.state else null
            sounds += ToastSpec.sounds(if (now == 0L) listOf("challenge_complete") else emptyList(), flipped, "slide_in", "slide_out")
        }
        assertEquals(listOf("challenge_complete", "slide_in"), sounds)
        assertEquals(1.0f, animation.portion(3000))
        assertEquals(2400L, 3000L - animation.visibleSince)
        var out = -1L
        for (now in 3050L..7000L step 50) if (animation.update(now, wanted) && out < 0) out = now
        assertEquals(5600L, out)
    }
    @Test
    fun `hide hud toggles only on a tick with no screen or overlay`() {
        assertTrue(HUDManager.toggled(1, screen = false, overlay = false, current = false))
        assertFalse(HUDManager.toggled(1, screen = false, overlay = false, current = true))
        assertTrue(HUDManager.toggled(1, screen = true, overlay = false, current = true))
        assertFalse(HUDManager.toggled(1, screen = false, overlay = true, current = false))
        assertTrue(HUDManager.toggled(0, screen = false, overlay = false, current = true))
        assertFalse(HUDManager.toggled(0, screen = false, overlay = false, current = false))
    }

    @Test
    fun `every press between ticks flips the flag`() {
        assertFalse(HUDManager.toggled(2, screen = false, overlay = false, current = false))
        assertTrue(HUDManager.toggled(2, screen = false, overlay = false, current = true))
        assertTrue(HUDManager.toggled(3, screen = false, overlay = false, current = false))
        assertFalse(HUDManager.toggled(3, screen = true, overlay = false, current = false))
    }

}
