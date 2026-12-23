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

package org.libreblock.terminal.commands.session

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import de.bixilon.kutil.math.MathConstants.PIf
import de.bixilon.kutil.math.Trigonometry.sin
import org.libreblock.commands.nodes.ArgumentNode
import org.libreblock.commands.nodes.LiteralNode
import org.libreblock.commands.parser.brigadier._int.IntParser
import org.libreblock.commands.stack.CommandStack
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.player.additional.PlayerAdditional
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.Backports.nextDoublePort
import org.libreblock.util.Backports.nextFloatPort
import org.libreblock.util.KUtil.startInit
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import java.util.*
import kotlin.math.cbrt

object BenchmarkCommand : SessionCommand {
    override var node = LiteralNode("benchmark").addChild(
        LiteralNode("players", executor = { benchmarkPlayers(it) }).addChild(ArgumentNode("count", parser = IntParser(min = 0, max = 100000), executable = true)),
        LiteralNode("tnt", executor = { benchmarkTnt(it) }).addChild(ArgumentNode("count", parser = IntParser(min = 0, max = 100000), executable = true)),
    )


    /** Adds [count] entities around the player off the calling thread, between two frames, and moves them every tick. */
    private fun benchmark(session: PlaySession, count: Int, factory: (position: Vec3d, rotation: EntityRotation, id: Int) -> Entity) {
        val offset = session.player.physics.position
        val random = Random()

        val entities: MutableList<Entity> = ArrayList(count)
        val spread = maxOf(cbrt(count.toDouble()), 5.0)
        for (id in 0 until count) {
            val position = offset + Vec3d(random.nextDoublePort(-spread, spread), random.nextDoublePort(-spread, spread), random.nextDoublePort(-spread, spread))
            val rotation = EntityRotation(random.nextFloatPort(-179.0f, 179.0f), random.nextFloatPort(-89.0f, 89.0f))
            val entity = factory.invoke(position, rotation, id)
            entity.startInit()
            entity.data[Entity.NO_GRAVITY_DATA] = true
            entities += entity
            // TODO: make them move randomly?
        }
        // Between two frames, like a packet, and off the calling thread: chat runs commands on the render thread, which must not wait for the frame lock.
        // Only free ids: one in use would replace that entity, an earlier benchmark one included.
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) {
            session.ticker.exclusive {
                var next = BENCHMARK_IDS
                for (entity in entities) {
                    while (session.world.entities[next] != null) next++
                    session.world.entities.add(next++, null, entity)
                }
            }
        }

        var progress = 0.0f
        session.ticker += {
            val time = (System.currentTimeMillis() % 1000L) / 1000.0f
            progress += time
            if (progress > (PIf * 2)) {
                progress %= (PIf * 2)
            }
            val sin = sin(progress).toDouble()
            val delta = Vec3d(sin, if (sin > 0) 0.1 else -0.1, -sin)

            for (entity in entities) {
                entity.forceMove(delta)
            }
        }
    }

    private fun benchmarkPlayers(stack: CommandStack) {
        val session = stack.joined
        val count = stack.get<Int>("count") ?: 100
        val type = session.registries.entityType[RemotePlayerEntity] ?: return

        benchmark(session, count) { position, rotation, id -> RemotePlayerEntity(session, type, EntityData(session, Int2ObjectOpenHashMap()), position, rotation, PlayerAdditional("Dummy $id")) }
    }

    private fun benchmarkTnt(stack: CommandStack) {
        val session = stack.joined
        val count = stack.get<Int>("count") ?: 1000
        val type = session.registries.entityType[PrimedTNT] ?: return

        benchmark(session, count) { position, rotation, id -> PrimedTNT(session, type, EntityData(session, Int2ObjectOpenHashMap()), position, rotation) }
    }

    /** Above the ids a server hands out early in a session. */
    private const val BENCHMARK_IDS = 100000
}
