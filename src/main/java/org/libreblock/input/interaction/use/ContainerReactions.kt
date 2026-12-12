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

package org.libreblock.input.interaction.use

import de.bixilon.kmath.vec.vec3.d.MVec3d
import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.data.SoundCategories
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BeehiveBlockEntity
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.animal.Bee
import org.libreblock.data.entities.entities.player.Hands
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.registries.blocks.flags.FluidKind
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.blocks.state.manager.PropertyStateManager
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.BlockPredicates
import org.libreblock.data.registries.item.behavior.BucketBehavior
import org.libreblock.data.registries.item.behavior.ItemBehaviorHelpers
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.item.behavior.PerItemPredictions
import org.libreblock.data.registries.item.behavior.PlayerInventoryOps
import org.libreblock.data.registries.item.items.block.BlockItem
import org.libreblock.data.registries.item.items.block.legacy.PixLyzerBlockItem
import org.libreblock.data.registries.misc.event.world.LevelEventHandler
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.ambient.AmbientEmit
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.tags.MinecraftTagTypes
import org.libreblock.util.math.ApproxMath
import kotlin.math.abs
import kotlin.math.floor

/** block/reactions-containers: the item and empty-hand reactions of containers, workstations, cauldrons, food, plant, storage and utility blocks. */
class ContainerReactions(private val use: UseHandler) {
    private val session = use.session
    private val player get() = session.player

    enum class Reaction { SUCCESS, SERVER_SUCCESS, CONSUME, PASS, FALLBACK }

    /** The item reaction of [target] for [hand] holding [stack], null for a block this spec does not describe. */
    fun item(target: BlockTarget, hand: Hands, stack: ItemStack?): Reaction? {
        val id = target.state.block.identifier
        if (id.namespace != Namespaces.MINECRAFT) return null
        val path = id.path
        return when {
            isContainer(path) -> Reaction.FALLBACK
            path == "light" -> Reaction.FALLBACK
            path in CAULDRONS -> cauldron(path, target, stack)
            path == "campfire" || path == "soul_campfire" -> campfire(target, stack)
            path == "cake" -> cake(target, hand, stack)
            isCandleCake(path) -> candleCake(target, stack)
            isCandle(path) -> candle(target, stack)
            path == "composter" -> if ((target.state.int("level") ?: 0) < 8 && stack != null && ItemData.has(stack, "minecraft:compostable")) Reaction.SUCCESS else Reaction.FALLBACK
            path == "beehive" || path == "bee_nest" -> if (target.state.int("honey_level") == 5 && stack?.item?.identifier == GLASS_BOTTLE) harvest(target, hand, stack) else Reaction.FALLBACK
            path == "respawn_anchor" -> charge(target, hand, stack)
            path == "flower_pot" || path in POTTED -> pot(target, hand, stack)
            path == "sweet_berry_bush" -> if (stack?.item?.identifier == BONE_MEAL && (target.state.int("age") ?: 0) < 3) Reaction.PASS else Reaction.FALLBACK
            path == "cave_vines" || path == "cave_vines_plant" -> Reaction.FALLBACK
            path == "chiseled_bookshelf" -> if (!inTag(stack, BOOKSHELF_BOOKS)) Reaction.FALLBACK else when (bookshelf(target)) {
                null -> Reaction.PASS
                true -> Reaction.FALLBACK
                false -> Reaction.SUCCESS
            }

            path in SHELVES -> if (hand == Hands.OFF || slot(target, 1) == null || player.items.inventory[Hands.MAIN] == null) Reaction.PASS else Reaction.CONSUME
            path == "decorated_pot" -> Reaction.SUCCESS
            path == "vault" -> if (stack != null && target.state.string("vault_state") == "active") Reaction.SERVER_SUCCESS else Reaction.FALLBACK
            path.endsWith("_bed") || path == "dragon_egg" -> Reaction.FALLBACK
            path == "pumpkin" -> if (stack?.item?.identifier == SHEARS) Reaction.SUCCESS else Reaction.FALLBACK
            else -> null
        }
    }

    /** Statement 42: whether the selected slot of a chiseled bookshelf is occupied, null without a slot. */
    private fun bookshelf(target: BlockTarget): Boolean? = slot(target, 2)?.let { target.state.bool("slot_${it}_occupied") }

    private fun slot(target: BlockTarget, rows: Int): Int? {
        val facing = Directions.entries.firstOrNull { it.name.lowercase() == target.state.string("facing") } ?: return null
        val hit = target.position
        return slot(facing, target.direction, hit.x - target.blockPosition.x, hit.y - target.blockPosition.y, hit.z - target.blockPosition.z, rows, 3)
    }

    /** Statement 34. */
    private fun pot(target: BlockTarget, hand: Hands, stack: ItemStack?): Reaction {
        val content = placed(stack)?.takeIf { it.namespace == Namespaces.MINECRAFT && it.path in POTS } ?: return Reaction.FALLBACK
        if (target.state.block.identifier.path != "flower_pot") return Reaction.CONSUME
        val potted = session.registries.block[minecraft(POTS[content.path]!!)]?.states?.default ?: return Reaction.FALLBACK
        session.world[target.blockPosition] = potted
        if (!player.abilities.infiniteMaterials) player.items.inventory[hand] = stack!!.with(count = stack.count - 1)
        return Reaction.SUCCESS
    }

    /** Statement 35. */
    private fun unpot(target: BlockTarget): Reaction {
        val path = target.state.block.identifier.path
        if (path == "flower_pot") return Reaction.CONSUME
        val content = session.registries.item[minecraft(POTTED[path]!!)]?.let { ItemStack(it) }
        if (!PlayerInventoryOps(player.items.inventory).insert(content, player.abilities.infiniteMaterials)) ItemBehaviorHelpers.localDrop(content, use.predictions::swingMainHand)
        session.registries.block[FLOWER_POT]?.states?.default?.let { session.world[target.blockPosition] = it }
        return Reaction.SUCCESS
    }

    /** Statement 27. */
    private fun charge(target: BlockTarget, hand: Hands, stack: ItemStack?): Reaction {
        val charges = target.state.int("charges") ?: return Reaction.FALLBACK
        if (charges >= 4) return Reaction.FALLBACK
        if (stack?.item?.identifier == GLOWSTONE) {
            session.world[target.blockPosition] = target.state.with("charges", charges + 1)
            if (!player.abilities.infiniteMaterials) player.items.inventory[hand] = stack.with(count = stack.count - 1)
            return Reaction.SUCCESS
        }
        return if (hand == Hands.MAIN && player.items.inventory[Hands.OFF]?.item?.identifier == GLOWSTONE) Reaction.PASS else Reaction.FALLBACK
    }

    /** Statement 25. */
    private fun harvest(target: BlockTarget, hand: Hands, stack: ItemStack): Reaction {
        val inventory = player.items.inventory
        val shrunk = stack.with(count = stack.count - 1)
        inventory[hand] = shrunk
        use.predictions.callbacks.playPlayerSound(BOTTLE_FILL, 1.0f, 1.0f, SoundCategories.BLOCK)
        val honey = session.registries.item[HONEY_BOTTLE]?.let { ItemStack(it) }
        if (shrunk == null) inventory[hand] = honey else if (!PlayerInventoryOps(inventory).insert(honey, player.abilities.infiniteMaterials)) ItemBehaviorHelpers.localDrop(honey, use.predictions::swingMainHand)
        resetHive(target)
        return Reaction.SUCCESS
    }

    /** Statements 25.1 to 25.3. */
    private fun resetHive(target: BlockTarget) {
        val position = target.blockPosition
        val world = session.world
        if (!smoky(position) && (world.getBlockEntity(position) as? BeehiveBlockEntity)?.bees?.isNotEmpty() == true) {
            val box = AABB(position.x - 8.0, position.y - 6.0, position.z - 8.0, position.x + 9.0, position.y + 7.0, position.z + 9.0)
            val entities = world.entities.filter { it.physics.aabb?.intersects(box) == true && (it !is PlayerEntity || it.gamemode != Gamemodes.SPECTATOR) }
            val bees = entities.filterIsInstance<Bee>()
            val players = entities.filterIsInstance<PlayerEntity>()
            if (bees.isNotEmpty() && players.isNotEmpty()) for (bee in bees) {
                if (validTarget(bee.target)) continue
                bee.target = players[world.random.nextInt(players.size)].takeIf { validTarget(it) }
            }
        }
        world[position] = target.state.with("honey_level", 0)
    }

    /** Statement 25.1. */
    private fun smoky(position: BlockPosition): Boolean {
        for (depth in 1..5) {
            val state = session.world[BlockPosition(position.x, position.y - depth, position.z)]
            if (litCampfire(state)) return true
            if (AmbientEmit.collision(state, position).any { overlapsPost(it) }) return litCampfire(session.world[BlockPosition(position.x, position.y - depth - 1, position.z)])
        }
        return false
    }

    private fun litCampfire(state: BlockState?) = state != null && session.tags.isIn(MinecraftTagTypes.BLOCK, CAMPFIRES, state.block) && state.bool("lit")

    private fun validTarget(entity: Entity?): Boolean {
        if (entity !is LivingEntity || !entity.isAlive) return false
        if (entity !is PlayerEntity) return true
        if (entity.gamemode == Gamemodes.CREATIVE || entity.gamemode == Gamemodes.SPECTATOR) return false
        if (entity === player && player.abilities.invulnerable) return false
        return session.world.difficulty?.difficulty != Difficulties.PEACEFUL
    }

    /** Statement 18. */
    private fun cake(target: BlockTarget, hand: Hands, stack: ItemStack?): Reaction {
        val candle = placed(stack)?.takeIf { inTag(stack, CANDLES) && isCandle(it.path) } ?: return Reaction.FALLBACK
        if (target.state.int("bites") != 0) return Reaction.FALLBACK
        val cake = session.registries.block[minecraft(candle.path + "_cake")]?.states?.default?.with("lit", false) ?: return Reaction.FALLBACK
        if (!player.abilities.infiniteMaterials) player.items.inventory[hand] = stack!!.with(count = stack.count - 1)
        session.world[target.blockPosition] = cake
        return Reaction.SUCCESS
    }

    /** Statement 20. */
    private fun candleCake(target: BlockTarget, stack: ItemStack?): Reaction {
        val item = stack?.item?.identifier
        if (item == FLINT_AND_STEEL || item == FIRE_CHARGE) return Reaction.PASS
        if (target.position.y - target.blockPosition.y <= 0.5 || stack != null || !target.state.bool("lit")) return Reaction.FALLBACK
        val position = target.blockPosition
        session.world[position] = target.state.with("lit", false)
        smoke(Vec3d(position.x + 0.5, position.y + 1.0, position.z + 0.5))
        return Reaction.SUCCESS
    }

    /** Statement 22. */
    private fun candle(target: BlockTarget, stack: ItemStack?): Reaction {
        val state = target.state
        if (stack != null || !player.abilities.mayBuild || !state.bool("lit")) return Reaction.FALLBACK
        val position = target.blockPosition
        session.world[position] = state.with("lit", false)
        for (offset in BucketBehavior.CANDLE_OFFSETS[state.int("candles")].orEmpty()) smoke(Vec3d(position.x + offset.x, position.y + offset.y, position.z + offset.z))
        return Reaction.SUCCESS
    }

    private fun smoke(position: Vec3d) = spawn(BucketBehavior.SpawnedParticle(SMOKE, position, Vec3d(0.0, SMOKE_SPEED, 0.0)))

    /** Statement 17: whether the player can eat, and the eating itself. */
    private fun eat(): Boolean {
        val health = player.healthCondition
        if (!canEat(player.abilities.invulnerable, health.hunger)) return false
        val (food, saturation) = eaten(health.hunger, health.saturation)
        player.healthCondition = health.copy(hunger = food, saturation = saturation)
        return true
    }

    /** Statement 19. */
    private fun eatCake(target: BlockTarget): Reaction {
        if (!eat()) return if (player.items.inventory[Hands.MAIN] == null) Reaction.CONSUME else Reaction.PASS
        val bites = target.state.int("bites") ?: 0
        if (bites < 6) session.world[target.blockPosition] = target.state.with("bites", bites + 1) else remove(target)
        return Reaction.SUCCESS
    }

    /** Statement 21. */
    private fun eatCandleCake(target: BlockTarget): Reaction {
        if (!eat()) return Reaction.PASS
        session.registries.block[CAKE]?.states?.default?.let { session.world[target.blockPosition] = it.with("bites", 1) }
        return Reaction.SUCCESS
    }

    /** Remove P (Terms): the state of the fluid at P, air when dry. */
    private fun remove(target: BlockTarget) {
        session.world[target.blockPosition] = if (target.state.bool("waterlogged")) session.registries.block[WATER]?.states?.default else null
    }

    private fun placed(stack: ItemStack?): ResourceLocation? = when (val item = stack?.item) {
        is BlockItem<*> -> item.block.identifier
        is PixLyzerBlockItem -> item.block.identifier
        else -> null
    }

    /** Statement 16. */
    private fun campfire(target: BlockTarget, stack: ItemStack?): Reaction {
        val items = session.registries.item
        val id = if (stack == null) items[AIR]?.let { items.getId(it) } else items.getId(stack.item)
        if (id != null && id in player.items.recipes.propertySets[CAMPFIRE_INPUT].orEmpty()) return Reaction.CONSUME
        val state = target.state
        if (!inTag(stack, DOUSES_CAMPFIRES) || !state.bool("lit")) return Reaction.FALLBACK
        BucketBehavior.spawnCampfireDouseSmoke(target.blockPosition, state.bool("signal_fire"), session.world.random, ::spawn)
        session.world[target.blockPosition] = state.with("lit", false)
        return Reaction.SUCCESS
    }

    private fun spawn(particle: BucketBehavior.SpawnedParticle) {
        val type = session.registries.particleType[particle.type] ?: return
        LevelEventHandler.insert(session, type, particle.position, MVec3d(particle.velocity.x, particle.velocity.y, particle.velocity.z), alwaysVisible = particle.forced)
    }

    /** Statements 13 and 14. */
    private fun cauldron(path: String, target: BlockTarget, stack: ItemStack?): Reaction {
        if (stack == null) return Reaction.FALLBACK
        if (path == "water_cauldron" && inTag(stack, CAULDRON_CAN_REMOVE_DYE)) return if (ItemData.has(stack, "minecraft:dyed_color")) Reaction.SUCCESS else Reaction.FALLBACK
        val item = stack.item.identifier
        if (item.namespace != Namespaces.MINECRAFT) return Reaction.FALLBACK
        val full = target.state.int("level") == 3
        return when {
            item.path == "water_bucket" -> Reaction.SUCCESS
            item.path == "lava_bucket" || item.path == "powder_snow_bucket" -> if (water(target.blockPosition + Directions.UP)) Reaction.CONSUME else Reaction.SUCCESS
            path == "cauldron" -> if (item.path == "potion" && waterPotion(stack)) Reaction.SUCCESS else Reaction.FALLBACK
            path == "water_cauldron" -> when {
                item.path == "bucket" -> if (full) Reaction.SUCCESS else Reaction.FALLBACK
                item.path == "glass_bottle" -> Reaction.SUCCESS
                item.path == "potion" -> if (!full && waterPotion(stack)) Reaction.SUCCESS else Reaction.FALLBACK
                item.path.endsWith("_banner") -> if ((ItemData[stack, "minecraft:banner_patterns"] as? List<*>).isNullOrEmpty()) Reaction.FALLBACK else Reaction.SUCCESS
                item.path.endsWith("_shulker_box") -> Reaction.SUCCESS
                else -> Reaction.FALLBACK
            }

            item.path != "bucket" -> Reaction.FALLBACK
            path == "lava_cauldron" || full -> Reaction.SUCCESS
            else -> Reaction.FALLBACK
        }
    }

    private fun waterPotion(stack: ItemStack) = PerItemPredictions.isWaterPotionWithoutCustomEffects(stack, session.registries)

    private fun water(position: BlockPosition): Boolean {
        val fluid = session.world[position]?.stateFlags?.fluid ?: return false
        if (fluid.kind != FluidKind.WATER) return false
        return session.tags.isIn(MinecraftTagTypes.FLUID, WATER, session.registries.fluid[WATER])
    }

    private fun inTag(stack: ItemStack?, tag: ResourceLocation) = stack != null && session.tags.isIn(MinecraftTagTypes.ITEM, tag, stack.item)

    private fun BlockState.string(name: String) = with(BlockPredicates) { value(name) }
    private fun BlockState.int(name: String) = string(name)?.toIntOrNull()
    private fun BlockState.bool(name: String) = string(name) == "true"

    private fun BlockState.with(name: String, value: Any): BlockState {
        val property = properties.keys.firstOrNull { it.name == name } ?: return this
        val parsed = (block.states as? PropertyStateManager)?.value(property, value.toString()) ?: return this
        return withProperties(property to parsed)
    }

    /** The empty-hand reaction of [target], run for the main hand after the item reaction's fallback. */
    fun empty(target: BlockTarget): Reaction {
        val path = target.state.block.identifier.path
        return when {
            isContainer(path) -> Reaction.SUCCESS
            path == "light" -> Reaction.CONSUME
            path == "cake" -> eatCake(target)
            isCandleCake(path) -> eatCandleCake(target)
            path == "composter" -> if (target.state.int("level") == 8) Reaction.SUCCESS.also { session.world[target.blockPosition] = target.state.with("level", 0) } else Reaction.PASS
            path == "respawn_anchor" -> if ((target.state.int("charges") ?: 0) == 0) Reaction.PASS else Reaction.CONSUME
            path == "flower_pot" || path in POTTED -> unpot(target)
            path == "sweet_berry_bush" -> if ((target.state.int("age") ?: 0) > 1) Reaction.SUCCESS else Reaction.PASS
            path == "cave_vines" || path == "cave_vines_plant" -> if (target.state.bool("berries")) Reaction.SUCCESS else Reaction.PASS
            path == "chiseled_bookshelf" -> when (bookshelf(target)) {
                null -> Reaction.PASS
                true -> Reaction.SUCCESS
                false -> Reaction.CONSUME
            }

            path.endsWith("_bed") -> Reaction.SERVER_SUCCESS
            path == "dragon_egg" -> Reaction.SUCCESS
            else -> Reaction.PASS
        }
    }

    companion object {
        private val CAULDRONS = setOf("cauldron", "water_cauldron", "lava_cauldron", "powder_snow_cauldron")
        private val CAULDRON_CAN_REMOVE_DYE = minecraft("cauldron_can_remove_dye")
        private val WATER = minecraft("water")
        private val AIR = minecraft("air")
        private val CAMPFIRE_INPUT = minecraft("campfire_input")
        private val DOUSES_CAMPFIRES = minecraft("douses_campfires")
        private val CONTAINERS = setOf(
            "chest", "trapped_chest", "ender_chest", "barrel", "furnace", "smoker", "blast_furnace", "brewing_stand", "beacon", "crafting_table", "cartography_table",
            "smithing_table", "loom", "stonecutter", "grindstone", "enchanting_table", "anvil", "chipped_anvil", "damaged_anvil",
        )

        private val CANDLES = minecraft("candles")
        private val CAKE = minecraft("cake")
        private val SMOKE = minecraft("smoke")
        private val FLINT_AND_STEEL = minecraft("flint_and_steel")
        private val FIRE_CHARGE = minecraft("fire_charge")
        private val SMOKE_SPEED = 0.1f.toDouble()
        private val GLASS_BOTTLE = minecraft("glass_bottle")
        private val HONEY_BOTTLE = minecraft("honey_bottle")
        private val BOTTLE_FILL = minecraft("item.bottle.fill")
        private val CAMPFIRES = minecraft("campfires")
        private val GLOWSTONE = minecraft("glowstone")
        private val FLOWER_POT = minecraft("flower_pot")
        private val BONE_MEAL = minecraft("bone_meal")
        private val BOOKSHELF_BOOKS = minecraft("bookshelf_books")
        private val SHEARS = minecraft("shears")
        private val SHELVES = setOf("acacia", "bamboo", "birch", "cherry", "crimson", "dark_oak", "jungle", "mangrove", "oak", "pale_oak", "poplar", "spruce", "warped").map { "${it}_shelf" }.toSet()

        /** Data and identifiers: the 39 pot contents and their potted blocks. */
        private val POTS: Map<String, String> = (
            listOf("torchflower") + listOf("oak", "spruce", "birch", "jungle", "acacia", "cherry", "dark_oak", "pale_oak", "poplar").map { "${it}_sapling" } + listOf(
                "mangrove_propagule", "fern", "dandelion", "golden_dandelion", "poppy", "blue_orchid", "allium", "azure_bluet", "red_tulip", "orange_tulip", "white_tulip", "pink_tulip",
                "oxeye_daisy", "cornflower", "lily_of_the_valley", "wither_rose", "red_mushroom", "brown_mushroom", "dead_bush", "cactus", "bamboo", "crimson_fungus", "warped_fungus",
                "crimson_roots", "warped_roots", "open_eyeblossom", "closed_eyeblossom",
            )
            ).associateWith { "potted_$it" } + mapOf("azalea" to "potted_azalea_bush", "flowering_azalea" to "potted_flowering_azalea_bush")
        private val POTTED = POTS.entries.associate { (content, potted) -> potted to content }
        private const val POST_MIN = 6.0 / 16.0
        private const val POST_MAX = 10.0 / 16.0
        private const val PI_FLOAT = 3.1415927410125732
        private const val NUTRITION = 2
        private const val SATURATION = NUTRITION * 0.1f * 2.0f

        /** Statement 8. */
        fun isContainer(path: String) = path in CONTAINERS || path.endsWith("copper_chest") || path == "shulker_box" || path.endsWith("_shulker_box")

        /** Statement 38: the player angle seen from the sign centre, (dx, dz) being the player's offset from it. */
        fun playerAngle(dx: Double, dz: Double) = (ApproxMath.atan2(dz, dx) * 180.0 / PI_FLOAT).toFloat() - 90.0f

        /** Statement 38: the angle of a hanging sign's `rotation` or a wall hanging sign's `facing`, null for other blocks. */
        fun signAngle(path: String, rotation: Int?, facing: Directions?): Float? = when {
            path.endsWith("_wall_hanging_sign") -> when (facing) {
                Directions.SOUTH -> 0.0f
                Directions.WEST -> 90.0f
                Directions.NORTH -> 180.0f
                Directions.EAST -> 270.0f
                else -> null
            }

            path.endsWith("_hanging_sign") -> rotation?.let { it * 22.5f }?.let { if (it >= 180.0f) it - 360.0f else it }
            else -> null
        }

        /** Statement 38: whether [player] faces the front of a sign at [sign]. */
        fun facesFront(player: Float, sign: Float): Boolean {
            var difference = (player - sign) % 360.0f
            if (difference >= 180.0f) difference -= 360.0f
            if (difference < -180.0f) difference += 360.0f
            return abs(difference) <= 90.0f
        }

        /** Statement 41: the slot hit at ([x], [y], [z]) from the block's minimum corner on [face] of a block facing [facing], null without one. */
        fun slot(facing: Directions, face: Directions, x: Double, y: Double, z: Double, rows: Int, columns: Int): Int? {
            if (face != facing) return null
            val u = when (facing) {
                Directions.NORTH -> 1.0 - x
                Directions.SOUTH -> x
                Directions.WEST -> z
                Directions.EAST -> 1.0 - z
                else -> return null
            }.toFloat()
            return section(u, columns) + columns * section(1.0f - y.toFloat(), rows)
        }

        private fun section(c: Float, n: Int) = floor((c * 16.0f) / (16.0f / n)).toInt().coerceIn(0, n - 1)

        /** Statement 25.1: whether a collision box overlaps the smoke post with positive volume. */
        fun overlapsPost(box: AABB) = box.min.x < POST_MAX && box.max.x > POST_MIN && box.min.z < POST_MAX && box.max.z > POST_MIN && box.min.y < 1.0 && box.max.y > 0.0

        fun isCandle(path: String) = path == "candle" || path.endsWith("_candle")
        fun isCandleCake(path: String) = path == "candle_cake" || path.endsWith("_candle_cake")

        /** Statement 17. */
        fun canEat(invulnerable: Boolean, food: Int) = invulnerable || food < 20

        /** Statement 17: food and saturation after one cake slice. */
        fun eaten(food: Int, saturation: Float): Pair<Int, Float> {
            val next = (food + NUTRITION).coerceIn(0, 20)
            return Pair(next, (saturation + SATURATION).coerceIn(0.0f, next.toFloat()))
        }
    }
}
