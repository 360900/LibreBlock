/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.elements

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.entities.entities.player.properties.PlayerProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.primitive.DynamicImageElement
import java.util.UUID

/** The faces of the players that show. Each holds its skin and listens to it, also to a shared or default one that stays for good, so those that do not show have to be let go. */
class PlayerFaces(private val guiRenderer: GUIRenderer, private val size: Vec2f) {
    private val faces: MutableMap<UUID, Face> = HashMap()

    inner class Face {
        val face = DynamicImageElement(guiRenderer, null, uvStart = FACE_START, uvEnd = FACE_END, size = size)
        val hat = DynamicImageElement(guiRenderer, null, uvStart = HAT_START, uvEnd = HAT_END, size = size)

        fun update(uuid: UUID, properties: PlayerProperties?) {
            val texture = guiRenderer.context.textures.skins.getSkin(uuid, properties)?.texture
            if (face.texture === texture) return
            face.texture = texture
            hat.texture = texture
        }

        fun flip(flipped: Boolean) {
            face.flip(FACE_START, FACE_END, flipped)
            hat.flip(HAT_START, HAT_END, flipped)
        }

        private fun DynamicImageElement.flip(start: Vec2f, end: Vec2f, flipped: Boolean) {
            val uvStart = if (flipped) Vec2f(start.x, end.y) else start
            val uvEnd = if (flipped) Vec2f(end.x, start.y) else end
            if (this.uvStart != uvStart) this.uvStart = uvStart
            if (this.uvEnd != uvEnd) this.uvEnd = uvEnd
        }

        /** Ends the listening */
        fun release() {
            face.texture = null
            hat.texture = null
        }
    }

    /** The face of [uuid] with the skin it has now. */
    operator fun get(uuid: UUID, properties: PlayerProperties?): Face = faces.getOrPut(uuid) { Face() }.apply { update(uuid, properties) }

    /** Lets all but [shown] go. */
    fun retain(shown: Set<UUID>) {
        faces.entries.removeIf { (uuid, face) -> (uuid !in shown).also { if (it) face.release() } }
    }

    fun clear() = retain(emptySet())

    private companion object {
        val FACE_START = Vec2f(8.0f / 64, 8.0f / 64)
        val FACE_END = Vec2f(16.0f / 64, 16.0f / 64)
        val HAT_START = Vec2f(40.0f / 64, 8.0f / 64)
        val HAT_END = Vec2f(48.0f / 64, 16.0f / 64)
    }
}
