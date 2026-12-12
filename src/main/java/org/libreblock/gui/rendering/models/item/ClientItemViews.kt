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

package org.libreblock.gui.rendering.models.item

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.decoration.ItemFrame
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.Avatar
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.projectile.FishingBobber
import org.libreblock.data.registries.blocks.properties.BlockProperties.getFacing
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.world.World
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import kotlin.math.abs

/** The visual yaw of rendering/items rule 22b for an entity owner, in degrees. */
fun visualYaw(entity: Entity, local: Boolean): Float = when {
    local -> entity.physics.rotation.yaw
    entity is LivingEntity -> entity.bodyYaw
    entity is ItemFrame -> frameYaw(entity.facing, entity.itemRotation)
    else -> entity.physics.rotation.yaw
}

fun frameYaw(facing: Directions, itemRotation: Int): Float {
    val index = when (facing) {
        Directions.SOUTH -> 0; Directions.WEST -> 1; Directions.NORTH -> 2; Directions.EAST -> 3
        else -> -1
    }
    val correction = when (facing) {
        Directions.UP -> 90; Directions.DOWN -> -90
        else -> 0
    }
    return wrapDegrees(180.0f + 90.0f * index + 45.0f * itemRotation + correction)
}

private fun wrapDegrees(degrees: Float): Float {
    var value = degrees % 360.0f
    if (value >= 180.0f) value -= 360.0f
    if (value < -180.0f) value += 360.0f
    return value
}

/** The client world as seen by item model properties. */
class ClientItemLevel(private val world: World) : ItemLevelView {
    override val dimension get() = world.name
    override val gameTime get() = world.time.age
    override val runsNormally get() = world.runsNormally
    override val spawnDimension get() = world.session.player.compass.dimension
    override val spawnPosition get() = world.session.player.compass.position
    override val moonPhase get() = world.time.moonPhase.ordinal

    override fun sunAngle(position: Vec3d) = if (world.name == OVERWORLD) sunAngle(world.time.time.toLong()) else 0.0f

    companion object {
        private val OVERWORLD = minecraft("overworld")

        /** The overworld day timeline's sun angle in degrees (rendering/sky). */
        fun sunAngle(ticks: Long) = 360.0f * ease(Math.floorMod(ticks - 6000L, 24000L) / 24000.0f)

        /** The cubic Bezier easing with controls (0.362, 0.241) and (0.638, 0.759). */
        fun ease(x: Float): Float {
            fun bezier(t: Float, a: Float, b: Float) = 3.0f * (1.0f - t) * (1.0f - t) * t * a + 3.0f * (1.0f - t) * t * t * b + t * t * t
            fun slope(t: Float, a: Float, b: Float) = 3.0f * (1.0f - t) * (1.0f - t) * a + 6.0f * (1.0f - t) * t * (b - a) + 3.0f * t * t * (1.0f - b)
            var t = x
            for (step in 0 until 4) {
                val error = bezier(t, 0.362f, 0.638f) - x
                if (abs(error) < 1.0E-5f) return bezier(t, 0.241f, 0.759f)
                val slope = slope(t, 0.362f, 0.638f)
                if (slope == 0.0f) break
                t -= (error / slope).coerceIn(-0.25f, 0.25f)
            }
            var low = 0.0f
            var high = 1.0f
            t = x
            while (high - low > 1.0E-5f) {
                if (bezier(t, 0.362f, 0.638f) < x) low = t else high = t
                t = (low + high) / 2.0f
            }
            return bezier(t, 0.241f, 0.759f)
        }
    }
}

/** An entity owning a drawn item stack. */
open class EntityItemOwner(val entity: Entity) : ItemOwnerView {
    private val session get() = entity.session
    private val livingEntity get() = entity as? LivingEntity
    private val local get() = entity as? LocalPlayerEntity

    override val living get() = entity is LivingEntity
    override val player get() = entity is PlayerEntity
    override val localPlayer get() = entity === session.player
    override val camera get() = entity === session.camera.entity
    override val position: Vec3d get() = entity.physics.position
    override val visualYaw get() = visualYaw(entity, localPlayer)
    override val level get() = ClientItemLevel(session.world)
    override val entityType get() = entity.type.identifier
    override val mainArm
        get() = when (entity) {
            is Avatar -> entity.mainArm
            is Mob -> if (entity.isLeftHanded) Arms.LEFT else Arms.RIGHT
            else -> null
        }
    override val teamColor get() = (entity as? PlayerEntity)?.additional?.team?.formatting?.color?.rgb
    override val lastDeathDimension get() = (entity as? PlayerEntity)?.lastDeathPosition?.dimension?.identifier
    override val lastDeathPosition get() = (entity as? PlayerEntity)?.lastDeathPosition?.position
    override val mainHand get() = livingEntity?.equipment?.get(EquipmentSlots.MAIN_HAND)
    override val offHand get() = livingEntity?.equipment?.get(EquipmentSlots.OFF_HAND)
    override val selected get() = local?.let { it.items.inventory.getHotbarSlot(it.items.hotbar) }
    override val carried get() = local?.items?.let { (it.opened ?: it.inventory).floating }
    override val fishing get() = entity is PlayerEntity && session.world.entities.entities.any { it is FishingBobber && it.owner === entity }

    override val useStack: ItemStack?
        get() = when (livingEntity?.usingHand) {
            Hands.MAIN -> mainHand
            Hands.OFF -> offHand
            else -> null
        }

    override val useDuration get() = useStack?.let { PerItemPredictions.useDuration(it, entity.session.registries) } ?: 0
    override val remainingUseTicks get() = useDuration - (livingEntity?.usingTicks ?: 0)

    override fun cooldown(stack: ItemStack, partialTick: Float) = local?.items?.cooldown?.fraction(stack, partialTick) ?: 0.0f
}

/** A shelf block entity owning its items (rule 22b: the yaw of the direction opposite its facing). */
class ShelfItemOwner(private val entity: BlockEntity) : ItemOwnerView {
    override val living get() = false
    override val position get() = Vec3d(entity.position.x + 0.5, entity.position.y + 0.5, entity.position.z + 0.5)
    override val visualYaw get() = BlockEntityRenderLogic.chestFacingY(entity.state.getFacing().inverted)
    override val level get() = ClientItemLevel(entity.session.world)
}
