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

package org.libreblock.gui.rendering.gui.gui.popper.item

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.item.behavior.ItemTooltipGenerator
import org.libreblock.data.registries.item.items.DurableItem
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.MouseTrackedPopper
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect

class ItemInfoPopper(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    val stack: ItemStack,
    val lines: List<ChatComponent>? = null,
    val wrap: Boolean = true,
    widget: Rect? = null,
) : MouseTrackedPopper(guiRenderer, position, widget = widget) {
    private val titleElement = TextElement(guiRenderer, "", background = null, parent = this)
    private val bodyElement = TextElement(guiRenderer, "", background = null, parent = this)
    override val tooltipSprites get() = context.sessionOrPreparing?.let { ContainerTooltips.styleSprites(it, stack) } ?: Popper.DEFAULT_SPRITES

    init {
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)

        titleElement.render(offset, consumer, options)
        if (bodyElement.size.y > 0.0f) bodyElement.render(offset + Vec2f(0.0f, titleElement.size.y + 2.0f), consumer, options)
    }

    override fun forceSilentApply() {
        val session = context.sessionOrPreparing
        val ctx = ItemTooltipGenerator.TooltipContext(
            translator = session?.language ?: IntegratedLanguage.LANGUAGE,
            registries = session?.registries,
            tags = session?.tags,
            advanced = context.environmentOrNull?.profiles?.gui?.hud?.advancedItemTooltips == true,
            creative = session?.player?.gamemode == Gamemodes.CREATIVE,
            hasPlayer = session != null,
            gamemasterPermission = session?.player?.permissionLevel?.let { it >= 2 } ?: false,
            tickRate = session?.world?.ticks?.rate ?: 20.0f,
            difficulty = session?.world?.difficulty?.difficulty ?: Difficulties.NORMAL,
            isFeatureEnabled = { item -> session == null || ItemRules.enabled(session, ItemStack(item)) },
            mapData = { id -> session?.world?.maps?.get(id)?.let { ItemTooltipGenerator.MapData(it.scale.toInt(), it.locked) } },
        )
        val lines = lines ?: ItemTooltipGenerator.generate(stack, ctx)
        val maxSize = if (wrap && ItemTooltipGenerator.shouldSplitLines(stack, session?.registries)) Vec2f(170.0f, -1.0f) else Vec2f(-1.0f, -1.0f)
        titleElement.prefMaxSize = maxSize
        titleElement._chatComponent = lines.firstOrNull() ?: BaseComponent()
        titleElement.forceSilentApply()
        val body = BaseComponent()
        for ((index, line) in lines.drop(1).withIndex()) {
            if (index > 0) body += "\n"
            body += line
        }
        bodyElement.prefMaxSize = maxSize
        bodyElement._chatComponent = body
        bodyElement.forceSilentApply()
        recalculateSize()
        super.forceSilentApply()
    }

    override fun onChildChange(child: Element) {
        recalculateSize()
    }

    private fun recalculateSize() {
        val title = titleElement.size
        val body = bodyElement.size
        size = Vec2f(maxOf(title.x, body.x), if (body.y > 0.0f) title.y + 2.0f + body.y else title.y)
    }
}
