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

package org.libreblock.data.entities.block

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.container.ItemStackUtil
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.DirectionUtil.rotateY
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.intArray
import org.libreblock.data.entities.block.BlockEntityNbt.itemStack
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.CampfireBlock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

private val SMOKE = minecraft("smoke")
private val COSY_SMOKE = minecraft("campfire_cosy_smoke")
private val SIGNAL_SMOKE = minecraft("campfire_signal_smoke")

class CampfireBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    val items: Array<ItemStack?> = arrayOfNulls(4)
    val cookingTimes = IntArray(4)
    val cookingTotalTimes = IntArray(4)

    override fun read(nbt: JsonObject) {
        for (index in items.indices) items[index] = null
        val data = nbt.list("Items") ?: emptyList()
        for (value in data) {
            val entry = value?.toJsonObject() ?: continue
            val slot = entry.int("Slot", 0)
            if (slot !in 0..3) continue
            itemStack(session, entry)?.let { items[slot] = it }
        }
        readTimes(nbt.intArray("CookingTimes"), cookingTimes)
        readTimes(nbt.intArray("CookingTotalTimes"), cookingTotalTimes)
    }

    private fun readTimes(data: IntArray?, target: IntArray) {
        if (data == null) {
            target.fill(0)
            return
        }
        for (index in 0 until minOf(4, data.size)) target[index] = data[index]
    }

    override fun tick() {
        val particle = session.world.particle ?: return
        val state = this.state
        if (state.getOrNull(BlockProperties.LIT) != true) return
        val random = session.world.random
        if (random.nextFloat() < 0.11f) {
            val smoke = if (state.getOrNull(BlockProperties.CAMPFIRE_SIGNAL_FIRE) == true) SIGNAL_SMOKE else COSY_SMOKE
            var made = 0
            while (made < random.nextInt(2) + 2) {
                made++
                particle.insert(session, smoke, burstPosition(random), MVec3d(0.0, 0.07, 0.0), alwaysVisible = true, override = true)
            }
        }

        val facing = HORIZONTAL[Math.floorMod(state.getFacing().campfireId, 4)]
        for ((index, item) in items.withIndex()) {
            if (item == null) continue
            if (random.nextFloat() >= 0.2f) continue
            val direction = HORIZONTAL[Math.floorMod(index + state.getFacing().campfireId, 4)]
            val clockwise = direction.rotateY()
            val position = Vec3d(
                position.x + 0.5 - direction.vector.x * DIRECTION_OFFSET + clockwise.vector.x * DIRECTION_OFFSET,
                position.y + 0.5,
                position.z + 0.5 - direction.vector.z * DIRECTION_OFFSET + clockwise.vector.z * DIRECTION_OFFSET,
            )
            repeat(4) { particle.insert(session, SMOKE, position, MVec3d(0.0, 5.0E-4, 0.0)) }
        }
    }

    private fun burstPosition(random: java.util.Random): Vec3d {
        val x = position.x + 0.5 + random.nextDouble() / 3.0 * sign(random.nextBoolean())
        val y = position.y + random.nextDouble() + random.nextDouble()
        val z = position.z + 0.5 + random.nextDouble() / 3.0 * sign(random.nextBoolean())
        return Vec3d(x, y, z)
    }

    private fun sign(value: Boolean) = if (value) 1 else -1

    companion object : BlockEntityFactory<CampfireBlockEntity> {
        override val identifier = minecraft("campfire")
        private val HORIZONTAL = arrayOf(Directions.SOUTH, Directions.WEST, Directions.NORTH, Directions.EAST)
        const val DIRECTION_OFFSET = 0.3125

        private val Directions.campfireId: Int
            get() = when (this) {
                Directions.NORTH -> 2
                Directions.SOUTH -> 0
                Directions.WEST -> 1
                Directions.EAST -> 3
                else -> 0
            }

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = CampfireBlockEntity(session, position, state)
    }
}
