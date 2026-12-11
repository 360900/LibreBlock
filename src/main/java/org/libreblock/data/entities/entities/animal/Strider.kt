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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.properties.FluidWalker
import org.libreblock.data.entities.entities.properties.riding.ItemRideable
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.types.fluid.FluidHolder
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.fluid.Fluid
import org.libreblock.data.registries.fluid.fluids.LavaFluid
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.items.fishing.rod.OnAStickItem
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import org.libreblock.util.math.SineTable

class Strider(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation), ItemRideable, FluidWalker {
    /** entity/interpolation-tracking 38e. */
    override fun passengerAttachment(passenger: Entity): Vec3d {
        val bob = 0.12f * SineTable.cos((walk.position * 1.5f).toDouble()) * 2.0f * minOf(0.25f, walk.speed) * attachmentScale
        return super.passengerAttachment(passenger).plus(y = bob.toDouble())
    }

    override val leashOffset: Vec3d get() = leashOffset(0.6f * eyeHeight, 0.4f * dimensions.x)

    override val primaryPassenger: Entity?
        get() = super<ItemRideable>.primaryPassenger

    @get:SynchronizedEntityData
    val boostTime: Int
        get() = data.get(TIME_TO_BOOST_DATA, 0)

    @get:SynchronizedEntityData
    val isSuffocating: Boolean
        get() = data.get(IS_SUFFOCATING_DATA, false)

    @get:SynchronizedEntityData
    override val isSaddled: Boolean
        get() = data.get(HAS_SADDLE_DATA, false)

    override fun isSteerableWith(stack: ItemStack): Boolean {
        return stack.item is OnAStickItem.WarpedFungusOnAStickItem
    }

    override fun canWalkOnFluid(fluid: Fluid, state: BlockState): Boolean {
        return fluid is LavaFluid
    }


    var boosting = false
        private set
    var boostTicks = 0

    init {
        data.observe<Any>(TIME_TO_BOOST_DATA) {
            boosting = boostTime > 0
            boostTicks = 0
        }
    }

    private val lavaHeight: Double get() = physics.submersion.heights.entries.firstOrNull { it.key is LavaFluid }?.value ?: 0.0

    private fun isWarm(): Boolean {
        val tags = session.tags
        if (physics.positionInfo.state.isIn(tags, WARM_BLOCKS) || physics.getOnState(EntityPhysics.FALL_OFFSET).isIn(tags, WARM_BLOCKS)) return true
        if (lavaHeight > 0.0) return true
        return (attachment.vehicle as? Strider)?.isSuffocating == false
    }

    /** Strider client tick (entity/mob-client-ticks 39). */
    override fun tick() {
        if (hasAi) data[IS_SUFFOCATING_DATA] = !isWarm()
        super.tick()
        if (lavaHeight <= 0.0) return
        val position = physics.position
        val block = physics.positionInfo.position
        val above = session.world[block + Directions.UP]?.block
        if (position.y > block.y + 0.5 - 1.0E-5f && (above !is FluidHolder || above.fluid !is LavaFluid)) {
            physics.onGround = true
        } else {
            val velocity = physics.velocity
            velocity.put(Vec3d(velocity.x * 0.5, velocity.y * 0.5 + 0.05, velocity.z * 0.5))
        }
    }

    companion object : EntityFactory<Strider> {
        private val WARM_BLOCKS = minecraft("strider_warm_blocks")
        override val identifier = minecraft("strider")
        private val TIME_TO_BOOST_DATA = EntityDataField("STRIDER_TIME_TO_BOOST")
        private val IS_SUFFOCATING_DATA = EntityDataField("STRIDER_IS_SUFFOCATING")
        private val HAS_SADDLE_DATA = EntityDataField("STRIDER_HAS_SADDLE")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Strider {
            return Strider(session, entityType, data, position, rotation)
        }
    }
}
