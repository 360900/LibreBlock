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

package org.libreblock.gui.rendering.gui.hud.elements.hotbar

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import org.libreblock.gui.rendering.gui.gui.screen.container.CreativeScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.input.interaction.spectator.SpectatorMenu
import org.libreblock.input.interaction.spectator.SpectatorMenu.*
import java.util.*
import kotlin.math.floor

/** The spectator menu hotbar and its prompt (ui/hud statements 24a and 24b, ui/spectator-menu statements 6 and 23 to 28). */
class SpectatorHotbar(private val guiRenderer: GUIRenderer) {
    private val context = guiRenderer.context
    private val session = context.requireSession()
    private val handler get() = session.camera.interactions.spectatorMenu
    private val faces: MutableMap<UUID, Pair<DynamicImageElement, DynamicImageElement>> = HashMap()

    fun draw(canvas: HudCanvas) {
        val handler = handler
        val menu = handler.menu
        val fade = menu.frame(handler.clock())
        if (fade <= 0.0f || !menu.open) return
        val alpha = floor(fade * 255).toInt()
        val width = canvas.width
        val y = floor(canvas.height - 22 * fade).toInt()
        canvas.sprite("hud/hotbar", HudSpec.hotbarX(width), y, 182, 22, HudCanvas.alpha(alpha))
        val selected = menu.selected
        if (selected >= 0) canvas.sprite("hud/hotbar_selection", HudSpec.selectionX(width, selected), y - 1, 24, 23, HudCanvas.alpha(alpha))
        for (slot in 0 until SpectatorMenu.SLOTS) {
            val entry = menu.slot(slot) ?: continue
            val x = HudSpec.itemX(width, slot)
            val top = y + 3
            icon(canvas, entry, x, top, if (entry.enabled) 1.0f else SpectatorMenu.DISABLED_BRIGHTNESS, fade)
            if (!entry.enabled || alpha <= 0) continue
            val label = TextComponent(KeyDisplayNames.of(session, CreativeScreen.hotbarKey(slot)))
            canvas.text(label, x + 17 - canvas.width(label), top + 9, HudCanvas.alpha(alpha))
        }
        val prompt = menu.prompt(session.language) ?: return
        val promptWidth = canvas.width(prompt)
        canvas.textWithBackdrop(prompt, (width - promptWidth) / 2, canvas.height - 35, promptWidth, HudCanvas.alpha(alpha))
    }

    private fun icon(canvas: HudCanvas, entry: Entry, x: Int, y: Int, brightness: Float, fade: Float) {
        val tint = HudCanvas.alpha(floor(fade * 255).toInt(), floor(brightness * 255).toInt().let { it shl 16 or (it shl 8) or it })
        when (entry) {
            is CategoryEntry -> canvas.sprite(entry.sprite, x, y, 16, 16, tint)
            is PageEntry -> canvas.sprite(if (entry.next) "spectator/scroll_right" else "spectator/scroll_left", x, y, 16, 16, tint)
            CloseEntry -> canvas.sprite("spectator/close", x, y, 16, 16, tint)
            is PlayerEntry -> face(canvas, entry, x, y, fade)
            is TeamEntry -> {
                entry.team.formatting.color?.let { canvas.fill(x + 1, y + 1, x + 15, y + 15, HudCanvas.alpha(0, it.rgb)) }
                face(canvas, entry.icon, x, y, fade)
            }
        }
    }

    private fun face(canvas: HudCanvas, entry: PlayerEntry, x: Int, y: Int, fade: Float) {
        val (face, hat) = faces.getOrPut(entry.uuid) { Pair(DynamicImageElement(guiRenderer, null, uvStart = FACE_START, uvEnd = FACE_END, size = FACE_SIZE), DynamicImageElement(guiRenderer, null, uvStart = HAT_START, uvEnd = HAT_END, size = FACE_SIZE)) }
        val texture = context.textures.skins.getSkin(entry.uuid, entry.player.properties)?.texture
        if (face.texture !== texture) {
            face.texture = texture
            hat.texture = texture
        }
        val alpha = floor(fade * 255) / 255
        canvas.element(face, x + 2.0f, y + 2.0f, alpha)
        canvas.element(hat, x + 2.0f, y + 2.0f, alpha)
    }

    companion object {
        private val FACE_SIZE = Vec2f(12, 12)
        private val FACE_START = Vec2f(8.0f / 64, 8.0f / 64)
        private val FACE_END = Vec2f(16.0f / 64, 16.0f / 64)
        private val HAT_START = Vec2f(40.0f / 64, 8.0f / 64)
        private val HAT_END = Vec2f(48.0f / 64, 16.0f / 64)
    }
}
