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

package org.libreblock.data.entities.block.sulfur

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.entities.block.BlockEntity
import org.libreblock.data.entities.block.BlockActionEntity
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.particle.types.render.texture.simple.fire.SmokeParticle
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

class PotentSulfurBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    var countdown = -1
    var eruptionStart: Long? = null

    override fun read(nbt: JsonObject) {
        countdown = nbt.int("countdown", -1)
    }

    override fun setBlockActionData(type: Int, data: Int) {
        eruptionStart = session.world.time.age
    }

    override fun onAddedToLevel() {
        if (eruptionStart == null) eruptionStart = session.world.time.age
    }

    private val stateName: String
        get() = state.properties.entries.firstOrNull { it.key.name == "potent_sulfur_state" }?.value?.toString()?.lowercase() ?: "dry"

    private fun passable(state: BlockState?): Boolean {
        if (state == null) return true
        val shape = (state.block as? org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock)?.getCollisionShape(state) ?: state.collisionShape
        return shape == null
    }

    private fun waterSource(state: BlockState?): Boolean {
        if (state == null) return false
        return state.block.identifier.path == "water" || BlockStateFlags.WATERLOGGED in state.flags
    }

    data class Source(val y: Int, val w: Int)

    fun source(): Source? {
        for (offset in 1..5) {
            val y = position.y + offset
            val state = session.world[BlockPosition(position.x, y, position.z)]
            if (state != null && waterSource(state) && passable(state)) continue
            if (!passable(state)) return null
            return Source(y, y - position.y - 1)
        }
        return null
    }

    override fun tick() {
        val state = stateName
        if (state == "dry") return
        val source = source()
        val world = session.world
        val particle = world.particle
        val gameTime = world.time.age
        if (state == "wet" || state == "dormant") {
            if (gameTime % 20L == 0L && source != null && particle != null) {
                particle += SmokeParticle(session, Vec3d(position.x + 0.5, source.y + 0.5, position.z + 0.5), MVec3d.EMPTY)
            }
            return
        }
        if (state != "erupting" && state != "continuous") return
        val start = eruptionStart ?: return
        val e = gameTime - start
        if (source != null) {
            if (e % 20L == 0L && particle != null) {
                particle += SmokeParticle(session, Vec3d(position.x + 0.5, source.y.toDouble(), position.z + 0.5), MVec3d.EMPTY)
            }
            if (e % 40L == 0L) world.audio?.play(if (state == "erupting") ERUPTION_ACTIVE else CONTINUOUS_ACTIVE, Vec3d(position.x + 0.5, source.y.toDouble(), position.z + 0.5), 1.0f, 1.0f)
        }
        launch(source)
    }

    fun launchHeight(source: Source?): Int {
        var h = 0
        val max = 6 * (source?.w ?: 0)
        while (h < max) {
            val state = session.world[BlockPosition(position.x, position.y + 1 + h, position.z)]
            if (state != null && !passable(state)) break
            h++
        }
        return h
    }

    fun speedLimit(source: Source?): Double = 0.3f.toDouble() + (source?.w ?: 0) * 0.1

    private fun launch(source: Source?) {
        val h = launchHeight(source)
        val box = AABB(
            Vec3d(position.x.toDouble(), (position.y + 1).toDouble(), position.z.toDouble()),
            Vec3d(position.x + 1.0, (position.y + 1 + if (h == 0) 1 else h).toDouble(), position.z + 1.0),
        )
        val speedLimit = speedLimit(source)
        session.world.entities.lock.acquire()
        try {
            for (entity in session.world.entities) {
                if (entity !is LivingEntity || entity.health <= 0.0) continue
                if (entity is PlayerEntity && entity.gamemode == Gamemodes.SPECTATOR) continue
                val aabb = entity.physics.aabb ?: continue
                if (!box.intersects(aabb)) continue
                if (entity.physics.velocity.y > -0.5 && entity.physics.fallDistance > 1.0f) entity.physics.fallDistance = 1.0f
                if (entity is LocalPlayerEntity && entity.abilities.flying) continue
                if (entity.primaryPassenger != null) continue
                if (session.tags.isIn(MinecraftTagTypes.ENTITY_TYPE, NOT_AFFECTED, entity.type)) continue
                if (entity.physics.velocity.y >= speedLimit) continue
                entity.physics.velocity.y += 0.2
            }
        } finally {
            session.world.entities.lock.release()
        }
    }

    companion object : BlockEntityFactory<PotentSulfurBlockEntity> {
        override val identifier = minecraft("potent_sulfur")
        private val NOT_AFFECTED = minecraft("not_affected_by_geysers")
        private val ERUPTION_ACTIVE = minecraft("block.potent_sulfur.eruption_active")
        private val CONTINUOUS_ACTIVE = minecraft("block.potent_sulfur.continuous_active")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = PotentSulfurBlockEntity(session, position, state)
    }
}
