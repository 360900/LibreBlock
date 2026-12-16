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
package org.libreblock.data.entities.entities.vehicle

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.protocol.network.session.play.PlaySession

class CommandBlockMinecart(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : AbstractMinecart(session, entityType, data, position, rotation) {

    override val defaultBlock
        get() = session.registries.block[minecraft("command_block")]?.states?.default

    @get:SynchronizedEntityData
    val command: String
        get() = data.get(COMMAND_DATA, "")

    @get:SynchronizedEntityData
    val lastOutput: ChatComponent
        get() = data.getChatComponent(LAST_OUTPUT_DATA, "")

    var trackOutput = true

    fun clearLastOutput() {
        data[LAST_OUTPUT_DATA] = ChatComponent.EMPTY
    }


    companion object : EntityFactory<CommandBlockMinecart> {
        override val identifier = minecraft("command_block_minecart")
        private val COMMAND_DATA = EntityDataField("MINECART_COMMAND_BLOCK_COMMAND")
        private val LAST_OUTPUT_DATA = EntityDataField("MINECART_COMMAND_BLOCK_LAST_OUTPUT")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): CommandBlockMinecart {
            return CommandBlockMinecart(session, entityType, data, position, rotation)
        }
    }
}
