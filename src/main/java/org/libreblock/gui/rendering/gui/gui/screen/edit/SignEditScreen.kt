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

package org.libreblock.gui.rendering.gui.gui.screen.edit

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.gui.screen.edit.EditScreenSpec.Rect
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.packets.c2s.play.block.SignTextC2SP

/** Sign and hanging sign editor (statements 20 to 24). */
class SignEditScreen(guiRenderer: GUIRenderer, val position: BlockPosition, val side: SignSides, val entity: SignBlockEntity) : EditScreen(guiRenderer) {
    override val pausesGame: Boolean get() = false
    override val capturesTextInput: Boolean get() = true
    private val path = entity.state.block.identifier.path
    val hanging = "hanging" in path
    val wall = "wall" in path
    val wood = path.removeSuffix("_sign").removeSuffix("_hanging").removeSuffix("_wall").takeIf { it in EditScreenSprites.WOODS } ?: "oak"
    private val text = entity[side]
    private val textColor = text.color
    private val dye = text.dye
    private val glowing = text.glowing
    private val color = EditScreenSpec.signTextColor(text.dye, text.glowing)
    private val maxWidth = EditScreenSpec.signMaxWidth(hanging)
    private val properties = TextRenderProperties(shadow = false, allowNewLine = false, charSpacing = COMPACT_SPACING, fallbackColor = argb(color))
    private val lines = Array(SignBlockEntity.LINES) {
        val lines = if (session.account.textFiltering) text.filtered else text.text
        EditTextInput(guiRenderer, lines.getOrNull(it)?.message ?: "", EditScreenSpec.SIGN_LINE_LENGTH, properties,
            filter = EditScreenSpec::filterSignInsert,
            accept = { old, new -> !guiRenderer.environment.profiles.gui.sign.limitLength || EditScreenSpec.acceptSignLine(old, new, maxWidth) { line -> textWidth(line) } },
            onChange = { changed() },
        )
    }
    private val boxes = arrayOfNulls<Widget>(SignBlockEntity.LINES)
    private var done: Widget? = null
    private var hidden = false

    override fun layout(width: Int, height: Int, resize: Boolean) {
        val lineHeight = EditScreenSpec.signLineHeight(hanging)
        val top = EditScreenSpec.signStackTop(height, hanging)
        for ((index, line) in lines.withIndex()) {
            val boxWidth = EditScreenSpec.signBoxWidth(textWidth(line.value), maxWidth, width)
            val rect = Rect((width - boxWidth) / 2, top + index * lineHeight, boxWidth, lineHeight)
            boxes[index]?.let { it.rect = rect } ?: run { boxes[index] = add(line, rect, centered = true) }
        }
        val done = EditScreenSpec.signDone(width, height)
        this.done?.let { it.rect = done } ?: run { this.done = button(translate("gui.done"), done) { close() } }
        if (!resize) focusField(boxes[0])
    }

    /** A focused sign line is always in edit mode, also after Up or Down arrow navigation. */
    override fun onFocus(previous: Widget?, widget: Widget?) {
        (previous?.element as? EditTextInput)?.moveToEnd()
        (widget?.element as? EditTextInput)?.enterEditMode()
    }

    private fun changed() {
        entity.replace(side, Array<ChatComponent>(SignBlockEntity.LINES) { TextComponent(lines[it].value) }, textColor, dye, glowing)
        cacheUpToDate = false
    }

    private fun focusedLine() = boxes.indexOf(focused)

    override fun keyBefore(key: KeyCodes): Boolean {
        val line = focusedLine()
        when (key) {
            KeyCodes.KEY_UP -> if (line > 0) focus(boxes[line - 1]) else if (focused === done) focus(boxes[3]) else return false
            KeyCodes.KEY_DOWN -> if (line in 0 until 3) focus(boxes[line + 1]) else if (line == 3) focus(done) else return false
            KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER -> if (line >= 0) {
                val next = boxes[EditScreenSpec.nextSignLine(line)]
                focus(next)
                (next?.element as? EditTextInput)?.moveToEnd()
            } else return false
            else -> return false
        }
        return true
    }

    override fun narration() = translate(if (hanging) "hanging_sign.edit" else "sign.edit").plain

    override fun drawBackground(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val title = translate(if (hanging) "hanging_sign.edit" else "sign.edit")
        drawText(title, ScreenSpec.alignX(width, textWidth(title)), (HEADER - 9) / 2, EditScreenSpec.TITLE_COLOR, consumer, options, offset, shadow = true)
        val sprite = EditScreenSprites[guiRenderer, if (hanging) "hanging_sign/$wood" else if (wall) "sign/$wood/wall" else "sign/$wood"] ?: return
        val scale = EditScreenSpec.signScale(hanging)
        val rect = EditScreenSpec.signSprite(hanging, wall)
        val origin = Vec2f(width / 2.0f + rect.x * scale, height / 2.0f + rect.y * scale)
        AtlasImageElement(guiRenderer, sprite, size = Vec2f(rect.width * scale, rect.height * scale)).render(offset + origin, consumer, options)
    }

    override fun tick() {
        super.tick()
        val player = session.player
        val range = player.attributes[MinecraftAttributes.BLOCK_INTERACTION_RANGE]
        val eye = player.physics.position
        if (session.world.getBlockEntityOrNull(position) !== entity || !EditScreenSpec.signInRange(eye.x, player.physics.eyeY, eye.z, position.x, position.y, position.z, range)) {
            close()
        }
    }

    override fun onHide() {
        super.onHide()
        focus(null)
        hidden = true
        send()
    }

    override fun onOpen() {
        hidden = false
        super.onOpen()
    }

    override fun onClose() {
        super.onClose()
        if (!hidden) send()
    }

    private fun send() {
        session.connection.send(SignTextC2SP(position, side, Array<ChatComponent>(SignBlockEntity.LINES) { TextComponent(lines[it].value) }))
    }

    companion object {
        const val HEADER = 33
    }
}
