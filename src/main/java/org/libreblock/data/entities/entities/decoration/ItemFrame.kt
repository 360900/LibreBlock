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
package org.libreblock.data.entities.entities.decoration

import org.libreblock.data.entities.entities.EntityDistanceGates
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.data.Axes
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.entities.wawla.EntityWawlaProvider
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.abs
import kotlin.math.floor

open class ItemFrame(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : HangingEntity(session, entityType, data, position, rotation), EntityWawlaProvider {

    @get:SynchronizedEntityData
    val item: ItemStack?
        get() = data.get(ITEM_DATA, null)

    @get:SynchronizedEntityData
    val itemRotation: Int
        get() = data.get(ROTATION_DATA, 0)

    @get:SynchronizedEntityData
    var facing: Directions by data(FACING_DATA, Directions.SOUTH)

    override fun rendersAt(distance2: Double, viewScale: Double) = EntityDistanceGates.itemFrame(distance2, viewScale)

    override val defaultAABB: AABB
        get() {
            val side = if (item?.let { ItemRules.has(session, it, ItemRules.MAP_ID) } == true) 1.0 else 0.75
            val half = side / 2.0
            val thickness = 0.0625 / 2.0
            return when (facing.axis) {
                org.libreblock.data.Axes.X -> AABB(-thickness, -half, -half, thickness, half, half)
                org.libreblock.data.Axes.Y -> AABB(-half, -thickness, -half, half, thickness, half)
                org.libreblock.data.Axes.Z -> AABB(-half, -half, -thickness, half, half, thickness)
            }
        }


    /** entity/types and entity/interpolation-tracking 34a: every set position snaps to its block, whose centre moved 0.46875 against the facing is the position. */
    override fun createPhysics() = object : EntityPhysics<ItemFrame>(this@ItemFrame) {
        init {
            data.observe<Any>(ITEM_DATA) { forceTeleport(position) }
        }

        override fun forceTeleport(position: Vec3d) = super.forceTeleport(anchored(position, facing))
    }

    override fun setObjectData(data: Int) {
        val facing = Directions.VALUES[abs(data % 6)]
        this.facing = facing
        if (facing.axis == Axes.Y) physics.setRotation(0.0f, -90.0f * facing.vector.y) else physics.setRotation(facing.inverted.index.y * 90.0f, 0.0f)
        physics.forceTeleport(physics.position)
    }

    override fun getWawlaInformation(session: PlaySession, target: EntityTarget): ChatComponent {
        return IntegratedLanguage.ownText("wawla.item", item.toString())
    }

    companion object : EntityFactory<ItemFrame> {
        override val identifier = minecraft("item_frame")
        private val FACING_DATA = EntityDataField("ITEM_FRAME_FACING")
        private val ITEM_DATA = EntityDataField("ITEM_FRAME_ITEM")
        private val ROTATION_DATA = EntityDataField("ITEM_FRAME_ROTATION")

        fun anchored(position: Vec3d, facing: Directions): Vec3d {
            val step = facing.vector
            return Vec3d(floor(position.x) + 0.5 - step.x * 0.46875, floor(position.y) + 0.5 - step.y * 0.46875, floor(position.z) + 0.5 - step.z * 0.46875)
        }


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ItemFrame {
            return ItemFrame(session, entityType, data, position, rotation)
        }
    }
}
