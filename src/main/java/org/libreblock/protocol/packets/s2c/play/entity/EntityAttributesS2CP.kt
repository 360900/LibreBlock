/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */
package org.libreblock.protocol.packets.s2c.play.entity

import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.data.registries.effects.attributes.container.AttributeModifier
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.registries.effects.attributes.AttributeOperations
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.s2c.PlayS2CPacket
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

class EntityAttributesS2CP(buffer: PlayInByteBuffer) : PlayS2CPacket {
    val entityId: Int = buffer.readEntityId()
    val attributes: List<Attribute> = buffer.readArray(buffer.readVarInt().also { check(it in 0..MAX_ATTRIBUTES) { "Attribute count $it outside 0..$MAX_ATTRIBUTES" } }) {
        Attribute(
            id = buffer.readVarInt().also { buffer.session.registries.attribute[it] },
            value = buffer.readDouble(),
            modifiers = buffer.readArray { Modifier(buffer.readResourceLocation(), buffer.readDouble(), AttributeOperations.VALUES.getOrNull(buffer.readVarInt()) ?: AttributeOperations.ADD) }.toList(),
        )
    }.toList()

    /** Replaces base and modifiers of each listed attribute in order; a non-living entity or a repeated modifier id is a handling error (other/gaps-12 statement 4). */
    override fun handle(session: PlaySession) {
        val entity = session.world.entities[entityId] ?: return
        if (entity !is LivingEntity) throw IllegalStateException("Attributes for the non-living entity ${entity.type.identifier}")
        for (attribute in attributes) {
            val type = session.registries.attribute.getOrNull(attribute.id)?.let { MinecraftAttributes[it] } ?: continue
            if (type !in entity.attributes) continue
            if (type == MinecraftAttributes.SCALE) entity.deferScaleRefresh()
            val container = entity.attributes.getOrCreate(type)
            container.base = attribute.value
            container.clear()
            for (modifier in attribute.modifiers) {
                check(modifier.id !in container) { "Modifier ${modifier.id} is already applied to $type" }
                container += AttributeModifier(null, modifier.id, modifier.amount, modifier.operation)
            }
        }
    }

    override fun log(reducedLog: Boolean) {
        Log.log(LogMessageType.NETWORK_IN, LogLevels.VERBOSE) { "Entity attributes (entityId=$entityId, attributes=$attributes)" }
    }

    data class Attribute(val id: Int, val value: Double, val modifiers: List<Modifier>)

    data class Modifier(val id: ResourceLocation, val amount: Double, val operation: AttributeOperations)

    companion object {
        const val MAX_ATTRIBUTES = 128
    }
}
