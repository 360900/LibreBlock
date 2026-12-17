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

package org.libreblock.data.entities.block

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.conduit.ConduitBlockEntityRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.tags.block.MinecraftBlockTags.isIn
import org.libreblock.util.math.SineTable
import java.util.UUID

private val NAUTILUS = minecraft("nautilus")

class ConduitBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var target: UUID? = null
    var ticks = 0
    var active = false
        private set
    var hunting = false
        private set
    var rotation = 0.0f
    val frames: MutableList<BlockPosition> = mutableListOf()

    override fun read(nbt: JsonObject) {
        val array = when (val value = nbt["Target"]) {
            is IntArray -> value.takeIf { it.size == 4 }
            is List<*> -> if (value.size == 4 && value.all { it is Number }) IntArray(4) { (value[it] as Number).toInt() } else null
            else -> null
        }
        target = array?.let { UUID((it[0].toLong() shl 32) or (it[1].toLong() and 0xFFFFFFFFL), (it[2].toLong() shl 32) or (it[3].toLong() and 0xFFFFFFFFL)) }
    }

    override fun tick() {
        ticks++
        val world = session.world
        if (world.time.age % 40L == 0L) rebuild()
        particles()
        if (active) rotation += 1.0f
    }

    private fun rebuild() {
        frames.clear()
        val world = session.world
        var water = true
        for (dx in -1..1) for (dy in -1..1) for (dz in -1..1) {
            val state = world[BlockPosition(position.x + dx, position.y + dy, position.z + dz)]
            if (state?.stateFlags?.fluid?.kind != FluidKind.WATER) {
                water = false
                break
            }
        }
        if (water) {
            for (dx in -2..2) for (dy in -2..2) for (dz in -2..2) {
                val matches = (dx == 0 && (kotlin.math.abs(dy) == 2 || kotlin.math.abs(dz) == 2)) ||
                    (dy == 0 && (kotlin.math.abs(dx) == 2 || kotlin.math.abs(dz) == 2)) ||
                    (dz == 0 && (kotlin.math.abs(dx) == 2 || kotlin.math.abs(dy) == 2))
                if (!matches) continue
                val position = BlockPosition(position.x + dx, position.y + dy, position.z + dz)
                val state = world[position] ?: continue
                if (state.isIn(session.tags, CONDUIT_EFFECT_BLOCK)) frames += position
            }
        }
        active = frames.size >= 16
        hunting = frames.size >= 42
    }

    private fun particles() {
        val particle = session.world.particle ?: return
        val random = session.world.random
        var t = ticks + 35
        val s = SineTable.sin((t * 0.1f).toDouble()) / 2.0f + 0.5f
        val u = s.toDouble()
        val end = Vec3d(position.x + 0.5, position.y + 1.5 + (u * u + u) * 0.3f.toDouble(), position.z + 0.5)
        for (frame in frames) {
            if (random.nextInt(50) != 0) continue
            val ox = frame.x - position.x
            val oy = frame.y - position.y
            val oz = frame.z - position.z
            val x = ((-0.5f + random.nextFloat()) + ox)
            val y = ((-2.0f + random.nextFloat()) + oy)
            val z = ((-0.5f + random.nextFloat()) + oz)
            particle.insert(session, NAUTILUS, end, MVec3d(x.toDouble(), y.toDouble(), z.toDouble()))
        }
        val entity = target?.let { session.world.entities[it] } ?: return
        val width = 3.0f + entity.dimensions.x
        val height = entity.dimensions.y
        val x = ((-0.5f + random.nextFloat()) * width).toDouble()
        val y = (-1.0f + random.nextFloat() * height).toDouble()
        val z = ((-0.5f + random.nextFloat()) * width).toDouble()
        val eye = Vec3d(entity.physics.position.x, entity.physics.eyeY, entity.physics.position.z)
        particle.insert(session, NAUTILUS, eye, MVec3d(x, y, z))
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer = ConduitBlockEntityRenderer(this, context)

    fun drawnBob(partial: Float): Float {
        val u = SineTable.sin(((ticks + partial) * 0.1f).toDouble()) / 2.0f + 0.5f
        return 0.3f + 0.2f * (u * u + u)
    }

    companion object : BlockEntityFactory<ConduitBlockEntity> {
        override val identifier = minecraft("conduit")
        private val CONDUIT_EFFECT_BLOCK = minecraft("conduit_effect_block")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = ConduitBlockEntity(session, position, state)
    }
}
