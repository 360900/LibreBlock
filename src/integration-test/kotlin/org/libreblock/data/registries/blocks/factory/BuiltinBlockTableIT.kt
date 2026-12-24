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

package org.libreblock.data.registries.blocks.factory

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.latch.SimpleLatch
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.data.container.creative.CreativeTestUtil
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntityTypes
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.physics.PhysicsTestUtil.createPlayer
import org.libreblock.data.registries.blocks.flags.BlockFlags
import org.libreblock.data.registries.blocks.handler.entity.EntityCollisionHandler
import org.libreblock.data.registries.blocks.handler.entity.StepHandler
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.BlockStateFlags.toFlagSet
import org.libreblock.data.registries.blocks.survival.BlockSurvival
import org.libreblock.data.registries.blocks.types.Block
import org.libreblock.data.registries.blocks.handler.entity.Climbable
import org.libreblock.data.registries.blocks.types.properties.LightedBlock
import org.libreblock.data.registries.blocks.types.properties.item.BlockWithItem
import org.libreblock.data.registries.blocks.types.properties.shape.collision.CollidableBlock
import org.libreblock.data.registries.blocks.types.properties.shape.outline.OutlinedBlock
import org.libreblock.data.registries.blocks.wawla.BlockWawlaProvider
import org.libreblock.data.registries.fluid.FluidStates.fluidContent
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.PixLyzerUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.VanillaRegistries
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.tint.DefaultTints
import org.libreblock.gui.rendering.tint.TintManager
import org.libreblock.gui.rendering.tint.TintedBlock
import org.libreblock.input.interaction.use.BlockReactions
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.io.File
import java.util.TreeMap

/** Lists what the client knows of every block of the built-in 26.4 table, next to the 1.20.4 data that names classes. */
@Test(groups = ["block"])
class BuiltinBlockTableIT {
    private val position = BlockPosition(0, 64, 0)

    private fun session(registries: Registries): PlaySession {
        val session = createSession(1)
        session.registries.parent = registries
        createPlayer(session)
        val context = RenderContext::class.java.allocate()
        context::session.forceSet(session)
        val tints = TintManager(context)
        for (block in registries.block) (block as? TintedBlock)?.initTint(tints)
        DefaultTints.init(tints)
        return session
    }

    private fun interfaces(type: Class<*>): Set<String> {
        val result = sortedSetOf<String>()
        fun add(type: Class<*>?) {
            if (type == null) return
            for (entry in type.interfaces) {
                result += entry.simpleName
                add(entry)
            }
            add(type.superclass)
        }
        add(type)
        return result
    }

    private fun Block.row(): Map<String, String> {
        val row = linkedMapOf<String, String>()
        row["class"] = this::class.java.simpleName
        row["interfaces"] = interfaces(this::class.java).joinToString(" ")
        row["entity"] = BlockEntityTypes.typeOf(identifier)?.let { it::class.java.name.substringAfterLast('.') }.toString()
        row["tint"] = (this as? TintedBlock)?.tintProvider?.let { it::class.java.simpleName }.toString()
        row["sound"] = base.sound[emptyMap()].toString()
        row["values"] = "$hardness $friction $velocity $jumpBoost"
        row["handlers"] = HANDLERS.filter { it.isInstance(this) }.joinToString(" ") { it.simpleName }
        row["item"] = (this as? BlockWithItem<*>)?.item?.let { "${it.identifier} ${it::class.java.simpleName}" }.toString()
        return row
    }

    @Suppress("DEPRECATION")
    private fun BlockState.row(session: PlaySession): Map<String, String> {
        val row = linkedMapOf<String, String>()
        val light = (block as? LightedBlock)?.getLightProperties(this)
        // the tint and culling flags only say that the class may answer, the entity flag follows the block entity, the level of detail is of LibreBlock
        row["flags"] = (flags.toFlagSet() - setOf("TINTED", "CUSTOM_CULLING", "ENTITY")).sorted().joinToString(" ")
        row["light"] = light?.let { "${it.propagatesLight} ${it.skylightEnters} ${it.filtersSkylight} ${Directions.VALUES.joinToString("") { side -> if (it.propagatesLight(side)) "1" else "0" }}" }.toString()
        row["luminance"] = luminance.toString()
        row["fluid"] = fluidContent.toString()
        row["collision"] = (block as? CollidableBlock)?.getCollisionShape(this).toString()
        row["outline"] = (block as? OutlinedBlock)?.getOutlineShape(session, position, this).toString()
        session.world[position + Directions.DOWN] = session.registries.block[minecraft("stone")]!!.states.default
        row["survives"] = BlockSurvival.survives(BlockSurvival.WorldLevel(session.world), position, this).toString()
        session.world[position] = this
        row["use"] = BlockReactions(session).use(BlockTarget(Vec3d(0.5, 64.5, 0.5), 1.0, Directions.UP, this, null, position), Hands.MAIN, null).toString()
        session.world[position] = null
        return row
    }

    private val table by lazy {
        IT.REGISTRIES
        // own copies: the tint providers are set in them
        val legacy = Registries(false, IT.VERSION).apply { load(PixLyzerUtil.load(ResourcesProfile().apply { assets.defaultResourcePack = false }, IT.VERSION), SimpleLatch(0)) }
        val builtin = VanillaRegistries.load(CreativeTestUtil.VERSION, SimpleLatch(0))
        session(legacy) to session(builtin)
    }

    private fun PlaySession.blocks() = registries.parent!!.block

    /** Writes the table to build/, for reading. */
    fun `every block has a row`() {
        val (_, new) = table
        val rows = new.blocks().map { block -> block.identifier.path + (block.row() + block.states.default.row(new)).entries.joinToString("") { (key, value) -> "\t$key=$value" } }
        assertEquals(rows.size, BlockFlags.blocks.size)
        File("build/block-table.tsv").writeText(rows.joinToString("\n"))
    }

    fun `blocks of both versions behave the same`() {
        val (old, new) = table
        val differences = TreeMap<String, MutableSet<String>>()
        for (block in new.blocks()) {
            val previous = old.blocks()[block.identifier] ?: continue
            fun compare(now: Map<String, String>, before: Map<String, String>) {
                for ((key, value) in before) if (key !in UNREAD && now[key] != value) differences.getOrPut("$key: $value -> ${now[key]}") { sortedSetOf() } += block.identifier.path
            }
            compare(block.row(), previous.row())
            val states = previous.states.associateBy { it.names() }
            for (state in block.states) {
                val other = states[state.names()] ?: continue
                compare(state.row(new), other.row(old))
            }
        }
        File("build/block-differences.txt").writeText(differences.entries.joinToString("\n") { (key, blocks) -> "$key\n    ${blocks.size}: ${blocks.joinToString(" ")}" })
        // the 1.20.4 data gives the upper half of the crop a full cube where the shape table has none
        differences.values.forEach { it -= "pitcher_crop" }
        assertEquals(differences.filterValues { it.isNotEmpty() }.entries.joinToString("\n"), "")
    }

    /** Blocks added after 1.20.4 next to one of their family. */
    fun `families behave alike`() {
        val (_, new) = table
        val differences = mutableListOf<String>()
        for ((suffix, model, except, own) in FAMILIES) {
            fun row(block: Block) = (block.row() + block.states.default.row(new)).filterKeys { it !in UNREAD && it !in OWN && it !in own }
            val expected = row(new.blocks()[minecraft(model)]!!)
            val members = new.blocks().filter { it.identifier.path.endsWith(suffix) && it.identifier.path !in except }
            assertTrue(members.size > 1, suffix)
            for (member in members) {
                val row = row(member)
                for ((key, value) in expected) if (row[key] != value) differences += "${member.identifier.path} $key: $value -> ${row[key]}"
            }
        }
        assertEquals(differences.joinToString("\n"), "")
    }

    private fun BlockState.names() = properties.entries.associate { it.key.name to it.value.toString().lowercase() }

    private data class Family(val suffix: String, val model: String, val except: Set<String> = emptySet(), val own: Set<String> = emptySet())

    private companion object {
        val HANDLERS = listOf(EntityCollisionHandler::class.java, StepHandler::class.java, Climbable::class.java, BlockWawlaProvider::class.java)

        /** What the client reads nowhere, or by the identifier or the state instead. */
        val UNREAD = setOf("class", "interfaces", "item")

        /** What differs within a family. */
        val OWN = setOf("tint", "sound", "values", "luminance")
        val FAMILIES = listOf(
            Family("_door", "oak_door", setOf("iron_door")),
            Family("_trapdoor", "oak_trapdoor", setOf("iron_trapdoor")),
            Family("_fence", "oak_fence"),
            Family("_fence_gate", "oak_fence_gate"),
            Family("_wall", "cobblestone_wall"),
            Family("_stairs", "oak_stairs"),
            Family("_slab", "oak_slab"),
            Family("_button", "oak_button"),
            Family("_pressure_plate", "oak_pressure_plate"),
            Family("_leaves", "oak_leaves"),
            Family("_planks", "oak_planks"),
            Family("_log", "oak_log"),
            Family("_wall_hanging_sign", "oak_wall_hanging_sign"),
            Family("_wall_sign", "oak_wall_sign"),
            Family("_shelf", "oak_shelf"),
            Family("_torch", "torch", setOf("wall_torch", "soul_wall_torch", "redstone_wall_torch", "copper_wall_torch", "redstone_torch")),
            Family("_wall_torch", "wall_torch", setOf("redstone_wall_torch")),
            Family("_eyeblossom", "poppy", setOf("potted_open_eyeblossom", "potted_closed_eyeblossom")),
            Family("dandelion", "poppy", setOf("potted_dandelion", "potted_golden_dandelion")),
            Family("_dry_grass", "short_grass", own = setOf("outline")),
            Family("lightning_rod", "lightning_rod"),
            Family("copper_bulb", "copper_bulb"),
            Family("copper_grate", "copper_grate"),
            Family("_bars", "iron_bars"),
            Family("_chain", "iron_chain"),
            Family("copper_lantern", "lantern"),
            Family("copper_chest", "chest"),
            Family("_bed", "red_bed", own = setOf("collision", "outline")),
        )
    }
}
