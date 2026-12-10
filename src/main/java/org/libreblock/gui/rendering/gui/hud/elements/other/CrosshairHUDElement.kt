/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements.other

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.registries.blocks.types.entity.BlockWithEntity
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.elements.CustomHUDElement
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GuiMeshBuilder
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.ints.IntListUtil

class CrosshairHUDElement(guiRenderer: GUIRenderer) : CustomHUDElement(guiRenderer) {
    private val profile = guiRenderer.environment.profiles.gui
    private val crosshairProfile = profile.hud.crosshair
    private val data = FloatListUtil.direct(42, false)
    private val index = IntListUtil.direct(42, false) // TODO
    private var crosshairAtlasElement: AtlasElement? = null
    private var mesh: Mesh? = null
    private var previousDebugEnabled: Boolean? = true
    private var reapply = true
    private var previousNeedsDraw = needsDraw

    override fun postInit() {
        crosshairAtlasElement = guiRenderer.atlas[ATLAS]?.get("crosshair")
        crosshairProfile::color.observe(this) { reapply = true }
    }

    override fun draw() {
        val debugHUDElement: LayoutedGUIElement<DebugHUDElement>? = guiRenderer.hud?.get(DebugHUDElement)

        val needsDraw = needsDraw
        if (this.needsDraw != needsDraw || debugHUDElement?.enabled != previousDebugEnabled || reapply) {
            apply()
            previousDebugEnabled = debugHUDElement?.enabled
            this.previousNeedsDraw = needsDraw
        }

        val mesh = mesh ?: return

        if (crosshairProfile.complementaryColor) {
            context.system.reset(blending = true, sourceRGB = BlendingFunctions.ONE_MINUS_DESTINATION_COLOR, destinationRGB = BlendingFunctions.ONE_MINUS_SOURCE_COLOR)
        } else {
            context.system.reset()
        }

        guiRenderer.shader.use()
        mesh.draw()
    }

    private val needsDraw: Boolean
        get() {
            // Custom draw to make the crosshair inverted
            if (context.requireSession().player.gamemode == Gamemodes.SPECTATOR) {
                val target = context.requireSession().camera.target.target
                if (target !is EntityTarget && (target !is BlockTarget || target.state.block !is BlockWithEntity<*>)) {
                    return false
                }
            }

            val debugHUDElement: LayoutedGUIElement<DebugHUDElement>? = guiRenderer.hud?.get(DebugHUDElement)

            if (debugHUDElement?.enabled == true) {
                // ToDo: Debug crosshair
                // return
            }
            return true
        }

    override fun apply() {
        val crosshairAtlasElement = crosshairAtlasElement ?: return

        mesh?.unload()
        this.mesh = null

        val mesh = GuiMeshBuilder(context, guiRenderer.halfSize, this.data, this.index)
        val start = Vec2f(
            HudSpec.crosshairX(guiRenderer.scaledSize.x.toInt()).toFloat(),
            HudSpec.crosshairY(guiRenderer.scaledSize.y.toInt()).toFloat(),
        )
        mesh.addQuad(start, start + CROSSHAIR_SIZE, crosshairAtlasElement, crosshairProfile.color.rgba(), null)
        mesh.fixIndex()


        // ToDo: Attack indicator

        this.mesh = mesh.bake().apply { load() }
        this.reapply = false
    }

    override fun unload() {
        data.free()
        index.free()
    }


    companion object : HUDBuilder<CrosshairHUDElement> {
        private val ATLAS = minecraft("hud/hud")
        const val CROSSHAIR_SIZE = 15
        override val identifier = libreblock("crosshair")

        override fun register(gui: GUIRenderer) {
            gui.atlas.load(ATLAS)
        }


        override fun build(guiRenderer: GUIRenderer): CrosshairHUDElement {
            return CrosshairHUDElement(guiRenderer)
        }
    }
}
