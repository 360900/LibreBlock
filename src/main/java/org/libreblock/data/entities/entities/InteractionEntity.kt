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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.protocol.network.session.play.PlaySession

class InteractionEntity(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : Entity(session, entityType, data, position, rotation) {

    override val hasBaseTick: Boolean get() = false
    override var defaultAABB: AABB? = null
    override var dimensions = Vec2f(type.width, type.height)
        private set
    override var eyeHeight = type.eyeHeight
        private set

    @get:SynchronizedEntityData
    val width: Float by data(WIDTH, 1.0f)

    @get:SynchronizedEntityData
    val height: Float by data(HEIGHT, 1.0f)

    @get:SynchronizedEntityData
    val isResponsive: Boolean by data(RESPONSE, false)

    private fun box(): AABB? {
        val width = data.get(WIDTH, 1.0f)
        val height = data.get(HEIGHT, 1.0f)
        val half = width / 2.0f
        if (half == 0.0f) return null
        return AABB(Vec3d(-half, 0.0f, -half), Vec3d(half, height, half))
    }

    private fun resize() {
        val width = data.get(WIDTH, 1.0f)
        val height = data.get(HEIGHT, 1.0f)
        dimensions = Vec2f(width, height)
        eyeHeight = height * 0.85f
        defaultAABB = box()
        refreshDimensions()
    }

    override fun init() {
        defaultAABB = box()
        super.init()
        data.observe<Any>(WIDTH) { resize() }
        data.observe<Any>(HEIGHT) { resize() }
    }

    companion object : EntityFactory<InteractionEntity> {
        override val identifier = minecraft("interaction")
        private val WIDTH = EntityDataField("WIDTH")
        private val HEIGHT = EntityDataField("HEIGHT")
        private val RESPONSE = EntityDataField("RESPONSE")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): InteractionEntity {
            return InteractionEntity(session, entityType, data, position, rotation)
        }
    }
}
