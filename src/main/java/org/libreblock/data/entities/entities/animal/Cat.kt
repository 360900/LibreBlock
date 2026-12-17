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
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.TamableAnimal
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.registries.resolveSoundVariant
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.CatVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.protocol.network.session.play.PlaySession

class Cat(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : TamableAnimal(session, entityType, data, position, rotation) {

    @get:SynchronizedEntityData
    val variant: CatVariant?
        get() {
            val variant: Any? = data.get(VARIANT_DATA, null)
            if (variant is CatVariant) {
                return variant
            }
            if (variant is Int) {
                return session.registries.catVariants.getOrNull(variant)
            }
            return session.registries.catVariants[minecraft("black")] ?: session.registries.catVariants.getOrNull(0)
        }

    @get:SynchronizedEntityData
    val isLying: Boolean
        get() = data.getBoolean(IS_LYING_DATA, false)

    @get:SynchronizedEntityData
    val isRelaxed: Boolean
        get() = data.getBoolean(IS_RELAXED_DATA, false)

    @get:SynchronizedEntityData
    val collarColor: RGBColor
        get() = DyeColors.VALUES.getOrNull(data.get(COLLAR_COLOR_DATA, 14))?.rgb ?: DyeColors.WHITE.rgb

    /** The collar dye id. */
    val collar: Int get() = data.get(COLLAR_COLOR_DATA, 14)

    @get:SynchronizedEntityData
    val soundVariant: ResourceLocation?
        get() = session.registries.resolveSoundVariant(SOUND_VARIANT, data.get<Any?>(SOUND_VARIANT_DATA, null))

    val hasEatSound: Boolean
        get() {
            val id = soundVariant ?: return false
            val sounds = (session.registries.syncedData[SOUND_VARIANT]?.get(id) as? Map<*, *>)?.get(if (isBaby) "baby_sounds" else "adult_sounds") as? Map<*, *>
            return sounds?.get("eat_sound") != null
        }

    var lieDown = 0.0f
        private set
    var oldLieDown = 0.0f
        private set
    var lieDownTail = 0.0f
        private set
    var oldLieDownTail = 0.0f
        private set
    var relaxStateOne = 0.0f
        private set
    var oldRelaxStateOne = 0.0f
        private set
    var lyingOnSleepingPlayer = false
        private set

    private fun step(value: Float, active: Boolean, up: Float, down: Float) = (if (active) value + up else value - down).coerceIn(0.0f, 1.0f)

    /** Cat client tick (entity/mob-client-ticks 41). */
    override fun tick() {
        super.tick()
        val lying = isLying
        val relaxed = isRelaxed
        if ((lying || relaxed) && age % 5 == 0) entitySound(PURR, 1.0f, (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f)
        oldLieDown = lieDown
        oldLieDownTail = lieDownTail
        lieDown = step(lieDown, lying, 0.15f, 0.22f)
        lieDownTail = step(lieDownTail, lying, 0.08f, 0.13f)
        oldRelaxStateOne = relaxStateOne
        relaxStateOne = step(relaxStateOne, relaxed, 0.1f, 0.13f)
        lyingOnSleepingPlayer = false
        if (!lying) return
        val block = physics.positionInfo.position
        val area = AABB(block.x - 2.0, block.y - 2.0, block.z - 2.0, block.x + 3.0, block.y + 3.0, block.z + 3.0)
        lyingOnSleepingPlayer = session.world.entities.any { it is PlayerEntity && it.isSleeping && it.physics.aabb?.intersects(area) == true }
    }

    companion object : EntityFactory<Cat> {
        override val identifier = minecraft("cat")
        private val PURR = minecraft("entity.cat.purr")
        private val VARIANT_DATA = EntityDataField("CAT_VARIANT")
        private val IS_LYING_DATA = EntityDataField("CAT_IS_LYING")
        private val IS_RELAXED_DATA = EntityDataField("CAT_IS_RELAXED")
        private val COLLAR_COLOR_DATA = EntityDataField("CAT_GET_COLLAR_COLOR")
        private val SOUND_VARIANT_DATA = EntityDataField("CAT_SOUND_VARIANT")
        private val SOUND_VARIANT = minecraft("cat_sound_variant")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Cat {
            return Cat(session, entityType, data, position, rotation)
        }
    }
}
