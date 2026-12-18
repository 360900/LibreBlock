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

import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.tags.TagManager
import org.libreblock.tags.block.MinecraftBlockTags.isIn

/** The block groups of block/entities, Data and identifiers. */
object BlockEntityTypes {

    private val BLOCKS: Map<ResourceLocation, ResourceLocation> = HashMap<ResourceLocation, ResourceLocation>().apply {
        fun put(block: String, type: String) = put(minecraft(block), minecraft(type))
        fun each(blocks: Iterable<String>, block: (String) -> String, type: String) = blocks.forEach { put(block(it), type) }

        val woods = listOf("oak", "spruce", "birch", "acacia", "cherry", "jungle", "dark_oak", "pale_oak", "crimson", "warped", "mangrove", "bamboo", "poplar")
        val colors = listOf("white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")

        put("furnace", "furnace")
        put("chest", "chest")
        put("trapped_chest", "trapped_chest")
        put("ender_chest", "ender_chest")
        put("jukebox", "jukebox")
        put("dispenser", "dispenser")
        put("dropper", "dropper")
        each(woods, { "${it}_sign" }, "sign")
        each(woods, { "${it}_wall_sign" }, "sign")
        each(woods, { "${it}_hanging_sign" }, "hanging_sign")
        each(woods, { "${it}_wall_hanging_sign" }, "hanging_sign")
        put("spawner", "mob_spawner")
        put("creaking_heart", "creaking_heart")
        put("moving_piston", "piston")
        put("brewing_stand", "brewing_stand")
        put("enchanting_table", "enchanting_table")
        put("end_portal", "end_portal")
        put("beacon", "beacon")
        listOf(
            "skeleton_skull", "skeleton_wall_skull", "creeper_head", "creeper_wall_head", "dragon_head", "dragon_wall_head",
            "zombie_head", "zombie_wall_head", "wither_skeleton_skull", "wither_skeleton_wall_skull", "player_head",
            "player_wall_head", "piglin_head", "piglin_wall_head",
        ).forEach { put(it, "skull") }
        put("daylight_detector", "daylight_detector")
        put("hopper", "hopper")
        put("comparator", "comparator")
        each(colors, { "${it}_banner" }, "banner")
        each(colors, { "${it}_wall_banner" }, "banner")
        put("structure_block", "structure_block")
        put("end_gateway", "end_gateway")
        put("command_block", "command_block")
        put("chain_command_block", "command_block")
        put("repeating_command_block", "command_block")
        put("shulker_box", "shulker_box")
        each(colors, { "${it}_shulker_box" }, "shulker_box")
        put("conduit", "conduit")
        put("barrel", "barrel")
        put("smoker", "smoker")
        put("blast_furnace", "blast_furnace")
        put("lectern", "lectern")
        put("bell", "bell")
        put("jigsaw", "jigsaw")
        put("campfire", "campfire")
        put("soul_campfire", "campfire")
        put("bee_nest", "beehive")
        put("beehive", "beehive")
        put("sculk_sensor", "sculk_sensor")
        put("calibrated_sculk_sensor", "calibrated_sculk_sensor")
        put("sculk_catalyst", "sculk_catalyst")
        put("sculk_shrieker", "sculk_shrieker")
        put("chiseled_bookshelf", "chiseled_bookshelf")
        each(woods, { "${it}_shelf" }, "shelf")
        put("suspicious_sand", "brushable_block")
        put("suspicious_gravel", "brushable_block")
        put("decorated_pot", "decorated_pot")
        put("crafter", "crafter")
        put("trial_spawner", "trial_spawner")
        put("vault", "vault")
        put("test_block", "test_block")
        put("test_instance_block", "test_instance_block")
        listOf(
            "copper_golem_statue", "exposed_copper_golem_statue", "weathered_copper_golem_statue", "oxidized_copper_golem_statue",
            "waxed_copper_golem_statue", "waxed_exposed_copper_golem_statue", "waxed_weathered_copper_golem_statue", "waxed_oxidized_copper_golem_statue",
        ).forEach { put(it, "copper_golem_statue") }
        put("potent_sulfur", "potent_sulfur")
        put("copper_chest", "chest")
        put("exposed_copper_chest", "chest")
        put("weathered_copper_chest", "chest")
        put("oxidized_copper_chest", "chest")
        put("waxed_copper_chest", "chest")
        put("waxed_exposed_copper_chest", "chest")
        put("waxed_weathered_copper_chest", "chest")
        put("waxed_oxidized_copper_chest", "chest")
    }

    fun typeOf(block: ResourceLocation): BlockEntityFactory<*>? = BLOCKS[block]?.let { DefaultBlockDataFactory[it] }

    fun keepsEntity(tags: TagManager, old: BlockState, new: BlockState): Boolean {
        if (new.block.identifier in COPPER_CHESTS && old.isIn(tags, COPPER_CHESTS_TAG)) return true
        return new.block.identifier in COPPER_GOLEM_STATUES && old.isIn(tags, COPPER_GOLEM_STATUES_TAG)
    }

    private val COPPER_CHESTS_TAG = minecraft("copper_chests")
    private val COPPER_GOLEM_STATUES_TAG = minecraft("copper_golem_statues")

    private val COPPER_CHESTS = listOf(
        "copper_chest", "exposed_copper_chest", "weathered_copper_chest", "oxidized_copper_chest",
        "waxed_copper_chest", "waxed_exposed_copper_chest", "waxed_weathered_copper_chest", "waxed_oxidized_copper_chest",
    ).map { minecraft(it) }.toSet()

    private val COPPER_GOLEM_STATUES = listOf(
        "copper_golem_statue", "exposed_copper_golem_statue", "weathered_copper_golem_statue", "oxidized_copper_golem_statue",
        "waxed_copper_golem_statue", "waxed_exposed_copper_golem_statue", "waxed_weathered_copper_golem_statue", "waxed_oxidized_copper_golem_statue",
    ).map { minecraft(it) }.toSet()

    fun build(session: PlaySession, position: BlockPosition, state: BlockState): BlockEntity? {
        val factory = typeOf(state.block.identifier) ?: return null
        return factory.build(session, position, state)
    }
}
