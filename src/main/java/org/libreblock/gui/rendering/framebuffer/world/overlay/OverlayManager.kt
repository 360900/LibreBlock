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

package org.libreblock.gui.rendering.framebuffer.world.overlay

import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.framebuffer.world.overlay.overlays.DefaultOverlays
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.system.base.settings.DefaultSettings

class OverlayManager(
    private val context: RenderContext,
) {
    private val overlays: MutableList<Overlay> = mutableListOf()
    private val hud: MutableSet<Overlay> = HashSet()
    private val world: MutableSet<Overlay> = HashSet()

    fun init() {
        for (factory in DefaultOverlays.OVERLAYS) {
            val overlay = factory.build(context) ?: continue
            overlays += overlay
            if (factory in DefaultOverlays.HUD) hud += overlay
            if (factory in DefaultOverlays.WORLD) world += overlay
        }

        for (overlay in overlays) {
            overlay.init()
        }
    }

    fun postInit() {
        for (overlay in overlays) {
            overlay.postInit()
        }
    }

    fun unload() {
        for (overlay in overlays) {
            overlay.unload()
        }
        overlays.clear()
        hud.clear()
        world.clear()
    }

    /** Draws the overlays of the world pass, or the ones of the HUD block. */
    fun draw(world: Boolean) {
        val gui = context.renderer[GUIRenderer]
        val hudHidden = gui?.hudHidden == true
        val loading = gui?.levelLoading == true
        for (overlay in overlays) {
            if ((overlay in this.world) != world) continue
            overlay.update()
            if (!overlay.render || !drawn(overlay in hud, hudHidden, loading)) {
                continue
            }
            context.system.set(SETTINGS)
            overlay.draw()
        }
    }

    companion object {
        const val OVERLAY_Z = 0.0f

        /** Screen overlays blend as translucent (rendering/shaders-core, Blend functions; fluid/client-rendering statement 28), so a tint alpha below 1 lets the view through instead of adding the whole texture to it. */
        val SETTINGS = DefaultSettings.TRANSLUCENT.copy(depthTest = false)

        /** HUD camera overlays draw neither while the HUD is hidden nor under the loading-level screen; their state keeps updating (spec ui/gaps D1 to D3). */
        fun drawn(hudOverlay: Boolean, hudHidden: Boolean, levelLoading: Boolean) = !hudOverlay || (!hudHidden && !levelLoading)
    }
}
