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
package org.libreblock.data.entities.entities.decoration.armorstand

import org.libreblock.data.entities.entities.EntityDistanceGates
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.bit.BitByte.isBitMask
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.primitive.IntUtil.toInt
import org.libreblock.data.entities.EntityEffects.localSound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.protocol.network.session.play.PlaySession

class ArmorStand(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : LivingEntity(session, entityType, data, position, rotation) {
    private val HIT = minecraft("entity.armor_stand.hit")
    var lastHit = 0L
        private set

    override fun handleEvent(id: Int): Boolean {
        when (id) {
            32 -> {
                localSound(HIT, physics.position, 0.3f, 1.0f)
                lastHit = session.world.time.age
            }

            else -> return super.handleEvent(id)
        }
        return true
    }

    override fun onSpawn(headYaw: Float) {
        super.onSpawn(physics.rotation.yaw)
    }

    override fun rotateBody(yaw: Float) = snapYaw(yaw)

    override fun setHeadYaw(headYaw: Float) = snapYaw(headYaw)

    private fun snapYaw(yaw: Float) {
        oldBodyYaw = yaw
        bodyYaw = yaw
        oldHeadYaw = yaw
        setHeadRotation(yaw)
    }

    override fun turnBody(target: Float) {
        bodyYaw = physics.rotation.yaw
        oldBodyYaw = physics.oldRotation.yaw
    }

    private var flags: Int by data(FLAGS_DATA, 0x00) { it.toInt() }

    /** Returns whether the size changed. */
    private fun updateFlags(force: Boolean): Boolean {
        val dimensions = when {
            isMarker -> DIMENSIONS_MARKER
            isSmall -> DIMENSIONS_SMALL * sizeScale
            else -> DIMENSIONS * sizeScale
        }
        if (!force && flagDimensions == dimensions) return false
        flagDimensions = dimensions
        this.defaultAABB = createDefaultAABB()
        return true
    }


    private fun getArmorStandFlag(bitMask: Int): Boolean {
        return flags.isBitMask(bitMask)
    }

    override val canRaycast: Boolean get() = !isMarker && super.canRaycast
    override fun rendersAt(distance2: Double, viewScale: Double) = EntityDistanceGates.armorStand(distance2, averageEdge)
    override val hitboxColor: RGBAColor? get() = if (isMarker) null else super.hitboxColor
    override var defaultAABB: AABB? = null
    private var flagDimensions = DIMENSIONS
    override val dimensions: Vec2f get() = if (pose == Poses.SLEEPING) super.dimensions else flagDimensions

    override val eyeHeight: Float
        get() = when {
            pose == Poses.SLEEPING -> super.eyeHeight
            isMarker -> 0.0f
            isSmall -> 0.9875f * sizeScale
            else -> 1.7775f * sizeScale
        }

    @get:SynchronizedEntityData
    val isSmall: Boolean
        get() = getArmorStandFlag(0x01)

    @get:SynchronizedEntityData
    val hasArms: Boolean
        get() = getArmorStandFlag(0x04)

    @get:SynchronizedEntityData
    val hasNoBasePlate: Boolean
        get() = getArmorStandFlag(0x08)

    @get:SynchronizedEntityData
    val isMarker: Boolean
        get() = getArmorStandFlag(0x10)

    @get:SynchronizedEntityData
    val headRotation: Vec3f by data(HEAD_ROTATION_DATA, HEAD_ROTATION)

    @get:SynchronizedEntityData
    val bodyRotation: Vec3f by data(BODY_ROTATION_DATA, BODY_ROTATION)

    @get:SynchronizedEntityData
    val leftArmRotation: Vec3f by data(LEFT_ARM_ROTATION_DATA, LEFT_ARM_ROTATION)

    @get:SynchronizedEntityData
    val rightArmRotation: Vec3f by data(RIGHT_ARM_ROTATION_DATA, RIGHT_ARM_ROTATION)

    @get:SynchronizedEntityData
    val leftLegRotation: Vec3f by data(LEFT_LEG_ROTATION_DATA, LEFT_LEG_ROTATION)

    @get:SynchronizedEntityData
    val rightLegRotation: Vec3f by data(RIGHT_LEG_ROTATION_DATA, RIGHT_LEG_ROTATION)


    override fun init() {
        this::flags.observe(this) { if (updateFlags(false)) refreshDimensions() }
        updateFlags(true)
        super.init()
    }

    override fun refreshDimensions() {
        updateFlags(true)
        super.refreshDimensions()
    }


    companion object : EntityFactory<ArmorStand> {
        override val identifier = minecraft("armor_stand")
        val FLAGS_DATA = EntityDataField("ARMOR_STAND_FLAGS")
        private val HEAD_ROTATION_DATA = EntityDataField("ARMOR_STAND_HEAD_ROTATION")
        private val BODY_ROTATION_DATA = EntityDataField("ARMOR_STAND_BODY_ROTATION")
        private val LEFT_ARM_ROTATION_DATA = EntityDataField("ARMOR_STAND_LEFT_ARM_ROTATION")
        private val RIGHT_ARM_ROTATION_DATA = EntityDataField("ARMOR_STAND_RIGHT_ARM_ROTATION")
        private val LEFT_LEG_ROTATION_DATA = EntityDataField("ARMOR_STAND_LEFT_LEG_ROTATION", "ARMOR_STAND_LEFT_LAG_ROTATION")
        private val RIGHT_LEG_ROTATION_DATA = EntityDataField("ARMOR_STAND_RIGHT_LEG_ROTATION", "ARMOR_STAND_RIGHT_LAG_ROTATION")

        private val DIMENSIONS = Vec2f(0.5f, 1.975f)
        private val DIMENSIONS_MARKER = Vec2f(0.0f)
        private val DIMENSIONS_SMALL = Vec2f(0.25f, 0.9875f)

        private val HEAD_ROTATION = Vec3f(0.0f, 0.0f, 0.0f)
        private val BODY_ROTATION = Vec3f(0.0f, 0.0f, 0.0f)
        private val LEFT_ARM_ROTATION = Vec3f(-10.0f, 0.0f, -10.0f)
        private val RIGHT_ARM_ROTATION = Vec3f(-15.0f, 0.0f, 10.0f)
        private val LEFT_LEG_ROTATION = Vec3f(-1.0f, 0.0f, -1.0f)
        private val RIGHT_LEG_ROTATION = Vec3f(1.0f, 0.0f, 1.0f)

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): ArmorStand {
            return ArmorStand(session, entityType, data, position, rotation)
        }
    }
}
