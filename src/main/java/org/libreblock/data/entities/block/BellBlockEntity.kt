/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.block

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.entities.WorldEntities
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.bell.BellBlockEntityRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.sqrt

class BellBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    var ticks = 0
        private set
    var shaking = false
        private set
    var clickDirection: Directions = Directions.NORTH
        private set
    var resonation = 0
        private set
    var resonating = false
        private set
    var nearby: MutableList<Entity>? = null
        private set
    var lastRefresh = 0L
        private set

    override fun setBlockActionData(type: Int, data: Int) {
        if (type != 1) return
        nearbyList()
        resonation = 0
        clickDirection = Directions[Math.floorMod(data, Directions.SIZE)]
        ticks = 0
        shaking = true
    }

    override fun tick() {
        val world = session.world
        if (shaking) {
            ticks++
            if (ticks >= 50) {
                shaking = false
                ticks = 0
            }
        }

        if (ticks >= 5 && resonation == 0 && nearby.orEmpty().any { it is LivingEntity && it.isAlive && isRaider(it) && within(it, 32.0) }) {
            resonating = true
        }

        if (resonating) {
            if (resonation < 40) resonation++
            if (resonation >= 40) {
                spawnParticles()
                resonating = false
            }
        }
    }

    private fun isRaider(entity: Entity) = session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, RAIDERS, entity.type)

    private fun spectator(entity: Entity) = entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR

    private fun distance2(entity: Entity): Double {
        val position = entity.physics.position
        val dx = position.x - (this.position.x + 0.5)
        val dy = position.y - (this.position.y + 0.5)
        val dz = position.z - (this.position.z + 0.5)
        return dx * dx + dy * dy + dz * dz
    }

    private fun within(entity: Entity, distance: Double) = distance2(entity) < distance * distance

    private fun nearbyList(): List<Entity> {
        val current = nearby
        val time = session.world.time.age
        if (current != null && time - lastRefresh <= 60) return current
        val box = AABB(Vec3d(position.x - 48.0, position.y - 48.0, position.z - 48.0), Vec3d(position.x + 49.0, position.y + 49.0, position.z + 49.0))
        val list = mutableListOf<Entity>()
        session.world.entities.lock.acquire()
        try {
            for (entity in session.world.entities) {
                if (entity !is LivingEntity || spectator(entity)) continue
                val aabb = entity.physics.aabb ?: continue
                if (box.intersects(aabb)) list += entity
            }
        } finally {
            session.world.entities.lock.release()
        }
        nearby = list
        lastRefresh = time
        return list
    }

    private fun spawnParticles() {
        val particle = session.world.particle ?: return
        val list = nearby.orEmpty()
        val n = list.count { within(it, 48.0) }
        var color = 0x00fed639
        for (entity in list) {
            if (entity !is LivingEntity || !isRaider(entity) || !within(entity, 48.0) || !entity.isAlive) continue
            val k = ((n - 21) / -2).coerceIn(3, 15)
            val dx = entity.physics.position.x - position.x
            val dz = entity.physics.position.z - position.z
            val d = sqrt(dx * dx + dz * dz)
            val x = (position.x + 0.5f).toDouble() + (1.0 / d) * dx
            val y = (position.y + 0.5f).toDouble()
            val z = (position.z + 0.5f).toDouble() + (1.0 / d) * dz
            repeat(k) {
                color += 5
                particle.insert(session, ENTITY_EFFECT, x, y, z, values = mapOf("color" to color))
            }
        }
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer = BellBlockEntityRenderer(this, context)

    fun swing(partial: Float): Float? {
        if (!shaking) return null
        val s = ticks + partial
        val a = SineTable.sin((s / PI.toFloat()).toDouble()) / (4.0f + s / 3.0f)
        return when (clickDirection) {
            Directions.NORTH -> -a
            Directions.SOUTH -> a
            Directions.EAST -> -a
            Directions.WEST -> a
            else -> null
        }
    }

    companion object : BlockEntityFactory<BellBlockEntity> {
        override val identifier = minecraft("bell")
        private val RAIDERS = minecraft("raiders")
        private val ENTITY_EFFECT = minecraft("entity_effect")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BellBlockEntity(session, position, state)
    }
}
