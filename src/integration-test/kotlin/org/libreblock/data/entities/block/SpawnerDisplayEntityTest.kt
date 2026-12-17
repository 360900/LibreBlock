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

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.registries.blocks.TestBlocks
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.scoreboard.ScoreboardObjective
import org.libreblock.data.scoreboard.ScoreboardScore
import org.libreblock.data.scoreboard.team.Team
import org.libreblock.data.text.TextComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.entities.EntityRendererTestUtil
import org.libreblock.modding.event.events.scoreboard.ScoreTeamChangeEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/** block/entities, Mob spawner; rendering/entity-team-names, Data and identifiers and Edge cases. */
@Test(groups = ["block_entity"])
class SpawnerDisplayEntityTest {
    private class Scene {
        val session = EntityRendererTestUtil.createContext().requireSession().apply { registries.parent = CreativeTestUtil.vanilla }
        val team = Team("R").also { session.scoreboard.teams[it.name] = it }
        val spawner = MobSpawnerBlockEntity(session, BlockPosition(2, 64, 0), TestBlocks.TestBlock(minecraft("spawner")).states.default)
    }

    private fun data(id: String, vararg extra: Pair<String, Any>): JsonObject = mapOf("entity" to mapOf("id" to "minecraft:$id", "Team" to "R", *extra))

    /** A roll over this single potential always picks the pig. */
    private val pig = "SpawnPotentials" to listOf(mapOf("weight" to 1, "data" to data("pig")))

    fun `explicit spawn data wins over potentials without a roll`() = with(Scene()) {
        spawner.load(mapOf("SpawnData" to data("cave_spider"), pig))
        spawner.prepareRender()
        assertEquals(spawner.nextSpawnData?.entityId, "minecraft:cave_spider")
    }

    fun `a load without spawn data keeps the next record`() = with(Scene()) {
        spawner.load(mapOf("SpawnData" to data("cave_spider")))
        spawner.load(mapOf("Delay" to 5, pig))
        spawner.prepareRender()
        assertEquals(spawner.nextSpawnData?.entityId, "minecraft:cave_spider")
    }

    fun `a rejected load keeps its join once and never spins`() = with(Scene()) {
        spawner.load(mapOf("RequiredPlayerRange" to -1, "SpawnData" to data("wolf", "Owner" to "Kai")))
        spawner.prepareRender()
        assertEquals(team.members.size, 1)
        session.scoreboard.leave(team, team.members.single())
        spawner.prepareRender()
        assertTrue(team.members.isEmpty())
        spawner.tick()
        assertEquals(spawner.spin, 0.0)
    }

    fun `a built entity is kept across renders until the next load`() = with(Scene()) {
        session.world.entities.add(null, null, session.player)
        spawner.load(mapOf("RequiredPlayerRange" to -1, "SpawnData" to data("cave_spider")))
        spawner.prepareRender()
        spawner.prepareRender()
        assertEquals(team.members.size, 1)
        spawner.tick()
        assertTrue(spawner.spin > 0.0)
        spawner.load(mapOf("SpawnData" to data("cave_spider")))
        spawner.prepareRender()
        assertEquals(team.members.size, 2)
    }

    @Suppress("DEPRECATION")
    fun `a team packet arriving while a spawner entity joins on the render thread leaves one team`() = with(Scene()) {
        val board = session.scoreboard
        val blue = Team("B").also { board.teams[it.name] = it }
        val member = UUID(0x0000000100000002L, 0x00000003FFFFFFFFL).toString()
        board.objectives["o"] = ScoreboardObjective("o", TextComponent("O")).apply { scores[member] = ScoreboardScore(null, 0) }
        board.join(blue, member)
        var packet: CompletableFuture<Void>? = null
        session.events.listen<ScoreTeamChangeEvent> {
            if (packet != null || !it.remove) return@listen
            // The spawner join has left blue but not yet joined red; the packet gets 200 ms to slip in between.
            packet = CompletableFuture.runAsync { board.join(blue, member) }
            runCatching { packet!!.get(200, TimeUnit.MILLISECONDS) }
        }
        spawner.load(mapOf("SpawnData" to data("cave_spider", "UUID" to intArrayOf(1, 2, 3, -1))))
        spawner.prepareRender()
        packet!!.join()
        assertEquals(team.members.size + blue.members.size, 1)
        assertEquals(board.getTeam(member), blue)
    }
}
