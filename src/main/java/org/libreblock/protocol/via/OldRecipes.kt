/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.via

import com.viaversion.nbt.tag.CompoundTag
import com.viaversion.viaversion.api.minecraft.item.DataItem
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.protocols.v1_12_2to1_13.Protocol1_12_2To1_13
import com.viaversion.viaversion.protocols.v1_12_2to1_13.data.RecipeData
import com.viaversion.viaversion.protocols.v1_13to1_13_1.Protocol1_13To1_13_1
import org.libreblock.data.container.menu.ItemRules
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.world.map.MapPinTypes
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.concurrent.ConcurrentHashMap
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/**
 * What a crafting grid makes on servers before 1.12, which leave that to the client, and on 1.12, whose client only looks for what stays in the grid: the recipes the translation has for the recipe book of 1.12, as far as the server knows them, the [FORMER] ones and the [OldSpecialRecipes].
 * Every recipe was tried on 1.8.9, 1.9, 1.9.2, 1.9.4, 1.10.2, 1.11, 1.11.2 and 1.12.2, with every kind of each ingredient, mixed and worn.
 */
object OldRecipes {
    private val releases = ConcurrentHashMap<Int, Release>()

    /** The [rules] in the order this release tries them; [plain] are the numeric ids whose damage does not count when stacks are added. */
    private class Release(val rules: List<Rule>, val plain: Set<Int>, val translation: ItemTranslation)

    /** What a grid makes, and which cell stays as it is, or -1. */
    class Match(val kept: Int, private val make: () -> ItemStack?) {
        fun result() = make()
    }

    private class Grid(val session: PlaySession, val translation: ItemTranslation, val cells: List<ItemStack?>) {
        val size = if (cells.size == 4) 2 else 3
        val filled = cells.count { it != null }
        val server = cells.map { stack -> stack?.let { translation.toServer(it, session) } }
        val inputs = IntArray(cells.size) { index -> cells[index]?.let { translation.input(it, server[index]!!, session) } ?: EMPTY }
        val special = OldSpecialRecipes.Grid(server, ItemData.maxDamage(cells.firstNotNullOf { it })) { scale(session, it, translation.version) }
        val recipes = OldSpecialRecipes(translation.version) { name ->
            val potion = runCatching { ResourceLocation.of(name) }.getOrNull()
            potion != null && OlderContent.hasPotion(session.connection.serverProtocol, potion, session.registries)
        }
    }

    private interface Rule {
        /** Before 1.12 shaped recipes come before shapeless ones and then the larger ones first, the special ones go by size alone. Since 1.12 the special ones come first. */
        fun rank(version: ProtocolVersion): Int
        fun match(grid: Grid): Match?
    }

    private class Special(val recipe: OldSpecialRecipes.Recipe) : Rule {
        override fun rank(version: ProtocolVersion) = when {
            !version.olderThan(ProtocolVersion.v1_12) -> -1
            recipe.shaped -> -2 * recipe.size
            else -> 1 - 2 * recipe.size
        }

        override fun match(grid: Grid): Match? {
            val made = recipe.make(grid.recipes, grid.special) ?: return null
            return Match(recipe.kept(grid.special)) { grid.translation.arrive(made, grid.session) }
        }
    }

    /** What a recipe has to name to take [stack]: a worn item no ordinary one does, also when it can not break, nor any with a damage its kind does not have. Some take such blocks, see [odd]. */
    private fun ItemTranslation.input(stack: ItemStack, item: ViaItem, session: PlaySession): Int {
        if ((ItemData.damage(stack) ?: 0) > 0) return NEVER
        val id = session.registries.item.getId(stack.item)
        if (CUSTOM_DATA !in stack.components.added) return id // no note of the translation
        val plain = toServer(ItemStack(stack.item), session)
        return when {
            item.identifier() == plain.identifier() && item.data() == plain.data() -> id
            item.identifier() < FIRST_ITEM -> odd(id)
            else -> NEVER
        }
    }

    private val PLANKS = List(6) { DataItem(5, 1, it.toShort(), null) }
    private val WOOL = List(16) { DataItem(35, 1, it.toShort(), null) }
    private val NOTHING = emptyList<ViaItem>()

    /** What these servers do not make of a block with a damage its kind does not have. */
    private val STRICT = listOf("_stained_glass", "_terracotta", ":chiseled_red_sandstone")

    /** A recipe with the ids of servers before [until]. */
    private class Former(val until: ProtocolVersion, val width: Int, val height: Int, val inputs: List<List<ViaItem>>, val result: ViaItem)

    /** What these servers make that is not on the later list: a bed of any wool and planks, a boat of any planks, a trapped chest only side by side, white wool dyed white and the enchanted golden apple. */
    private val FORMER = listOf(
        Former(ProtocolVersion.v1_12, 3, 2, List(3) { WOOL } + List(3) { PLANKS }, DataItem(355, 1, 0, null)),
        Former(ProtocolVersion.v1_12, 0, 0, listOf(listOf(DataItem(351, 1, 15, null)), WOOL.take(1)), WOOL[0]),
        Former(ProtocolVersion.v1_9, 3, 2, listOf(PLANKS, NOTHING) + List(4) { PLANKS }, DataItem(333, 1, 0, null)),
        Former(ProtocolVersion.v1_9, 2, 1, listOf(54, 131).map { listOf(DataItem(it, 1, 0, null)) }, DataItem(146, 1, 0, null)),
        Former(ProtocolVersion.v1_9, 3, 3, List(9) { listOf(DataItem(if (it == 4) 260 else 41, 1, 0, null)) }, DataItem(322, 1, 1, null)),
    )

    /** The items are this client's ids; [result] is as the server's own would arrive, notes of the translation included. */
    private class Recipe(val width: Int, val height: Int, val inputs: List<IntArray>, val result: ByteArray) : Rule {
        override fun rank(version: ProtocolVersion) = when {
            !version.olderThan(ProtocolVersion.v1_12) -> 0
            width == 0 -> SHAPELESS - inputs.size
            else -> -2 * width * height
        }

        override fun match(grid: Grid) = if (NEVER !in grid.inputs && matches(grid.inputs, grid.size, grid.filled)) Match(-1) { ItemTranslation.read(grid.session, result) } else null

        private fun matches(grid: IntArray, size: Int, filled: Int): Boolean {
            if (width == 0) return shapeless(grid, filled)
            for (y in 0..size - height) for (x in 0..size - width) if (shaped(grid, size, x, y, false) || shaped(grid, size, x, y, true)) return true
            return false
        }

        private fun shaped(grid: IntArray, size: Int, x: Int, y: Int, mirrored: Boolean): Boolean {
            for ((index, item) in grid.withIndex()) {
                val column = index % size - x
                val row = index / size - y
                val inside = column in 0 until width && row in 0 until height
                val input = if (inside) inputs[row * width + if (mirrored) width - 1 - column else column] else NONE
                if (if (input.isEmpty()) item != EMPTY else item !in input) return false
            }
            return true
        }

        private fun shapeless(grid: IntArray, filled: Int): Boolean {
            if (filled != inputs.size) return false
            val left = inputs.toMutableList()
            for (item in grid) {
                if (item == EMPTY) continue
                val index = left.indexOfFirst { item in it }
                if (index < 0) return false
                left.removeAt(index)
            }
            return true
        }
    }

    fun prepare(protocol: Int) {
        if (ViaTranslation.older(protocol, ProtocolVersion.v1_13)) releases.computeIfAbsent(protocol, ::load)
    }

    private fun load(protocol: Int): Release {
        val translation = ItemTranslation.of(protocol)
        val path = translation.path
        val old = path.indexOfFirst { it is Protocol1_12_2To1_13 }
        val ids = HashMap<Int, Int>()

        /** An item of 1.13 on the server. */
        fun onServer(item: ViaItem) = translation.toServer(item.copy(), path.drop(old))

        /** An item of 1.13 after it was on the server. */
        fun fromServer(item: ViaItem) = translation.toClient(onServer(item), path.drop(old))

        val names = Protocol1_13To1_13_1.MAPPINGS.fullItemMappings!!
        val kinds = List(names.size()) { onServer(DataItem(it, 1, null)) }.groupBy({ it.identifier() }, { it.data() }).mapValues { it.value.toSet() }

        /** The ids of [choices], by [id]; with all kinds of a block also those with an odd damage before 1.12, if it is no [strict] recipe. */
        fun inputs(choices: List<ViaItem>, strict: Boolean, server: (ViaItem) -> ViaItem, id: (ViaItem) -> Int): IntArray {
            val all = choices.map(id)
            if (strict || !translation.version.olderThan(ProtocolVersion.v1_12)) return all.toIntArray()
            val named = choices.map(server).groupBy({ it.identifier() }, { it.data() })
            val blocks = named.keys.filter { it < FIRST_ITEM && named[it]!!.containsAll(kinds[it].orEmpty()) }
            return (all + choices.filter { server(it).identifier() in blocks }.map { odd(id(it)) }).toIntArray()
        }

        val recipes = ArrayList<Recipe>()
        for (recipe in RecipeData.recipes.values) {
            val ingredients = recipe.ingredients() ?: continue
            val name = names.identifier(recipe.result().identifier())!!
            if (name.endsWith(":trapped_chest") && translation.version.olderThan(ProtocolVersion.v1_9)) continue
            val made = made(recipe.result(), ::fromServer) ?: continue
            val result = translation.toClient(made, path.take(old))
            if (!ViaTranslation.hasItem(protocol, result.identifier())) continue
            fun input(item: ViaItem) = ids.getOrPut(item.identifier()) { translation.toClient(item, path.take(old)).identifier() }
            val strict = recipe.width() == 0 || STRICT.any(name::endsWith)
            recipes += Recipe(recipe.width(), recipe.height(), ingredients.map { inputs(it.asList(), strict, ::onServer, ::input) }, translation.write(result))
        }
        for (former in FORMER) {
            if (!translation.version.olderThan(former.until)) continue
            val ingredients = former.inputs.map { choices -> inputs(choices, former.width == 0, { it }) { translation.toClient(it).identifier() } }
            recipes += Recipe(former.width, former.height, ingredients, translation.write(translation.toClient(former.result)))
        }
        val rules = (recipes + OldSpecialRecipes.ALL.map(::Special)).sortedBy { it.rank(translation.version) }
        return Release(rules, kinds.filterValues { it.size == 1 }.keys - counted(translation.version), translation)
    }

    /** What the server makes by the recipe for [item], null when it does not have it: an item it knows comes [back] as itself. The last of these servers have one shulker box, which a later one of several names stands for. */
    private fun made(item: DataItem, back: (ViaItem) -> ViaItem): ViaItem? {
        back(item).takeIf { it.identifier() == item.identifier() }?.let { return it }
        val names = Protocol1_13To1_13_1.MAPPINGS.fullItemMappings!!
        if (!names.identifier(item.identifier())!!.endsWith("shulker_box")) return null
        val box = names.id("minecraft:shulker_box")
        return back(DataItem(box, item.amount().toByte(), null)).takeIf { it.identifier() == box }
    }

    /** The recipe of the server of [session] for [grid], a square; null when it has none. */
    fun match(session: PlaySession, grid: List<ItemStack?>): Match? {
        val release = releases[session.connection.serverProtocol] ?: return null
        if (grid.all { it == null }) return null
        session.connection.translation?.let(release.translation::learn)
        val cells = Grid(session, release.translation, grid)
        return release.rules.firstNotNullOfOrNull { it.match(cells) }
    }

    /** Whether [a] goes onto [b] where stacks are added: the same but for the damage, which counts only for an item that has kinds. */
    fun joins(session: PlaySession, a: ItemStack, b: ItemStack): Boolean {
        if (ItemRules.same(a, b)) return true
        if (a.item != b.item || CUSTOM_DATA !in a.components.added && CUSTOM_DATA !in b.components.added) return false // no damage its kind does not have
        val release = releases[session.connection.serverProtocol] ?: return false
        val (x, y) = listOf(a, b).map { release.translation.toServer(it, session) }
        return x.identifier() == y.identifier() && x.identifier() in release.plain && x.tag() == y.tag()
    }

    /** The scale of map [id] if it can be enlarged as far as this client knows; since 1.11 one that shows a mansion or monument can not. */
    private fun scale(session: PlaySession, id: Int, version: ProtocolVersion): Int? {
        val map = session.world.maps[id] ?: return null
        if (!version.olderThan(ProtocolVersion.v1_11) && map.decorations.any { it.type == MapPinTypes.MANSION || it.type == MapPinTypes.MONUMENT }) return null
        return map.scale.toInt()
    }

    /**
     * An enlarged map gets a new number when it is taken, [stack] is anything that is. The client does not learn which, so it calls it 0 and shows that map blank.
     * Since 1.9 the map is no longer marked as enlarged then.
     */
    fun numbered(session: PlaySession, stack: ItemStack): ItemStack {
        if (stack.item.identifier != FILLED_MAP) return stack
        val translation = ItemTranslation.of(session.connection.serverProtocol)
        val map = translation.toServer(stack, session)
        val mark = OldSpecialRecipes.enlarged(translation.version)
        val marked: CompoundTag = map.tag() ?: return stack
        if (!marked.contains(mark)) return stack
        val tag = marked.copy()
        session.world.maps[map.data().toInt()]?.let { session.world.maps.blank(0, minOf(it.scale + 1, OldSpecialRecipes.MAX_MAP_SCALE).toByte()) }
        if (!translation.version.olderThan(ProtocolVersion.v1_9)) tag.remove(mark)
        map.setData(0)
        map.setTag(tag)
        return translation.arrive(map, session) ?: stack
    }

    /** A [stack] that this client made itself, as the server's own would arrive: else the two do not go onto each other. */
    fun known(session: PlaySession, stack: ItemStack): ItemStack {
        val translation = ItemTranslation.of(session.connection.serverProtocol)
        return translation.arrive(translation.toServer(stack, session), session) ?: stack
    }

    /** Whether a shift-click goes on with [stack] after [moved]: the server's item has to be the same, since 1.12 with the same damage. */
    fun repeats(session: PlaySession, stack: ItemStack?, moved: ItemStack): Boolean {
        if (stack == null) return false
        if (ItemRules.same(stack, moved)) return true
        val translation = ItemTranslation.of(session.connection.serverProtocol)
        val (a, b) = listOf(stack, moved).map { translation.toServer(it, session) }
        return a.identifier() == b.identifier() && (translation.version.olderThan(ProtocolVersion.v1_12) || a.data() == b.data())
    }

    /**
     * What has one kind and is kept apart by its damage all the same: dandelion, slabs of red sandstone and purpur, map, before 1.11 the snow layer.
     * Measured for every item of 1.8.9, 1.9.4, 1.11.2 and 1.12.2, and for these on 1.10.2.
     */
    private fun counted(version: ProtocolVersion) = setOf(37, 182, 205, 358) + if (version.olderThan(ProtocolVersion.v1_11)) setOf(78) else emptySet()

    /** What stands for the block [id] with a damage its kind does not have. */
    private fun odd(id: Int) = -2 - id

    private const val EMPTY = -1
    private const val NEVER = Int.MIN_VALUE
    private const val FIRST_ITEM = 256
    private const val SHAPELESS = 100
    private val CUSTOM_DATA = minecraft("custom_data")
    private val FILLED_MAP = minecraft("filled_map")
    private val NONE = IntArray(0)
}
