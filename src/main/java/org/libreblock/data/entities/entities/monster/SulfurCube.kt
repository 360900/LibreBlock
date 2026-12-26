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
package org.libreblock.data.entities.entities.monster

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.equipment.EquipmentSlots
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Ageable
import org.libreblock.data.entities.entities.AgeableMob
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.registries.effects.attributes.MinecraftAttributes
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.network.session.play.PlaySession

class SulfurCube(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Slime(session, entityType, data, position, rotation), Ageable {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(dimensions.y / 2.0f, 0.0f)

    override val walkOmnidirectional: Boolean get() = equipment[EquipmentSlots.BODY] != null

    @get:SynchronizedEntityData
    val maxFuse: Int
        get() = data.get(MAX_FUSE_DATA, -1)

    @get:SynchronizedEntityData
    val isFromBucket: Boolean
        get() = data.getBoolean(FROM_BUCKET_DATA, false)

    @get:SynchronizedEntityData
    override val isBaby: Boolean
        get() = data.getBoolean(AgeableMob.BABY, false)

    @get:SynchronizedEntityData
    override var ageLocked: Boolean
        get() = data.getBoolean(AgeableMob.AGE_LOCKED, false)
        set(value) {
            data[AgeableMob.AGE_LOCKED] = value
        }

    override var dandelionCooldown = 0

    override val landParticle: ResourceLocation get() = GOO

    /** A baby keeps its size, but not its seat. */
    override val attachmentScale: Float get() = if (isBaby) sizeScale * EntityAttachments.ageScale(type) else sizeScale

    /** The local fuse; primed while not below 0 (entity/interaction-results 34.2). */
    var fuse = -1
        private set

    init {
        data.observe<Any>(MAX_FUSE_DATA) { fuse = maxFuse }
    }

    override fun applySize(size: Int) {
        attributes.getOrCreate(MinecraftAttributes.MAX_HEALTH).base = (4 * size).toDouble()
        attributes.getOrCreate(MinecraftAttributes.MOVEMENT_SPEED).base = (0.2f + 0.1f * size).toDouble()
    }

    /** Sulfur cube fuse (entity/mob-client-ticks 38). */
    override fun tick() {
        if (fuse > 0) fuse--
        super.tick()
    }

    override fun movementStep() {
        tickDandelion()
        super.movementStep()
    }

    companion object : EntityFactory<SulfurCube> {
        private val GOO = minecraft("sulfur_cube_goo")
        override val identifier = minecraft("sulfur_cube")
        private val MAX_FUSE_DATA = EntityDataField("SULFUR_CUBE_MAX_FUSE")
        private val FROM_BUCKET_DATA = EntityDataField("SULFUR_CUBE_FROM_BUCKET")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): SulfurCube {
            return SulfurCube(session, entityType, data, position, rotation)
        }
    }
}
