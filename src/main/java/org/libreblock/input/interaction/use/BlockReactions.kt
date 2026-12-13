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

package org.libreblock.input.interaction.use

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.Axes
import org.libreblock.data.SoundCategories
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.registries.blocks.placement.BlockPlacement
import org.libreblock.data.registries.blocks.placement.BlockPlacement.wire
import org.libreblock.data.registries.blocks.signals.ComparatorSignals
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.survival.BlockSurvival.facing
import org.libreblock.data.registries.blocks.survival.BlockSurvival.lowerName
import org.libreblock.data.registries.blocks.survival.BlockSurvival.value
import org.libreblock.data.registries.blocks.survival.BlockSurvival.with
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.items.block.BlockItem
import org.libreblock.data.registries.item.items.block.PlaceableItem
import org.libreblock.data.registries.jukebox.JukeboxSong
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.particle.data.DustParticleData
import org.libreblock.data.text.formatting.color.Colors
import org.libreblock.data.world.ambient.AmbientEmit
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.input.interaction.InteractionMath
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.MinecraftTagTypes

/** The local use and attack reactions of doors, gates, redstone components and related blocks, see spec `block/reactions-redstone`. */
class BlockReactions(private val session: PlaySession) {
    private val world get() = session.world
    private val player get() = session.player
    private val mayBuild get() = player.abilities.mayBuild

    /** Statements 1 and 2: the item reaction, then the empty-hand reaction for the main hand; null for a block this spec does not cover. */
    fun use(target: BlockTarget, hand: Hands, stack: ItemStack?): UseHandler.Results? {
        val path = target.state.minecraftPath() ?: return null
        if (!covers(path)) return null
        item(target, path, stack)?.let { return it }
        return if (hand == Hands.MAIN) empty(target, path) else UseHandler.Results.PASS
    }

    /** Statement 37: the attack reaction run from break start. */
    fun attack(position: BlockPosition, state: BlockState) {
        if (state.minecraftPath() !in ORES) return
        oreParticles(position)
        if (state.value("lit") == "false") state.with("lit", true)?.let { world[position] = it }
    }

    private fun BlockState.minecraftPath() = block.identifier.takeIf { it.namespace == "minecraft" }?.path

    private fun covers(path: String) = path.endsWith("_door") || path.endsWith("_trapdoor") || path.endsWith("_fence_gate") || path.endsWith("_button") ||
        path.endsWith("_pressure_plate") || path.endsWith("copper_bulb") || path.endsWith("lightning_rod") || path in ORES || path in COVERED

    /** The item reaction; null asks for the empty-hand path. */
    private fun item(target: BlockTarget, path: String, stack: ItemStack?): UseHandler.Results? = when (path) {
        "note_block" -> if (target.direction == Directions.UP && tagged(NOTEBLOCK_TOP_INSTRUMENTS, stack)) UseHandler.Results.PASS else null
        in ORES -> {
            oreParticles(target.blockPosition)
            if (stack != null && placeable(target, stack)) UseHandler.Results.PASS else UseHandler.Results.SUCCESS
        }

        "tnt" -> if (stack?.item?.identifier in IGNITERS) UseHandler.Results.SUCCESS else null
        "lectern" -> when {
            target.state.value("has_book") == "true" -> null
            tagged(LECTERN_BOOKS, stack) -> UseHandler.Results.SUCCESS
            stack == null -> UseHandler.Results.PASS
            else -> null
        }

        "jukebox" -> if (target.state.value("has_record") == "false" && stack != null && JukeboxSong.playable(stack)) UseHandler.Results.SUCCESS else null
        else -> null
    }

    private fun empty(target: BlockTarget, path: String): UseHandler.Results = when {
        path == "iron_door" || path == "iron_trapdoor" -> UseHandler.Results.PASS
        path.endsWith("_door") -> toggle(target, "block.${material(path)}_door")
        path.endsWith("_trapdoor") -> toggle(target, "block.${material(path)}_trapdoor")
        path.endsWith("_fence_gate") -> gate(target, material(path).let { if (it == "wooden") "block.fence_gate" else "block.${it}_fence_gate" })
        path.endsWith("_button") -> button(target, path)
        path == "lever" -> lever(target)
        path == "note_block" || path in CONTAINERS -> UseHandler.Results.SUCCESS
        path == "repeater" -> repeater(target)
        path == "comparator" -> if (ComparatorSignals.use(session, target.blockPosition, target.state, Hands.MAIN)) UseHandler.Results.SUCCESS else UseHandler.Results.PASS
        path == "daylight_detector" -> if (mayBuild) UseHandler.Results.SUCCESS else UseHandler.Results.PASS
        path == "redstone_wire" -> wire(target)
        path == "bell" -> bell(target)
        path == "lectern" -> if (target.state.value("has_book") == "true") UseHandler.Results.SUCCESS else UseHandler.Results.SUCCESS_NO_SWING
        path == "jukebox" -> if (target.state.value("has_record") == "true") UseHandler.Results.SUCCESS else UseHandler.Results.PASS
        else -> UseHandler.Results.PASS
    }

    private fun tagged(tag: ResourceLocation, stack: ItemStack?) = stack != null && session.tags.isIn(MinecraftTagTypes.ITEM, tag, stack.item)

    /** Sound table. */
    private fun material(path: String) = when {
        path.startsWith("cherry_") -> "cherry_wood"
        path.startsWith("bamboo_") -> "bamboo_wood"
        path.startsWith("crimson_") || path.startsWith("warped_") -> "nether_wood"
        "copper" in path -> "copper"
        path.startsWith("stone_") || path.startsWith("polished_blackstone_") -> "stone"
        else -> "wooden"
    }

    /** Statement 5: a pitch draw, where any, then the seed draw. */
    private fun sound(position: BlockPosition, sound: String, pitch: Float) {
        val seed = world.soundSeeds.nextLong()
        world.audio?.playLevel(minecraft(sound), position.center, SoundCategories.BLOCK, 1.0f, pitch, seed = seed)
    }

    private fun pitch() = 0.9f + 0.1f * world.random.nextFloat()

    /** Statement 6. */
    private fun experiments() {
        if (ComparatorSignals.REDSTONE_EXPERIMENTS in session.features) world.random.nextInt(ComparatorSignals.ORIENTATIONS)
    }

    /** Statement 7. */
    private fun dust(position: Vec3d) {
        val type = session.registries.particleType[DUST] ?: return
        LevelEventHandler.insert(session, type, position, MVec3d(), DustParticleData(Colors.TRUE_RED.rgba(), 1.0f, type))
    }

    /** Statements 10 and 12. */
    private fun toggle(target: BlockTarget, sound: String): UseHandler.Results {
        val open = target.state.value("open") != "true"
        target.state.with("open", open)?.let { world[target.blockPosition] = it }
        sound(target.blockPosition, if (open) "$sound.open" else "$sound.close", pitch())
        return UseHandler.Results.SUCCESS
    }

    /** Statements 13 and 14. */
    private fun gate(target: BlockTarget, sound: String): UseHandler.Results {
        val state = target.state
        val open = state.value("open") != "true"
        var next = state
        if (open) {
            val direction = InteractionMath.horizontal(player.physics.rotation.yaw)
            if (state.facing() == direction.inverted) next = next.with("facing", direction.lowerName()) ?: next
        }
        next.with("open", open)?.let { world[target.blockPosition] = it }
        sound(target.blockPosition, if (open) "$sound.open" else "$sound.close", pitch())
        return UseHandler.Results.SUCCESS
    }

    /** Statements 15 and 16. */
    private fun lever(target: BlockTarget): UseHandler.Results {
        val state = target.state
        if (state.value("powered") == "false") {
            val away = state.facing().inverted
            val attached = when (state.value("face")) {
                "ceiling" -> Directions.UP
                "floor" -> Directions.DOWN
                else -> away
            }
            val p = target.blockPosition
            dust(Vec3d(p.x + 0.5 + 0.1 * away.x + 0.2 * attached.x, p.y + 0.5 + 0.1 * away.y + 0.2 * attached.y, p.z + 0.5 + 0.1 * away.z + 0.2 * attached.z))
        }
        return UseHandler.Results.SUCCESS
    }

    /** Statements 17 and 18. */
    private fun button(target: BlockTarget, path: String): UseHandler.Results {
        if (target.state.value("powered") == "true") return UseHandler.Results.SUCCESS_NO_SWING
        target.state.with("powered", true)?.let { world[target.blockPosition] = it }
        experiments()
        sound(target.blockPosition, "block.${material(path)}_button.click_on", 1.0f)
        return UseHandler.Results.SUCCESS
    }

    /** Statement 22. */
    private fun repeater(target: BlockTarget): UseHandler.Results {
        if (!mayBuild) return UseHandler.Results.PASS
        val delay = target.state.value("delay")?.toIntOrNull() ?: return UseHandler.Results.SUCCESS
        target.state.with("delay", delay % 4 + 1)?.let { world[target.blockPosition] = it }
        return UseHandler.Results.SUCCESS
    }

    /** Statements 25 to 29. */
    private fun wire(target: BlockTarget): UseHandler.Results {
        if (!mayBuild) return UseHandler.Results.PASS
        val state = target.state
        val position = target.blockPosition
        fun connected(wire: BlockState, side: Directions) = wire.value(side.lowerName()).let { it == "side" || it == "up" }
        val cross = HORIZONTAL.all { connected(state, it) }
        if (!cross && HORIZONTAL.any { connected(state, it) }) return UseHandler.Results.PASS
        val level = BlockPlacement.WorldLevel(world)
        val raw = level.wire(state, position, false)
        val next = if (cross && HORIZONTAL.none { connected(raw, it) }) raw else level.wire(state, position)
        if (next == state) return UseHandler.Results.PASS
        world[position] = next
        experiments()
        return UseHandler.Results.SUCCESS
    }

    /** Statements 33 and 34. */
    private fun bell(target: BlockTarget): UseHandler.Results {
        val face = target.direction
        if (face.axis == Axes.Y || target.position.y - target.blockPosition.y > BELL_LIMIT) return UseHandler.Results.PASS
        val axis = target.state.facing().axis
        val proper = when (target.state.value("attachment")) {
            "floor" -> face.axis == axis
            "single_wall", "double_wall" -> face.axis != axis
            else -> true
        }
        return if (proper) UseHandler.Results.SUCCESS else UseHandler.Results.PASS
    }

    /** Statement 35: a dust particle on each face whose neighbour lacks the solid-render flag (other/corrections-1 statement 14). */
    private fun oreParticles(position: BlockPosition) {
        for (direction in Directions.VALUES) {
            if (AmbientEmit.solidRender(world[position + direction])) continue
            val x = if (direction.axis == Axes.X) 0.5 + 0.5625 * direction.x else world.random.nextFloat().toDouble()
            val y = if (direction.axis == Axes.Y) 0.5 + 0.5625 * direction.y else world.random.nextFloat().toDouble()
            val z = if (direction.axis == Axes.Z) 0.5 + 0.5625 * direction.z else world.random.nextFloat().toDouble()
            dust(Vec3d(position.x + x, position.y + y, position.z + z))
        }
    }

    /** Statement 36: a block item whose placement would replace the block one step along the clicked face. */
    private fun placeable(target: BlockTarget, stack: ItemStack): Boolean {
        if (stack.item !is PlaceableItem) return false
        val rotation = player.physics.rotation
        val context = BlockPlacement.Context(target.blockPosition, target.direction, target.position, target.inside, (stack.item as? BlockItem<*>)?.block, stack, rotation.yaw, rotation.pitch, player.isSneaking)
        return context.replaceable(world[target.blockPosition + target.direction], false)
    }

    private companion object {
        val DUST = minecraft("dust")
        val NOTEBLOCK_TOP_INSTRUMENTS = minecraft("noteblock_top_instruments")
        val LECTERN_BOOKS = minecraft("lectern_books")
        val IGNITERS = setOf(minecraft("flint_and_steel"), minecraft("fire_charge"))
        val ORES = setOf("redstone_ore", "deepslate_redstone_ore")
        val CONTAINERS = setOf("dispenser", "dropper", "crafter", "hopper")
        val COVERED = CONTAINERS + setOf(
            "lever", "note_block", "repeater", "comparator", "daylight_detector", "redstone_wire", "bell", "tnt", "lectern", "jukebox",
            "tripwire_hook", "tripwire", "piston", "sticky_piston", "piston_head", "moving_piston",
            "redstone_torch", "redstone_wall_torch", "redstone_block", "redstone_lamp", "target", "observer", "sculk_sensor", "calibrated_sculk_sensor", "sculk_shrieker",
            "rail", "powered_rail", "detector_rail", "activator_rail", "slime_block", "honey_block", "big_dripleaf",
        )
        val HORIZONTAL = arrayOf(Directions.NORTH, Directions.EAST, Directions.SOUTH, Directions.WEST)
        val BELL_LIMIT = 0.8124f.toDouble()
    }
}
