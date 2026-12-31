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

package org.libreblock.gui.rendering.gui.gui.screen.social

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.social.SocialList
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.narrator.Narratable
import org.libreblock.gui.narrator.NarratableEntry
import org.libreblock.gui.narrator.NarrationElements
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.GuiAnimation
import org.libreblock.gui.rendering.gui.mesh.consumer.ClippedGuiVertexConsumer.Companion.scissor
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.Rect
import org.libreblock.gui.rendering.gui.widgets.ScrollingLabel
import org.libreblock.gui.rendering.gui.widgets.WidgetSound
import org.libreblock.gui.rendering.system.window.CursorShapes
import org.libreblock.gui.rendering.system.window.KeyChangeTypes

/** One 208 by 29 player row (ui/social-accessibility 1.7). */
class SocialEntryElement(
    guiRenderer: GUIRenderer,
    val entry: SocialList.Entry,
    private val status: () -> ChatComponent,
    private val open: (SocialList.Entry) -> Unit,
) : Element(guiRenderer), Narratable {
    private val face = Face(guiRenderer, entry)
    private var hovered = false
    private var profileHovered = false
    private var popper: TextPopper? = null
    var focused = false
        private set
    override val canFocus get() = true

    val highlighted get() = hovered || focused

    init {
        _size = Vec2f(WIDTH, HEIGHT)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val width = size.x.toInt()
        face.render(offset + Vec2f(0, 1), consumer, options)
        if (entry.removed) canvas.fill(PROFILE.left, PROFILE.top, PROFILE.right, PROFILE.bottom, OFFLINE_SHADE)
        if (highlighted) {
            canvas.fill(PROFILE.left, PROFILE.top, PROFILE.right, PROFILE.bottom, HIGHLIGHT_SHADE)
            canvas.sprite(if (profileHovered) "friends/profile_highlighted" else "friends/profile", PROFILE.x, PROFILE.y, PROFILE.width, PROFILE.height)
        }
        canvas.text(TextComponent(entry.name), TEXT_LEFT, NAME_TOP)
        status(canvas, width)
        val outline = when {
            focused -> 0xFFFFFFFF.toInt()
            hovered -> HOVER_OUTLINE
            else -> return
        }
        outline(canvas, -1, 0, width + 1, HEIGHT.toInt() - 1, outline)
    }

    /** The status line from x 31, at most to the row's right edge − 2, scrolling when wider (ui/widgets statement 29). */
    private fun status(canvas: HudCanvas, width: Int) {
        val text = status()
        val right = width - 2
        val textWidth = canvas.width(text)
        if (textWidth <= right - TEXT_LEFT) return canvas.text(text, TEXT_LEFT, STATUS_TOP, SocialList.statusColor(entry))
        GuiAnimation.mark()
        val clipped = HudCanvas(guiRenderer, canvas.offset, canvas.consumer.scissor(canvas.offset.x + TEXT_LEFT, canvas.offset.y + STATUS_TOP, canvas.offset.x + right, canvas.offset.y + STATUS_TOP + ScreenSpec.FONT_HEIGHT), canvas.options)
        clipped.text(text, ScrollingLabel.textLeft(TEXT_LEFT, right, (TEXT_LEFT + right) / 2, textWidth, ScrollingLabel.clock()), STATUS_TOP, SocialList.statusColor(entry))
    }

    private fun outline(canvas: HudCanvas, x: Int, y: Int, width: Int, height: Int, color: Int) {
        canvas.fill(x, y, x + width, y + 1, color)
        canvas.fill(x, y + height - 1, x + width, y + height, color)
        canvas.fill(x, y + 1, x + 1, y + height - 1, color)
        canvas.fill(x + width - 1, y + 1, x + width, y + height - 1, color)
    }

    override fun narratable() = NarratableEntry(this, focused, hovered) { output ->
        output.add(NarrationElements.TITLE, entry.name, status().plain)
        if (!focused) return@NarratableEntry output.add(NarrationElements.USAGE, output.tr("gui.player_interactions.narration.entry", entry.name))
        val profile = output.nest()
        val label = profile.tr("gui.friends.player_options")
        WidgetNarration.button(profile, WidgetNarration.buttonTitle(profile, label), true, true, label)
    }

    override fun forceSilentApply() {
        cacheUpToDate = false
    }

    private fun onProfile(position: Vec2f) = PROFILE.contains(position.x.toDouble(), position.y.toDouble())

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        if (button != MouseButtons.LEFT || action != MouseActions.PRESS) return true
        if (highlighted && onProfile(position)) open()
        return true
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (!focused || type == KeyChangeTypes.RELEASE || (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_KP_ENTER && key != KeyCodes.KEY_SPACE)) return false
        open()
        return true
    }

    private fun open() {
        WidgetSound.playClick(guiRenderer)
        onMouseLeave()
        open(entry)
    }

    override fun onFocusChange(focused: Boolean) {
        this.focused = focused
        cacheUpToDate = false
    }

    override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
        hovered = true
        return onMouseMove(position, absolute)
    }

    override fun onMouseMove(position: Vec2f, absolute: Vec2f): Boolean {
        val over = onProfile(position)
        val active = over || (focused && guiRenderer.widgetInput.inputType.isKeyboard)
        if (active && popper == null) popper = TextPopper(guiRenderer, absolute, ScreenText.tr(context, "gui.friends.player_options"), widget = Popper.widget(this, position, absolute).let { PROFILE.copy(x = it.x + PROFILE.x, y = it.y + PROFILE.y) }).apply { show() }
        if (!active) hidePopper()
        profileHovered = active
        if (over) guiRenderer.requestCursor(this, CursorShapes.HAND) else guiRenderer.releaseCursor(this)
        cacheUpToDate = false
        return true
    }

    override fun onMouseLeave(): Boolean {
        hovered = false
        profileHovered = false
        hidePopper()
        guiRenderer.releaseCursor(this)
        cacheUpToDate = false
        return true
    }

    private fun hidePopper() {
        popper?.let { guiRenderer.popper -= it }
        popper = null
    }

    override fun onClose() {
        hidePopper()
        guiRenderer.releaseCursor(this)
        super.onClose()
    }

    /** The player face widget: the 24 by 24 face and hat inside a 1 pixel black border (ui/social-accessibility). */
    class Face(guiRenderer: GUIRenderer, entry: SocialList.Entry) : Element(guiRenderer) {
        private val face = face(guiRenderer, entry)

        init {
            _size = Vec2f(FACE, FACE)
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            HudCanvas(guiRenderer, offset, consumer, options).fill(0, 0, FACE.toInt(), FACE.toInt(), BORDER)
            for (layer in face) layer.render(offset + Vec2f(1, 1), consumer, options)
        }

        override fun forceSilentApply() {
            cacheUpToDate = false
        }
    }

    companion object {
        const val FACE = 26.0f
        const val WIDTH = 208.0f
        const val HEIGHT = 29.0f

        /** The profile button over the face, relative to the row. */
        val PROFILE = Rect(1, 2, 24, 24)
        const val TEXT_LEFT = 31
        const val NAME_TOP = 5
        const val STATUS_TOP = 16
        const val BORDER = 0xFF000000.toInt()
        const val OFFLINE_SHADE = 0xBE000000.toInt()
        const val HIGHLIGHT_SHADE = 0xA0909090.toInt()
        const val HOVER_OUTLINE = 0xFF808080.toInt()

        /** The head and hat regions of the 64 by 64 skin, drawn in this order. */
        val LAYERS = listOf(Vec2f(8.0f / 64, 8.0f / 64) to Vec2f(16.0f / 64, 16.0f / 64), Vec2f(40.0f / 64, 8.0f / 64) to Vec2f(48.0f / 64, 16.0f / 64))

        fun face(guiRenderer: GUIRenderer, entry: SocialList.Entry): List<DynamicImageElement> {
            val layers = LAYERS.map { (start, end) -> DynamicImageElement(guiRenderer, null, uvStart = start, uvEnd = end, size = Vec2f(24, 24)) }
            val properties = guiRenderer.context.session?.let { session -> session.tabList.exclusive { session.tabList.uuid[entry.uuid] } }?.properties
            val skins = guiRenderer.context.textures.skins
            fun update() = skins.getSkin(entry.uuid, properties)?.texture.let { texture -> for (layer in layers) layer.texture = texture }
            update()
            skins.lookup(entry.uuid, properties?.textures).thenRun { update() }
            return layers
        }
    }
}
