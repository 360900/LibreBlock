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
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.font.renderer.properties.FontProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.items.RawItemElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.popper.MouseTrackedPopper
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerSprites
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerTooltips
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.TooltipComponent
import org.libreblock.gui.rendering.gui.widgets.TooltipLayout
import org.libreblock.protocol.network.session.play.PlaySession

class ItemInfoPopper(
    guiRenderer: GUIRenderer,
    position: Vec2f,
    val stack: ItemStack,
    val lines: List<ChatComponent>? = null,
    val wrap: Boolean = true,
    widget: Rect? = null,
) : MouseTrackedPopper(guiRenderer, position, widget = widget) {
    private val titleElement = TextElement(guiRenderer, "", background = null, parent = this, properties = LINES)
    private val bodyElement = TextElement(guiRenderer, "", background = null, parent = this, properties = LINES)
    private val previewItems = HashMap<ItemStack, RawItemElement>()
    private var tooltip: TooltipLayout? = null
    private var preview: ContainerTooltips.BundlePreview? = null
    private var emptyDescription: List<ChatComponent> = emptyList()
    private var session: PlaySession? = null
    private var previewY = 0
    private var bodyY = 0
    override val tooltipSprites get() = context.sessionOrPreparing?.let { ContainerTooltips.styleSprites(it, stack) } ?: Popper.DEFAULT_SPRITES

    init {
        prefMaxSize = Vec2f(Float.MAX_VALUE, Float.MAX_VALUE)
        forceSilentApply()
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        super.forceRender(offset, consumer, options)
        titleElement.render(offset, consumer, options)
        if (bodyElement.size.y > 0.0f) bodyElement.render(offset + Vec2f(0.0f, bodyY.toFloat()), consumer, options)
        val preview = preview ?: return
        val session = session ?: return
        val canvas = ContainerSprites.Canvas(HudCanvas(guiRenderer, offset, consumer, options))
        ContainerTooltips.drawBundlePreview(canvas, session, preview, 0, previewY, -1, null, emptyDescription) { stack, x, y ->
            val item = previewItems.getOrPut(stack) { RawItemElement(guiRenderer, RawItemElement.DEFAULT_SIZE, stack, null) }
            item.render(offset + Vec2f(x.toFloat(), y.toFloat()), consumer, options)
        }
    }

    override fun forceSilentApply() {
        val session = context.sessionOrPreparing
        this.session = session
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
        val measure = { component: ChatComponent -> HudCanvas.width(guiRenderer, component) }
        val split = wrap && ItemTooltipGenerator.shouldSplitLines(stack, session?.registries)
        val (titleLines, bodyLines) = ContainerTooltips.splitTitle(lines, split, measure)
        val preview = session?.let { ContainerTooltips.bundlePreview(it, stack) }
        this.preview = preview
        emptyDescription = if (preview != null && preview.empty) ContainerTooltips.emptyDescription(session, measure) else emptyList()
        val previewHeight = preview?.let { ContainerTooltips.bundlePreviewHeight(it, emptyDescription) } ?: 0
        val tooltip = TooltipLayout(titleLines.map(measure) + bodyLines.map(measure), titleLines.size, preview?.let { TooltipComponent(96, previewHeight) })
        this.tooltip = tooltip
        previewY = if (preview == null) 0 else tooltip.offsets[if (titleLines.isEmpty()) 0 else titleLines.size]
        bodyY = if (bodyLines.isEmpty()) 0 else tooltip.offsets[titleLines.size + if (preview != null) 1 else 0]
        titleElement.prefMaxSize = UNBOUNDED
        titleElement._chatComponent = join(titleLines)
        titleElement.forceSilentApply()
        bodyElement.prefMaxSize = UNBOUNDED
        bodyElement._chatComponent = join(bodyLines)
        bodyElement.forceSilentApply()
        recalculateSize()
        super.forceSilentApply()
    }

    private fun join(lines: List<ChatComponent>): ChatComponent {
        if (lines.size <= 1) return lines.firstOrNull() ?: BaseComponent()
        val result = BaseComponent()
        for ((index, line) in lines.withIndex()) {
            if (index > 0) result += "\n"
            result += line
        }
        return result
    }

    override fun onChildChange(child: Element) {
        recalculateSize()
    }

    private fun recalculateSize() {
        val tooltip = tooltip ?: return
        _size = Vec2f(maxOf(tooltip.width, 0).toFloat(), maxOf(tooltip.height, 0).toFloat())
    }

    private companion object {
        val LINES = TextRenderProperties(charSpacing = CharSpacing(top = 0.0f, bottom = TooltipLayout.LINE_HEIGHT - FontProperties.CHAR_BASE_HEIGHT.toFloat()))
        val UNBOUNDED = Vec2f(Float.MAX_VALUE, Float.MAX_VALUE)
    }
}
