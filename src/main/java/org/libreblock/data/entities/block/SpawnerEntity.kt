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

package org.libreblock.data.entities.block

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.Mannequin
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.animal.Rabbit
import org.libreblock.data.entities.entities.animal.horse.AbstractHorse
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.npc.villager.data.VillagerData
import org.libreblock.data.registries.blocks.registry.codec.BlockStateDataCodec
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponentDecoder
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.UUID

/** The spinning entity of a mob or trial spawner, loaded once per block entity load; [position] is its own clamped `Pos`. */
class SpawnerEntity(val entity: Entity, val position: Vec3d) {

    companion object {
        private const val HORIZONTAL_LIMIT = 30000512.0
        private const val VERTICAL_LIMIT = 20000000.0

        fun load(block: BlockEntity, data: JsonObject): SpawnerEntity? {
            val anchor = Vec3d(block.position.x + 0.5, block.position.y + 0.4, block.position.z + 0.5)
            return Loader(block.session, anchor).load(data)?.let { SpawnerEntity(it, position(data)) }
        }

        /** The entity's `Pos`, clamped on load, or the world origin without one. */
        fun position(entity: JsonObject?): Vec3d {
            val pos = entity?.list("Pos")?.takeIf { it.size == 3 } ?: return Vec3d.EMPTY
            fun axis(index: Int, limit: Double) = ((pos[index] as? Number)?.toDouble() ?: 0.0).coerceIn(-limit, limit)
            return Vec3d(axis(0, HORIZONTAL_LIMIT), axis(1, VERTICAL_LIMIT), axis(2, HORIZONTAL_LIMIT))
        }

        /** A positive `Fire` keeps the never-ticking entity burning. */
        fun fire(entity: JsonObject?): Int? = entity?.int("Fire", 0)?.toShort()?.toInt()?.takeIf { it > 0 }
    }

    private class Loader(private val session: PlaySession, private val position: Vec3d) {

        fun load(data: JsonObject): Entity? {
            val type = data.stringOrNull("id")?.let { runCatching { session.registries.entityType[it] }.getOrNull() } ?: return null
            val entity = type.build(session, position, EntityRotation.EMPTY, null, null)?.apply { init() } ?: return null
            entity._uuid = uuid(data["UUID"]) ?: UUID((entity.random.nextLong() and -0xf001L) or 0x4000L, (entity.random.nextLong() and 0x3fffffffffffffffL) or Long.MIN_VALUE)
            data.stringOrNull("Team")?.let { session.scoreboard.teams[it] }?.let { session.scoreboard.join(it, entity.uuid.toString()) }
            if (entity is TamableAnimal || entity is AbstractHorse) {
                val raw = data["Owner"]
                if (raw is String && raw.length in 1..16) return null
                val owner = if (raw is String) runCatching { UUID.fromString(raw) }.getOrNull() else uuid(raw)
                if (entity is TamableAnimal) entity.loadOwner(owner)
                if (entity is AbstractHorse) entity.owner = owner
            }
            val name = text(data["CustomName"])
            entity.data[Entity.CUSTOM_NAME_DATA] = name
            entity.data[Entity.CUSTOM_NAME_VISIBLE_DATA] = data.boolean("CustomNameVisible", false)
            when (entity) {
                is Rabbit -> if (name == null && data.int("RabbitType", 0) == 99) {
                    entity.data[Entity.CUSTOM_NAME_DATA] = session.languageView.forceTranslate(minecraft("entity.minecraft.killer_bunny"))
                }
                is Villager -> data.map("VillagerData")?.stringOrNull("profession")?.let { runCatching { session.registries.villagerProfession[it] }.getOrNull() }?.let {
                    entity.data[Villager.VILLAGER_DATA_DATA] = VillagerData(minecraft("plains"), it, 1)
                }
                is FallingBlockEntity -> entity.blockState = runCatching { BlockStateDataCodec.decode(session.registries, data["BlockState"] ?: "minecraft:sand") }.getOrNull()
                is ItemEntity -> BlockEntityNbt.itemStack(session, data["Item"])?.let { entity.data[ItemEntity.ITEM_DATA] = it }
                is Mannequin -> if (data.boolean("hide_description", false)) entity.data[Mannequin.DESCRIPTION_DATA] = null else text(data["description"])?.let { entity.data[Mannequin.DESCRIPTION_DATA] = it }
            }
            fire(data)?.let { entity.burningTime = it }
            for (passenger in data.list("Passengers").orEmpty()) passenger?.toJsonObject()?.let { load(it) }
            return entity
        }

        private fun uuid(raw: Any?): UUID? {
            if (raw !is IntArray || raw.size != 4) return null
            fun half(i: Int) = (raw[i].toLong() shl 32) or (raw[i + 1].toLong() and 0xFFFFFFFFL)
            return UUID(half(0), half(2))
        }

        private fun text(raw: Any?) = raw?.let { runCatching { ChatComponent.ofTree(TextComponentDecoder.decode(it), session.languageView, null, false) }.getOrNull() }
    }
}
