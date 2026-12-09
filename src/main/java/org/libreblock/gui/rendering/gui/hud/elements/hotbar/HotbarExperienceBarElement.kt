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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.RGBAColor.Companion.rgba
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.Atlas.Companion.get
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments.Companion.getOffset
import org.libreblock.gui.rendering.gui.elements.Pollable
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.elements.util.ProgressElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer

class HotbarExperienceBarElement(guiRenderer: GUIRenderer) : Element(guiRenderer), Pollable {
    private val atlas = guiRenderer.atlas[ATLAS]

    /**
     * [experience|horse_jump][full|empty]
     */
    private val atlasElements = arrayOf(
        arrayOf(
            atlas["empty"],
            atlas["full"],
        ),
        arrayOf(
            atlas["horse_empty"],
            atlas["horse_full"],
        ),
    )

    init {
        size = SIZE
        cacheUpToDate = false
    }

    private var jumping = false
    private var barIndex = 0
    private var progress = 0.0f
    private var level = 0

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val bars = atlasElements[barIndex]

        val progress = ProgressElement(guiRenderer, bars, progress)
        progress.prefMaxSize = SIZE
        progress.render(offset, consumer, options)

        if (level > 0) {
            // level
            val text = TextElement(guiRenderer, TextComponent(level).apply { color = LEVEL_COLOR }, background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, shadow = false))

            text.render(offset + Vec2f(HorizontalAlignments.CENTER.getOffset(size.x, text.size.x), -TEXT_PROPERTIES.lineHeight + 1.0f), consumer, options)
        }
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    override fun poll(): Boolean {
        val player = guiRenderer.context.requireSession().player
        val jumping = player.physics().jumpableVehicle != null
        val progress: Float
        val level: Int
        if (jumping) {
            progress = player.physics().jumpRidingScale
            level = 0
        } else {
            progress = player.experienceCondition.bar
            level = player.experienceCondition.level
        }
        if (this.jumping == jumping && this.progress == progress && this.level == level) return false
        this.jumping = jumping
        this.barIndex = if (jumping) 1 else 0
        this.progress = progress
        this.level = level
        return true
    }

    companion object {
        val ATLAS = minecraft("hud/hotbar/experience")
        private val TEXT_PROPERTIES = TextRenderProperties(HorizontalAlignments.CENTER, shadow = false)
        private val SIZE = Vec2f(182, 5)
        val LEVEL_COLOR = "#80ff20".rgba()
    }
}
