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

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.Axes
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.registries.Motif
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil.blockPosition
import org.libreblock.physics.entities.EntityPhysics
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.math.abs

class Painting(
    session: PlaySession,
    entityType: EntityType,
    data: EntityData,
    position: Vec3d,
    private val fixedDirection: Directions?,
    val fixedMotif: Motif?,
) : Entity(session, entityType, data, position, EntityRotation(0.0f, 0.0f)) {
    override val hasBaseTick: Boolean get() = false

    @get:SynchronizedEntityData
    val direction: Directions
        get() = fixedDirection ?: data.get(DIRECTION_DATA, Directions.SOUTH)

    @get:SynchronizedEntityData
    val motif: Motif?
        get() = fixedMotif ?: data.get<Motif?>(MOTIF_DATA, null) ?: session.registries.motif.getOrNull(0)

    override var defaultAABB: AABB? = null
        private set

    /** An even width or height can put the centre in a different block from the anchor (entity/interpolation-tracking 33j, 34a). */
    override fun createPhysics() = object : EntityPhysics<Painting>(this@Painting) {
        private var anchor = position.blockPosition

        init {
            data.observe<Directions>(DIRECTION_DATA) {
                setRotation(direction.inverted.index.y * 90.0f, 0.0f)
                recalculate()
            }
            data.observe<Motif>(MOTIF_DATA) {
                recalculate()
                resetOldPosition()
                if (renderInfo != null) renderInfo.snapPosition(position)
            }
        }

        override fun forceTeleport(position: Vec3d) {
            anchor = position.blockPosition
            recalculate()
        }

        private fun recalculate() {
            val variant = motif
            val box = PerItemPredictions.hangingBox(anchor, direction, variant?.width ?: Motif.DEFAULT_SIZE, variant?.height ?: Motif.DEFAULT_SIZE)
            val center = box.center
            defaultAABB = AABB(box.min - center, box.max - center)
            super.forceTeleport(center)
        }
    }

    override fun refreshDimensions() = Unit

    override fun onSpawn(headYaw: Float) {
        physics.resetOld()
        if (renderInfo != null) renderInfo.reset()
        setHeadRotation(headYaw)
    }

    override fun snap(position: Vec3d, yaw: Float, pitch: Float, keepTickOldPosition: Boolean) = super.snap(position, physics.rotation.yaw, physics.rotation.pitch, keepTickOldPosition)

    override fun setObjectData(data: Int) {
        val direction = Directions.VALUES[abs(data % 6)]
        require(direction.axis != Axes.Y) { "Painting facing $direction" }
        this.data[DIRECTION_DATA] = direction
    }

    companion object : EntityFactory<Painting> {
        override val identifier = minecraft("painting")
        private val MOTIF_DATA = EntityDataField("MOTIF", "MOTIVE")
        private val DIRECTION_DATA = EntityDataField("PAINTING_DIRECTION")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Painting {
            return Painting(session, entityType, data, position, null, null)
        }
    }
}
