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

package org.libreblock.gui.rendering.gui.hud.elements.wawla

import de.bixilon.kmath.vec.vec2.f.MVec2f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Identified
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.util.KUtil.format

abstract class WawlaElement(protected val wawla: WawlaHUDElement) : Element(wawla.guiRenderer) {
    abstract val elements: List<Element?>


    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val offset = MVec2f(offset)
        for (element in elements) {
            if (element == null) continue

            element.render(offset.unsafe, consumer, options)
            offset.y += element.size.y
        }
    }

    override fun forceSilentApply() {
        val size = MVec2f.EMPTY

        for (element in elements) {
            if (element == null) continue

            val elementSize = element.size
            size.x = maxOf(size.x, elementSize.x)
            size.y += elementSize.y
        }

        this._size = size.unsafe
    }

    protected fun createNameElement(text: ChatComponent?, translationKey: ResourceLocation?, fallback: ChatComponent): TextElement {
        val name = text ?: wawla.context.requireSession().language.translate(translationKey) ?: fallback
        name.setFallbackColor(ChatColors.WHITE)
        return TextElement(guiRenderer, name, background = null, properties = TextRenderProperties(scale = 1.25f))
    }

    protected fun createIdentifierElement(item: Identified): TextElement? {
        if (!wawla.profile.identifier) {
            return null
        }
        return TextElement(guiRenderer, item.identifier.format(), background = null, properties = TextRenderProperties(scale = 1.2f))
    }
}
