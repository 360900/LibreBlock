/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.framebuffer.world.overlay

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.accessibility.AccessibilityEffects
import org.libreblock.gui.rendering.camera.shaking.CameraShaking
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.DefaultOverlays
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.NauseaOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.PortalOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.PowderSnowOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.EquippableOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.SpyglassOverlay
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.VignetteOverlay
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import kotlin.math.floor
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Camera overlays while the HUD is hidden (spec ui/gaps part D). */
class OverlayVisibilityTest {

    @Test
    fun `camera overlays draw only with the HUD shown and no loading-level screen`() {
        for (overlay in listOf(VignetteOverlay, EquippableOverlay, SpyglassOverlay, PowderSnowOverlay, PortalOverlay, NauseaOverlay)) assertTrue(overlay in DefaultOverlays.HUD)
        assertFalse(OverlayManager.drawn(true, hudHidden = true, levelLoading = false))
        assertFalse(OverlayManager.drawn(true, hudHidden = false, levelLoading = true))
        assertTrue(OverlayManager.drawn(true, hudHidden = false, levelLoading = false))
        assertTrue(OverlayManager.drawn(false, hudHidden = true, levelLoading = true))
    }

    @Test
    fun `nausea while hidden still distorts the world`() {
        val v = maxOf(0.0f, 1.0f) * 0.5f * 0.5f
        assertEquals(0.25f, v)
        assertEquals(0.955808f, CameraShaking.distortionScale(v), 1.0e-6f)
        assertTrue(AccessibilityEffects.nauseaOverlay(0.0f, 1.0f, 0.5f) > 0.0f)
    }

    @Test
    fun `the scope scale keeps updating while hidden`() {
        var scale = 0.5f
        val scales = List(3) { scale = HudSpec.spyglassScale(scale, 1.0f); scale }
        assertEquals(listOf(0.8125f, 0.96875f, 1.046875f), scales)
        scale = HudSpec.spyglassScale(scale, 1.0f)
        assertEquals(1.0859375f, scale)
        assertEquals(HudSpec.Square(187, -23, 187 + 586, -23 + 586), HudSpec.spyglassSquare(960, 540, scale))
    }

    @Test
    fun `the vignette keeps converging while hidden`() {
        var value = 1.0f
        repeat(100) { value = HudSpec.vignetteNext(value, 1.0f) }
        assertEquals(0.366032f, value, 1.0e-5f)
        assertEquals(93, floor(value * 255.0f).toInt())
        assertEquals(0xFF5D5D5D.toInt(), HudSpec.borderTint(value, 0.0f))
    }
}
