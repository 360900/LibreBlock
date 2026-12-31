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
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.FlapAnimation
import org.libreblock.data.registries.registries.resolveSoundVariant
import org.libreblock.data.registries.registries.resolveVariant
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.entities.variants.MobVariant
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession

class Chicken(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Animal(session, entityType, data, position, rotation) {
    /** entity/interpolation-tracking 40c. */
    override fun couple(passenger: Entity) {
        if (passenger is LivingEntity) passenger.rotateBody(bodyYaw)
    }


    /** The synced variant (data/synced-registries 5.7); the temperate variant while it is unknown. */
    @get:SynchronizedEntityData
    val variant: MobVariant?
        get() = session.registries.chickenVariants.resolveVariant(data.get<Any?>(VARIANT_DATA, null), DEFAULT_VARIANT)

    @get:SynchronizedEntityData
    val soundVariant: ResourceLocation?
        get() = session.registries.resolveSoundVariant(SOUND_VARIANT, data.get<Any?>(SOUND_VARIANT_DATA, null))

    val flap = FlapAnimation()

    /** Chicken movement step (entity/mob-client-ticks 43). */
    override fun movementStep() {
        super.movementStep()
        flap.tick(this, !physics.onGround)
    }

    companion object : EntityFactory<Chicken> {
        override val identifier = minecraft("chicken")
        private val VARIANT_DATA = EntityDataField("CHICKEN_VARIANT")
        private val DEFAULT_VARIANT = minecraft("temperate")
        private val SOUND_VARIANT_DATA = EntityDataField("CHICKEN_SOUND_VARIANT")
        private val SOUND_VARIANT = minecraft("chicken_sound_variant")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Chicken {
            return Chicken(session, entityType, data, position, rotation)
        }
    }
}
