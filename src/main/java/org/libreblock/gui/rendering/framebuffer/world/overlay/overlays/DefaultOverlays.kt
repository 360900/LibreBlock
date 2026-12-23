/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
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

import org.libreblock.gui.rendering.framebuffer.world.overlay.OverlayFactory
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.simple.*

object DefaultOverlays {
    val OVERLAYS = listOf(
        WallOverlay,
        WaterOverlay,
        FireOverlay,
        TotemOverlay,
        VignetteOverlay,
        EquippableOverlay,
        SpyglassOverlay,
        PowderSnowOverlay,
        PortalOverlay,
        NauseaOverlay,
    )

    /** The overlays of the world pass, before outlines and the HUD block; the world icon shows them */
    val WORLD: Set<OverlayFactory<*>> = setOf(WallOverlay, WaterOverlay, FireOverlay, TotemOverlay)

    /** The HUD block's camera overlays and the totem, hidden with the HUD (ui/hud statements 2, 3 and 5e); the others are world-space screen effects that stay (statement 5a) */
    val HUD: Set<OverlayFactory<*>> = setOf(
        EquippableOverlay,
        SpyglassOverlay,
        PowderSnowOverlay,
        TotemOverlay,
        VignetteOverlay,
        PortalOverlay,
        NauseaOverlay,
    )
}
