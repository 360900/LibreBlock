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
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.container.Container
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.atlas.AtlasArea
import org.libreblock.gui.rendering.gui.atlas.AtlasElement
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.items.ItemElement
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.gui.dragged.Dragged
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookCanvas
import org.libreblock.gui.rendering.gui.gui.screen.container.recipe.RecipeBookElement
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.util.vec.vec2.Vec2Util.isSmaller
import org.libreblock.recipes.book.RecipeBookMenu
import org.libreblock.recipes.book.RecipeBookWidget
import it.unimi.dsi.fastutil.ints.Int2ObjectMap
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap

abstract class BackgroundedContainerScreen<C : Container>(
    guiRenderer: GUIRenderer,
    container: C,
    protected val atlasElement: AtlasElement?,
    items: Int2ObjectMap<AtlasArea> = atlasElement?.slots ?: Int2ObjectOpenHashMap(),
) : ContainerScreen<C>(guiRenderer, container, items), AsyncDrawable {
    protected val containerBackground = AtlasImageElement(guiRenderer, atlasElement)
    override val customRenderer: Boolean get() = true

    /** Where the recipe book toggle sits, or null for screens without a recipe book. */
    protected open val recipeBookAnchor: RecipeBookWidget.ToggleAnchor? get() = null
    protected open val largeResultGhost: Boolean get() = true
    val recipeBook: RecipeBookElement? = createRecipeBook()
    private var escapeConsumed = false

    private fun createRecipeBook(): RecipeBookElement? {
        val anchor = recipeBookAnchor ?: return null
        val menu = RecipeBookMenu.of(container) ?: return null
        val session = guiRenderer.context.session ?: return null
        val widget = RecipeBookWidget(session, container, menu, anchor, containerBackground.size.x.toInt()) { if (guiRenderer.environment.profiles.audio.gui.button) session.world.audio?.play2D(CLICK) }
        widget.layout(guiRenderer.scaledSize.x.toInt(), guiRenderer.scaledSize.y.toInt())
        return RecipeBookElement(guiRenderer, widget, largeResultGhost)
    }

    private val narrow: Boolean get() = recipeBook?.widget?.let { it.visible && !it.wide } ?: false

    private fun centerOffset(): Vec2f {
        val center = (size - containerBackground.size) / 2
        val widget = recipeBook?.widget ?: return center
        return Vec2f(widget.imageLeft.toFloat(), center.y)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val centerOffset = offset + centerOffset()
        super.forceRender(centerOffset, consumer, options)
        containerBackground.render(centerOffset, consumer, options)
        forceRenderImage(centerOffset, consumer, options)
        val book = recipeBook
        if (!narrow) forceRenderContainerScreen(centerOffset, consumer, options)
        if (book == null) return
        val mouse = guiRenderer.currentMousePosition
        val mouseX = mouse.x.toInt()
        val mouseY = mouse.y.toInt()
        val canvas = RecipeBookCanvas(guiRenderer, offset, consumer, options)
        if (!narrow) {
            book.drawGhost(canvas) { slot -> slotPosition(slot, centerOffset - offset) }
            book.drawToggle(canvas, mouseX, mouseY)
        }
        if (book.widget.visible) {
            if (narrow) {
                background.render(Vec2f.EMPTY, consumer, options)
                containerBackground.render(centerOffset, consumer, options)
                forceRenderImage(centerOffset, consumer, options)
            }
            book.draw(offset, consumer, options, mouseX, mouseY)
        }
        val tooltip = (if (book.widget.visible) book.tooltip(mouseX, mouseY) else null)
            ?: (if (!narrow && book.toggleHovered(mouseX, mouseY)) book.toggleTooltip() else null)
            ?: ghostTooltip(book, mouse, centerOffset - offset)
        if (tooltip != null) canvas.tooltip(tooltip, mouseX, mouseY)
    }

    private fun ghostTooltip(book: RecipeBookElement, mouse: Vec2f, image: Vec2f): List<ChatComponent>? {
        if (narrow) return null
        val element = getAt(mouse)?.first as? ItemElement ?: return null
        if (element.stack != null) return null
        val stack = book.ghostStack(element.slotId) ?: return null
        return RecipeBookCanvas.lines(stack, guiRenderer.context.requireSession().language)
    }

    private fun slotPosition(slot: Int, image: Vec2f): Pair<Int, Int>? {
        val area = containerElement.slots[slot] ?: return null
        val inset = if (area.size.x > 20) 4 else 0
        return Pair((image.x + area.start.x).toInt() + inset, (image.y + area.start.y).toInt() + inset)
    }

    /** Draws the parts of the container image drawn with the background, such as progress arrows. */
    protected open fun forceRenderImage(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) = Unit

    override fun getAt(position: Vec2f): Pair<Element, Vec2f>? {
        if (narrow) return null
        val centerOffset = centerOffset()
        if (position isSmaller centerOffset) {
            return null
        }
        val start = position - centerOffset

        return getContainerAt(start) ?: super.getAt(position - centerOffset)
    }

    protected open fun getContainerAt(position: Vec2f): Pair<Element, Vec2f>? = null

    private fun pressBook(position: Vec2f, button: MouseButtons): Boolean {
        val book = recipeBook ?: return false
        val x = position.x.toInt()
        val y = position.y.toInt()
        if (book.press(x, y, button)) return true
        if (!narrow && button == MouseButtons.LEFT && book.toggleHovered(x, y)) {
            book.widget.pressToggle()
            return true
        }
        (getAt(position)?.first as? ItemElement)?.let { book.widget.slotClicked(it.slotId) }
        return false
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (action == MouseActions.PRESS && pressBook(position, button)) return true
        return super.onMouseAction(position, button, action, count)
    }

    override fun onDragMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int, draggable: Dragged): Element? {
        if (action == MouseActions.PRESS && pressBook(position, button)) return this
        return super.onDragMouseAction(position, button, action, count, draggable)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        val book = recipeBook ?: return super.onKey(key, type)
        if (key == KeyCodes.KEY_ESCAPE) {
            if (type == KeyChangeTypes.PRESS) escapeConsumed = book.widget.escape()
            if (type == KeyChangeTypes.RELEASE && escapeConsumed) context.queue += { escapeConsumed = false }
            if (escapeConsumed) return true
        }
        if (book.key(key, type)) return true
        return super.onKey(key, type)
    }

    override fun onCharPress(char: Int): Boolean {
        if (recipeBook?.char(char) == true) return true
        return super.onCharPress(char)
    }

    override var canPop: Boolean
        get() = !escapeConsumed
        set(value) = Unit

    override fun tick() {
        super.tick()
        recipeBook?.widget?.tick()
    }

    override fun drawAsync() {
        val book = recipeBook ?: return
        val widget = book.widget
        val width = guiRenderer.scaledSize.x.toInt()
        val height = guiRenderer.scaledSize.y.toInt()
        if (width != widget.width || height != widget.height) widget.layout(width, height)
        book.frame()
        cacheUpToDate = false
    }

    private companion object {
        val CLICK = minecraft("ui.button.click")
    }
}
