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

package org.libreblock.gui.rendering.gui.gui.screen.container

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.container.Container
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasArea
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.items.ContainerItemsElement
import org.libreblock.gui.rendering.gui.gui.AbstractLayout
import org.libreblock.gui.rendering.gui.gui.screen.Screen
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.util.vec.vec2.Vec2Util.isGreater
import it.unimi.dsi.fastutil.ints.Int2ObjectMap

abstract class ContainerScreen<C : Container>(
    guiRenderer: GUIRenderer,
    val container: C,
    items: Int2ObjectMap<AtlasArea>,
) : Screen(guiRenderer), AbstractLayout<Element> {
    protected open val containerElement = ContainerItemsElement(guiRenderer, container, items).apply { parent = this@ContainerScreen }
    override val menuBlur get() = false
    override var activeElement: Element? = null
    override var activeDragElement: Element? = null
    protected open val customRenderer: Boolean = false

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        if (customRenderer) {
            return
        }
        forceRenderContainerScreen(offset, consumer, options)
    }

    protected open fun forceRenderContainerScreen(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        containerElement.render(offset, consumer, options)
    }

    override fun forceSilentApply() {
        super.forceSilentApply()
        containerElement.apply()
    }

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        if (position isGreater containerElement.size) {
            return null
        }
        return Pair(containerElement, position)
    }

    override fun onOpen() {
        guiRenderer.context.requireSession().player.items.opened = container
    }

    override fun onClose() {
        super.onClose()
        container.close()
    }
}
