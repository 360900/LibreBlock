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
package org.libreblock.data.entities.entities.display

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextVisit.fixed
import org.libreblock.protocol.network.session.play.PlaySession

@Deprecated("TODO")
class TextDisplayEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : DisplayEntity(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val text: ChatComponent
        get() = data.get(TEXT, ChatComponent.EMPTY)

    @get:SynchronizedEntityData
    val lineWidth: Int
        get() = data.get(LINE_WIDTH, 200)

    @get:SynchronizedEntityData
    val backgroundColor: Int
        get() = data.get(BACKGROUND, 0x40000000)

    @get:SynchronizedEntityData
    val textOpacity: Int
        get() = data.get(TEXT_OPACITY, -1.toByte()).toInt() and 0xFF

    @get:SynchronizedEntityData
    val flags: Int
        get() = data.get(TEXT_DISPLAY_FLAGS, 0.toByte()).toInt()

    @Volatile var shownText: ChatComponent = ChatComponent.EMPTY
        private set
    @Volatile var shownLineWidth: Int = 200
        private set
    @Volatile var shownFlags: Int = 0
        private set

    /** Counts the times the shown text was laid out anew */
    @Volatile var shownRevision = 0
        private set

    init {
        shownText = text.fixed()
        shownLineWidth = lineWidth
        shownFlags = flags
        for (field in arrayOf(TEXT, LINE_WIDTH, BACKGROUND, TEXT_OPACITY, TEXT_DISPLAY_FLAGS)) {
            observeState(field)
            observeContent(field)
        }
        STATE.forEach(::observeContent)
    }

    override fun updateContent() {
        shownRevision++
        shownText = text.fixed()
        shownLineWidth = lineWidth
        shownFlags = flags
    }

    override fun state() = super.state().copy(textOpacity = textOpacity.toByte().toInt(), background = backgroundColor)

    companion object : EntityFactory<TextDisplayEntity> {
        override val identifier = minecraft("text_display")
        private val TEXT = EntityDataField("TEXT")
        private val LINE_WIDTH = EntityDataField("LINE_WIDTH")
        private val BACKGROUND = EntityDataField("BACKGROUND")
        private val TEXT_OPACITY = EntityDataField("TEXT_OPACITY")
        private val TEXT_DISPLAY_FLAGS = EntityDataField("TEXT_DISPLAY_FLAGS")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): TextDisplayEntity {
            return TextDisplayEntity(session, entityType, data, position, rotation)
        }
    }
}
