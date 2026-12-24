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
package org.libreblock.data.entities.entities.display

import org.libreblock.data.entities.entities.EntityDistanceGates
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec4.f.Vec4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.interpolation.EntityInterpolator
import org.libreblock.data.entities.interpolation.LinearInterpolator
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.protocol.network.session.play.PlaySession

@Deprecated("TODO")
abstract class DisplayEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {
    override val hasBaseTick: Boolean get() = false
    override fun createInterpolator(): EntityInterpolator = object : LinearInterpolator(this@DisplayEntity, 0) {
        override val steps: Int get() = positionRotationDuration
    }

    /** protocol/entity-metadata display interpolation; the shown state is rebuilt at the client tick. */
    val interpolation = DisplayInterpolation()
    @Volatile private var contentChanged = false

    init {
        data.observe<Any>(INTERPOLATION_START) { interpolation.startChanged = true }
        data.observe<Any>(INTERPOLATION_DURATION) { interpolation.durationChanged = true }
        for (field in STATE) data.observe<Any>(field) { interpolation.stateChanged = true }
    }

    @get:SynchronizedEntityData
    val interpolationStartDelay: Int
        get() = data.get(INTERPOLATION_START, 0)

    @get:SynchronizedEntityData
    val interpolationDuration: Int
        get() = data.get(INTERPOLATION_DURATION, 0)

    @get:SynchronizedEntityData
    val positionRotationDuration: Int
        get() = data.get(POSITION_ROTATION_DURATION, 0)

    @get:SynchronizedEntityData
    val translation: Vec3f
        get() = data.get(TRANSLATION, Vec3f(0.0f, 0.0f, 0.0f))

    @get:SynchronizedEntityData
    val scale: Vec3f
        get() = data.get(SCALE, Vec3f(1.0f, 1.0f, 1.0f))

    @get:SynchronizedEntityData
    val leftRotation: Vec4f
        get() = data.get(LEFT_ROTATION, QUATERNION)

    @get:SynchronizedEntityData
    val rightRotation: Vec4f
        get() = data.get(RIGHT_ROTATION, QUATERNION)

    @get:SynchronizedEntityData
    val billboard: Int
        get() = data.get(BILLBOARD, 0.toByte()).toInt().takeIf { it in 0..3 } ?: 0

    @get:SynchronizedEntityData
    val brightness: Int
        get() = data.get(BRIGHTNESS, -1)

    @get:SynchronizedEntityData
    val viewRange: Float
        get() = data.get(VIEW_RANGE, 1.0f)

    @get:SynchronizedEntityData
    val shadowRadius: Float
        get() = data.get(SHADOW_RADIUS, 0.0f)

    @get:SynchronizedEntityData
    val shadowStrength: Float
        get() = data.get(SHADOW_STRENGTH, 1.0f)

    @get:SynchronizedEntityData
    val cullingWidth: Float
        get() = data.get(CULLING_WIDTH, 0.0f)

    @get:SynchronizedEntityData
    val cullingHeight: Float
        get() = data.get(CULLING_HEIGHT, 0.0f)

    @get:SynchronizedEntityData
    val glowColorOverride: Int
        get() = data.get(GLOW_COLOR_OVERRIDE, -1)

    override fun rendersAt(distance2: Double, viewScale: Double) = EntityDistanceGates.display(distance2, viewRange, viewScale)

    /** The received values of the displayed fields. */
    open fun state() = DisplayState(DisplayTransformation(translation, leftRotation, scale, rightRotation), shadowRadius, shadowStrength, billboard = billboard, brightness = brightness)

    override fun tick() {
        super.tick()
        interpolation.tick(age, interpolationStartDelay, interpolationDuration, ::state)
        if (contentChanged) {
            contentChanged = false
            updateContent()
        }
    }

    protected fun observeState(field: EntityDataField) = data.observe<Any>(field) { interpolation.stateChanged = true }

    protected fun observeContent(field: EntityDataField) = data.observe<Any>(field) { contentChanged = true }

    protected open fun updateContent() = Unit

    companion object {
        private val QUATERNION = Vec4f(0.0f, 0.0f, 0.0f, 1.0f)
        private val INTERPOLATION_START = EntityDataField("INTERPOLATION_START")
        private val INTERPOLATION_DURATION = EntityDataField("INTERPOLATION_DURATION")
        val POSITION_ROTATION_DURATION = EntityDataField("POSITION_ROTATION_DURATION")
        private val TRANSLATION = EntityDataField("TRANSLATION")
        private val SCALE = EntityDataField("SCALE")
        private val LEFT_ROTATION = EntityDataField("LEFT_ROTATION")
        private val RIGHT_ROTATION = EntityDataField("RIGHT_ROTATION")
        private val BILLBOARD = EntityDataField("BILLBOARD")
        private val BRIGHTNESS = EntityDataField("BRIGHTNESS")
        private val VIEW_RANGE = EntityDataField("VIEW_RANGE")
        private val SHADOW_RADIUS = EntityDataField("SHADOW_RADIUS")
        private val SHADOW_STRENGTH = EntityDataField("SHADOW_STRENGTH")
        private val CULLING_WIDTH = EntityDataField("CULLING_WIDTH", "WIDTH")
        private val CULLING_HEIGHT = EntityDataField("CULLING_HEIGHT", "HEIGHT")
        private val GLOW_COLOR_OVERRIDE = EntityDataField("GLOW_COLOR_OVERRIDE")
        @JvmStatic protected val STATE = arrayOf(TRANSLATION, SCALE, LEFT_ROTATION, RIGHT_ROTATION, BILLBOARD, BRIGHTNESS, SHADOW_RADIUS, SHADOW_STRENGTH)
    }
}
