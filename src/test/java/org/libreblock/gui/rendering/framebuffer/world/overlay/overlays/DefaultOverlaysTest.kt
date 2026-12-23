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
package org.libreblock.gui.rendering.framebuffer.world.overlay.overlays

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.*
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class DefaultOverlaysTest {

    @Test
    fun `the hud toggle hides the camera overlays and the totem`() {
        assertEquals(setOf(VignetteOverlay, EquippableOverlay, SpyglassOverlay, PowderSnowOverlay, PortalOverlay, NauseaOverlay, TotemOverlay), DefaultOverlays.HUD)
    }

    @Test
    fun `block, water, fire and totem draw before the hud camera overlays`() {
        assertEquals(listOf(WallOverlay, WaterOverlay, FireOverlay, TotemOverlay), DefaultOverlays.OVERLAYS.take(4))
    }

    @Test
    fun `camera overlays draw vignette, equipment, spyglass, powder snow, portal, then nausea`() {
        assertEquals(listOf(VignetteOverlay, EquippableOverlay, SpyglassOverlay, PowderSnowOverlay, PortalOverlay, NauseaOverlay), DefaultOverlays.OVERLAYS.drop(4))
    }

    @Test
    fun `block, water, fire and totem belong to the world picture`() {
        assertEquals(setOf(WallOverlay, WaterOverlay, FireOverlay, TotemOverlay), DefaultOverlays.WORLD)
    }

    @Test
    fun `block, water and fire overlays stay with the hud hidden`() {
        assertEquals(listOf(WallOverlay, WaterOverlay, FireOverlay), DefaultOverlays.OVERLAYS.filter { it !in DefaultOverlays.HUD })
        assertTrue(DefaultOverlays.OVERLAYS.containsAll(DefaultOverlays.HUD))
    }
}
