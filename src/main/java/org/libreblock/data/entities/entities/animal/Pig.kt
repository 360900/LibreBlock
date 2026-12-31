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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.properties.riding.ItemBasedSteering
import org.libreblock.data.entities.entities.properties.riding.ItemRideable
import org.libreblock.data.entities.entities.properties.riding.VehicleEquipment
import org.libreblock.data.registries.registries.resolveSoundVariant
import org.libreblock.data.registries.registries.resolveVariant
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.fishing.rod.OnAStickItem
import org.libreblock.physics.entities.living.animal.PigPhysics
import org.libreblock.protocol.network.session.play.PlaySession

class Pig(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation), ItemRideable {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.6f * eyeHeight, 0.4f * dimensions.x)
    val steering = ItemBasedSteering(data, BOOST_TIME_DATA)

    override val primaryPassenger: Entity?
        get() = super<ItemRideable>.primaryPassenger

    override val isSaddled: Boolean
        get() = VehicleEquipment.hasValidSaddle(this)

    @get:SynchronizedEntityData
    val boostTime: Int
        get() = data.get(BOOST_TIME_DATA, 0)

    /** The synced variant (data/synced-registries 5.7); the temperate variant while it is unknown. */
    @get:SynchronizedEntityData
    val variant: MobVariant?
        get() = session.registries.pigVariants.resolveVariant(data.get<Any?>(VARIANT_DATA, null), DEFAULT_VARIANT)

    @get:SynchronizedEntityData
    val soundVariant: ResourceLocation?
        get() = session.registries.resolveSoundVariant(SOUND_VARIANT, data.get<Any?>(SOUND_VARIANT_DATA, null))

    /** Whether the synced sound variant, `minecraft:classic` while it is unknown, has an eat sound for this pig's age (data/core-pack-variants). */
    val hasEatSound: Boolean
        get() {
            val id = soundVariant ?: return false
            val sounds = (session.registries.syncedData[SOUND_VARIANT]?.get(id) as? Map<*, *>)?.get(if (isBaby) "baby_sounds" else "adult_sounds") as? Map<*, *>
            return sounds?.get("eat_sound") != null
        }

    override fun init() {
        super.init()
        data.observe<Int>(BOOST_TIME_DATA) { value ->
            steering.onSynced(value ?: 0)
        }
    }

    override fun isSteerableWith(stack: ItemStack): Boolean {
        return stack.item is OnAStickItem.CarrotOnAStickItem || stack.item.identifier == CARROT_ON_A_STICK
    }

    override fun createPhysics() = PigPhysics(this)

    var boosting = false
        private set
    var boostTicks = 0

    init {
        data.observe<Any>(BOOST_TIME_DATA) {
            boosting = boostTime > 0
            boostTicks = 0
        }
    }

    companion object : EntityFactory<Pig> {
        override val identifier = minecraft("pig")
        private val CARROT_ON_A_STICK = minecraft("carrot_on_a_stick")
        val SADDLED = EntityDataField("PIG_HAS_SADDLE")
        val BOOST_TIME_DATA = EntityDataField("PIG_BOOST_TIME")
        private val VARIANT_DATA = EntityDataField("PIG_VARIANT")
        private val DEFAULT_VARIANT = minecraft("temperate")
        private val SOUND_VARIANT_DATA = EntityDataField("PIG_SOUND_VARIANT")
        private val SOUND_VARIANT = minecraft("pig_sound_variant")


        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Pig {
            return Pig(session, entityType, data, position, rotation)
        }
    }
}
