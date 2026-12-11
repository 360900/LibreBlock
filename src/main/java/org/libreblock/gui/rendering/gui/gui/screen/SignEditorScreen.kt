/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.cast.CastUtil.nullCast
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.entities.block.sign.SignBlockEntity
import org.libreblock.data.entities.block.sign.SignSides
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.font.renderer.element.CharSpacing
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.gui.elements.input.TextInputElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.BookSignSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.HudCanvas.Companion.argb
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.modding.event.events.OpenSignEditorEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.protocol.packets.c2s.play.block.SignTextC2SP

/** Sign editing (spec ui/screens statements 59 to 61). */
class SignEditorScreen(
    guiRenderer: GUIRenderer,
    val blockPosition: BlockPosition,
    val side: SignSides,
    val blockState: BlockState? = guiRenderer.context.requireSession().world[blockPosition],
    val blockEntity: SignBlockEntity? = guiRenderer.context.requireSession().world.getBlockEntity(blockPosition).nullCast(),
) : SpecScreen(guiRenderer, Backgrounds.IN_GAME) {
    private val path = blockState?.block?.identifier?.path ?: ""
    val hanging = "hanging" in path
    private val wall = "wall" in path
    private val wood = BookSignSpec.wood(path)
    private val colors = blockEntity?.get(side)?.let { BlockEntityRenderLogic.signText(it.dye, it.glowing, false) }
    private val properties = TextRenderProperties(charSpacing = CharSpacing(0.0f, BookSignSpec.lineHeight(hanging) - 8.0f), shadow = false, allowNewLine = false, fallbackColor = argb(colors?.color ?: 0xFF000000.toInt()))
    private val lines = Array(SignBlockEntity.LINES) {
        val filtering = guiRenderer.context.requireSession().profiles.gui.chat.textFiltering
        val sideProperties = blockEntity?.get(side)
        val text = if (filtering) sideProperties?.filtered?.get(it) else sideProperties?.text?.get(it)
        add(TextInputElement(guiRenderer, text?.message ?: "", BookSignSpec.SIGN_MAX_CHARS, properties = properties, background = null, cutAtSize = true, onChangeCallback = { changed() }))
    }
    private val done = button(tr("gui.done")) { guiRenderer.gui.pop() }
    override val menuBlur get() = false
    private var activeLine = 0

    init {
        for (line in lines) line.hideCursor()
        lines[0].showCursor()
        focus(lines[0])
    }

    private fun changed() {
        for (line in lines) {
            val index = line.value.indexOf('§')
            if (index >= 0) line.value = line.value.replace(Regex("§.?"), "")
        }
        blockEntity?.replace(side, Array(SignBlockEntity.LINES) { ChatComponent.of(lines[it].value, ignoreJson = true) })
    }

    override fun layout(width: Int, height: Int) {
        val lineHeight = BookSignSpec.lineHeight(hanging)
        val limit = guiRenderer.environment.profiles.gui.sign.limitLength
        val max = BookSignSpec.lineMax(hanging)
        val top = BookSignSpec.signTop(height, hanging)
        for ((index, line) in lines.withIndex()) {
            line.prefMaxSize = Vec2f(if (limit) max.toFloat() else width.toFloat(), lineHeight.toFloat())
            val boxWidth = BookSignSpec.boxWidth(line.size.x.toInt(), hanging, width)
            move(line, width / 2 - boxWidth / 2 + (boxWidth - line.size.x.toInt()) / 2, top + index * lineHeight)
        }
        val layout = ScreenSpec.HeaderFooter(width, height)
        move(done, layout.centerX(ScreenSpec.BUTTON_WIDTH), layout.footerButtonY)
    }

    override fun drawBackground(canvas: HudCanvas) {
        super.drawBackground(canvas)
        val title = tr(if (hanging) "hanging_sign.edit" else "sign.edit")
        canvas.text(title, ScreenSpec.centeredLeft(width / 2, canvas.width(title)), ScreenSpec.HeaderFooter(width, height).titleY)
        val image = BookSignSpec.signImage(width, height, hanging, wall)
        val sprite = ScreenSprites[guiRenderer, BookSignSpec.signTexture(wood, hanging)]
        canvas.sprite(sprite, image.x, image.y, image.width, image.height, v1 = image.v)
    }

    override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
        if (type != KeyChangeTypes.RELEASE) {
            when (key) {
                KeyCodes.KEY_ENTER, KeyCodes.KEY_KP_ENTER, KeyCodes.KEY_DOWN -> return select(activeLine + 1)
                KeyCodes.KEY_UP -> return select(activeLine - 1)
                else -> Unit
            }
        }
        lines[activeLine].onKey(key, type)
        return true
    }

    private fun select(index: Int): Boolean {
        lines[activeLine].hideCursor()
        lines[activeLine].unmark()
        activeLine = Math.floorMod(index, lines.size)
        lines[activeLine].showCursor()
        focus(lines[activeLine])
        return true
    }

    override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
        val element: Element? = getAt(position)?.first
        val index = lines.indexOf(element)
        if (index >= 0 && action == MouseActions.PRESS && index != activeLine) select(index)
        return super.onMouseAction(position, button, action, count)
    }

    override fun onCharPress(char: Int): Boolean {
        if (char == '§'.code) return true
        lines[activeLine].onCharPress(char)
        forceSilentApply()
        return true
    }

    override fun onClose() {
        super.onClose()
        guiRenderer.context.requireSession().connection.send(SignTextC2SP(blockPosition, side, Array(SignBlockEntity.LINES) { ChatComponent.of(lines[it].value, ignoreJson = true) }))
    }

    override fun tick() {
        super.tick()
        lines[activeLine].tick()
        val session = guiRenderer.context.requireSession()
        val entity = session.world.getBlockEntityOrNull(blockPosition)
        val player = session.player
        val range = player.attributes[MinecraftAttributes.BLOCK_INTERACTION_RANGE] + 4.0
        val eye = player.physics.position + Vec3d(0.0, player.physics.eyeY - player.physics.position.y, 0.0)
        val dx = maxOf(blockPosition.x - eye.x, 0.0, eye.x - (blockPosition.x + 1.0))
        val dy = maxOf(blockPosition.y - eye.y, 0.0, eye.y - (blockPosition.y + 1.0))
        val dz = maxOf(blockPosition.z - eye.z, 0.0, eye.z - (blockPosition.z + 1.0))
        if (entity !== blockEntity || dx * dx + dy * dy + dz * dz >= range * range) close()
    }

    companion object {

        fun register(guiRenderer: GUIRenderer) {
            guiRenderer.context.events.listen<OpenSignEditorEvent> { guiRenderer.gui.push(SignEditorScreen(guiRenderer, it.position, it.side)) }
        }
    }
}
