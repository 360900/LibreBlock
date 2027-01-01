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
import com.viaversion.nbt.tag.IntArrayTag
import com.viaversion.nbt.tag.ListTag
import com.viaversion.viaversion.api.minecraft.item.DataItem
import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import com.viaversion.viaversion.api.minecraft.item.Item as ViaItem

/**
 * The crafting recipes of servers before 1.12 that no list has, because the result depends on more than the kinds of items: with the server's own items, ids and tags.
 * All of it was measured on 1.8.9, 1.9, 1.9.4, 1.10.2, 1.11 and 1.11.2, with 12000 random grids each.
 */
internal class OldSpecialRecipes(private val version: ProtocolVersion, private val potion: (String) -> Boolean) {
    private fun since(release: ProtocolVersion) = !version.olderThan(release)

    /** The 4 or 9 cells of a grid; [maxDamage] is the one of the first item, [mapScale] the scale of a map this client knows. */
    class Grid(val cells: List<ViaItem?>, val maxDamage: Int?, val mapScale: (Int) -> Int?) {
        val items = cells.filterNotNull()
        val dyes = items.filter { it.identifier() == DYE }
        val others = items - dyes.toSet()

        /** The one item among nothing but dyes. */
        val dyed = if (dyes.isEmpty()) null else others.singleOrNull()
    }

    /** One of [ALL]; before 1.12 the [size] decides which recipe comes first. The cell [kept] tells stays as it is. */
    class Recipe(val size: Int, val shaped: Boolean = false, private val kept: ((ViaItem) -> Boolean)? = null, private val make: OldSpecialRecipes.(Grid) -> ViaItem?) {
        fun make(recipes: OldSpecialRecipes, grid: Grid) = if (grid.items.size < 2) null else recipes.make(grid)
        fun kept(grid: Grid) = kept?.let { kept -> grid.cells.indexOfFirst { it != null && kept(it) } } ?: -1
    }

    private fun repaired(grid: Grid): ViaItem? {
        val max = grid.maxDamage ?: return null
        val (a, b) = grid.items.takeIf { it.size == 2 } ?: return null
        if (a.identifier() != b.identifier() || a.amount() != 1 || b.amount() != 1) return null
        return item(a.identifier(), damage = maxOf(0, a.data() + b.data() - max - max * 5 / 100))
    }

    private fun leather(grid: Grid) = grid.dyed?.takeIf { it.identifier() in LEATHER }?.with { tag ->
        val display = tag.child("display")
        display.putInt("color", mix(grid.dyes.map { LEATHER_COLORS[it.color] } + listOfNotNull(display.getNumberTag("color")?.asInt())))
    }

    private fun fireworks(grid: Grid): ViaItem? {
        val star = grid.dyed?.takeIf { it.identifier() == STAR } ?: return firework(grid.items, grid.dyes)
        return if (star.tag() == null) null else star.with { it.getCompoundTag("Explosion")?.put("FadeColors", fireworkColors(grid.dyes)) }
    }

    private fun banner(grid: Grid): ViaItem? {
        val banner = grid.dyed?.takeIf { it.identifier() == BANNER } ?: return emblem(grid.others, grid.dyes)
        val color = grid.dyes[0].color
        if (grid.cells.size != 9 || grid.dyes.any { it.color != color }) return null
        return pattern(banner, LAYOUTS[grid.cells.joinToString("") { if (it?.identifier() == DYE) "#" else "." }] ?: return null, color)
    }

    private fun shulkerBox(grid: Grid): ViaItem? {
        val box = grid.dyed?.takeIf { it.identifier() in SHULKER_BOXES } ?: return null
        return if (grid.dyes.size == 1 && since(ProtocolVersion.v1_11)) item(SHULKER_BOXES.last - grid.dyes[0].color, tag = box.tag()) else null
    }

    private fun firework(items: List<ViaItem>, dyes: List<ViaItem>): ViaItem? {
        val powder = items.count { it.identifier() == GUNPOWDER }
        val rest = items.filter { it.identifier() != GUNPOWDER && it.identifier() != DYE }
        if (powder == 1 && dyes.isNotEmpty()) return star(rest, dyes)
        val stars = rest.filter { it.identifier() == STAR }
        if (powder !in 1..3 || dyes.isNotEmpty() || rest.size != stars.size + 1 || rest.none { it.identifier() == PAPER }) return null
        val firework = CompoundTag().apply { putByte("Flight", powder.toByte()) }
        if (stars.isNotEmpty()) firework.put("Explosions", ListTag(CompoundTag::class.java).apply { for (star in stars) add(star.tag()?.getCompoundTag("Explosion")?.copy() ?: continue) })
        val tag = if (stars.isEmpty() && !since(ProtocolVersion.v1_11_1)) null else CompoundTag().apply { put("Fireworks", firework) }
        return item(ROCKET, if (since(ProtocolVersion.v1_10)) 3 else 1, tag = tag)
    }

    private fun star(extras: List<ViaItem>, dyes: List<ViaItem>): ViaItem? {
        val shapes = extras.filter { it.identifier() in STAR_SHAPES }
        if (shapes.size > 1 || extras.any { it.identifier() !in STAR_SHAPES && it.identifier() != GLOWSTONE && it.identifier() != DIAMOND }) return null
        val explosion = CompoundTag().apply {
            putByte("Type", (shapes.firstOrNull()?.let { STAR_SHAPES[it.identifier()] } ?: 0).toByte())
            put("Colors", fireworkColors(dyes))
            if (extras.any { it.identifier() == GLOWSTONE }) putByte("Flicker", 1)
            if (extras.any { it.identifier() == DIAMOND }) putByte("Trail", 1)
        }
        return item(STAR, tag = CompoundTag().apply { put("Explosion", explosion) })
    }

    private fun bannerCopy(grid: Grid): ViaItem? {
        val items = grid.items
        if (items.size != 2 || items.any { it.identifier() != BANNER } || base(items[0]) != base(items[1])) return null
        val original = items.singleOrNull { patterns(it) > 0 } ?: return null
        return item(BANNER, damage = original.data().toInt(), tag = original.tag())
    }

    /** The one [original] of a grid that has nothing else but [blank] items. */
    private fun original(grid: Grid, original: Int, blank: Int): ViaItem? {
        val found = grid.items.singleOrNull { it.identifier() == original } ?: return null
        return found.takeIf { grid.items.all { it === found || it.identifier() == blank } }
    }

    private fun bookCopy(grid: Grid): ViaItem? {
        val tag = original(grid, BOOK, WRITABLE_BOOK)?.tag() ?: return null
        val generation = tag.getInt("generation")
        return if (generation >= 2) null else item(BOOK, grid.items.size - 1, tag = tag.copy().apply { putInt("generation", generation + 1) })
    }

    private fun mapCopy(grid: Grid): ViaItem? {
        val original = original(grid, MAP, EMPTY_MAP) ?: return null
        val tag = original.tag()
        val name = tag?.getCompoundTag("display")?.getStringTag("Name")
        val kept = if (since(ProtocolVersion.v1_11)) tag else name?.let { CompoundTag().apply { child("display").put("Name", it.copy()) } }
        return item(MAP, grid.items.size, original.data().toInt(), kept)
    }

    /** A banner, an item that stands for a pattern and up to one dye. */
    private fun emblem(others: List<ViaItem>, dyes: List<ViaItem>): ViaItem? {
        val banner = others.singleOrNull { it.identifier() == BANNER } ?: return null
        val emblem = others.singleOrNull { it !== banner } ?: return null
        if (dyes.size > 1 || dyes.isEmpty() && since(ProtocolVersion.v1_11)) return null
        return pattern(banner, EMBLEMS[emblem.identifier() to emblem.data().toInt()] ?: return null, dyes.firstOrNull()?.color ?: 0)
    }

    private fun pattern(banner: ViaItem, name: String, color: Int): ViaItem? {
        if (patterns(banner) >= MAX_PATTERNS) return null
        return banner.with { tag ->
            val entity = tag.child(BLOCK_ENTITY)
            val patterns = entity.getListTag("Patterns", CompoundTag::class.java)?.takeIf { !it.isEmpty } ?: ListTag(CompoundTag::class.java).also { entity.put("Patterns", it) }
            patterns.add(CompoundTag().apply { putString("Pattern", name); putInt("Color", color) })
        }
    }

    private fun shield(grid: Grid): ViaItem? {
        val items = grid.items
        if (items.size != 2 || !since(ProtocolVersion.v1_9)) return null
        val shield = items.singleOrNull { it.identifier() == SHIELD } ?: return null
        val banner = items.singleOrNull { it.identifier() == BANNER } ?: return null
        if (shield.tag()?.contains(BLOCK_ENTITY) == true) return null
        val entity = (banner.tag()?.getCompoundTag(BLOCK_ENTITY)?.copy() ?: CompoundTag()).apply { putInt("Base", base(banner)) }
        val kept = if (since(ProtocolVersion.v1_11)) shield else banner
        return item(SHIELD, damage = if (kept === shield) shield.data().toInt() else 0, tag = (kept.tag()?.copy() ?: CompoundTag()).apply { put(BLOCK_ENTITY, entity) })
    }

    /** The [middle] of a grid with eight of [around] about it. */
    private fun surrounded(grid: Grid, middle: Int, around: Int): ViaItem? {
        if (grid.items.size != 9 || grid.cells.withIndex().any { (cell, item) -> item!!.identifier() != if (cell == 4) middle else around }) return null
        return grid.cells[4]
    }

    private fun mapEnlarged(grid: Grid): ViaItem? {
        val map = surrounded(grid, MAP, PAPER) ?: return null
        if ((grid.mapScale(map.data().toInt()) ?: return null) >= MAX_MAP_SCALE) return null
        return map.with { if (since(ProtocolVersion.v1_9)) it.putInt(enlarged(version), 1) else it.putByte(enlarged(version), 1) }
    }

    private fun tippedArrows(grid: Grid): ViaItem? {
        val middle = surrounded(grid, LINGERING_POTION, ARROW) ?: return null
        val name = middle.tag()?.getString("Potion")?.takeIf(potion) ?: if (since(ProtocolVersion.v1_11)) null else "minecraft:water"
        val effects = middle.tag()?.getListTag("CustomPotionEffects", CompoundTag::class.java)?.mapNotNull(::effect)?.takeIf { it.isNotEmpty() }
        val tag = CompoundTag()
        name?.let { tag.putString("Potion", if (':' in it) it else "minecraft:$it") }
        effects?.let { tag.put("CustomPotionEffects", ListTag(CompoundTag::class.java).apply { it.forEach(::add) }) }
        return item(TIPPED_ARROW, 8, tag = tag.takeIf { !it.isEmpty })
    }

    /** The server writes every effect it knows anew. */
    private fun effect(tag: CompoundTag): CompoundTag? {
        val id = tag.getByte("Id")
        if (id !in EFFECTS) return null
        return CompoundTag().apply {
            putByte("Id", id)
            putByte("Amplifier", tag.getByte("Amplifier"))
            putInt("Duration", tag.getInt("Duration"))
            putByte("Ambient", tag.getByte("Ambient"))
            putByte("ShowParticles", tag.getNumberTag("ShowParticles")?.asByte() ?: 1)
        }
    }

    private fun base(banner: ViaItem) = (if (since(ProtocolVersion.v1_11)) null else banner.tag()?.getCompoundTag(BLOCK_ENTITY)?.getNumberTag("Base")?.asInt()) ?: banner.color

    companion object {
        private const val DYE = 351
        private const val GUNPOWDER = 289
        private const val STAR = 402
        private const val ROCKET = 401
        private const val PAPER = 339
        private const val GLOWSTONE = 348
        private const val DIAMOND = 264
        private const val BANNER = 425
        private const val SHIELD = 442
        private const val BOOK = 387
        private const val WRITABLE_BOOK = 386
        private const val MAP = 358
        private const val EMPTY_MAP = 395
        private const val ARROW = 262
        private const val TIPPED_ARROW = 440
        private const val LINGERING_POTION = 441
        private val LEATHER = 298..301
        private val SHULKER_BOXES = 219..234

        private const val BLOCK_ENTITY = "BlockEntityTag"
        private const val MAX_PATTERNS = 6
        const val MAX_MAP_SCALE = 4
        private val EFFECTS = 1..27

        /** In the order of 1.12: leather, books, maps and larger ones, fireworks, repairs, arrows, banner copies and patterns, shields, shulker boxes. */
        val ALL = listOf(
            Recipe(10) { leather(it) },
            Recipe(9, kept = { it.identifier() == BOOK }) { bookCopy(it) },
            Recipe(9) { mapCopy(it) },
            Recipe(9, shaped = true) { mapEnlarged(it) },
            Recipe(10) { fireworks(it) },
            Recipe(4) { repaired(it) },
            Recipe(9) { tippedArrows(it) },
            Recipe(2, kept = { patterns(it) > 0 }) { bannerCopy(it) },
            Recipe(10) { banner(it) },
            Recipe(2) { shield(it) },
            Recipe(10) { shulkerBox(it) },
        )

        private fun patterns(banner: ViaItem) = banner.tag()?.getCompoundTag(BLOCK_ENTITY)?.getListTag("Patterns")?.size() ?: 0

        /** What marks a map that was enlarged but not taken yet. */
        fun enlarged(version: ProtocolVersion) = if (version.olderThan(ProtocolVersion.v1_9)) "map_is_scaling" else "map_scale_direction"

        /** By dye, as the leather gets them and as firework stars do. */
        private val LEATHER_COLORS = intArrayOf(0x191919, 0x993333, 0x667F33, 0x664C33, 0x334CB2, 0x7F3FB2, 0x4C7F99, 0x999999, 0x4C4C4C, 0xF27FA5, 0x7FCC19, 0xE5E533, 0x6699D8, 0xB24CD8, 0xD87F33, 0xFFFFFF)
        private val FIREWORK_COLORS = intArrayOf(0x1E1B1B, 0xB3312C, 0x3B511A, 0x51301A, 0x253192, 0x7B2FBE, 0x287697, 0xABABAB, 0x434343, 0xD88198, 0x41CD34, 0xDECF2A, 0x6689D3, 0xC354CD, 0xEB8844, 0xF0F0F0)

        /** Fire charge, gold nugget, any head and feather. */
        private val STAR_SHAPES = mapOf(385 to 1, 371 to 2, 397 to 3, 288 to 4)

        /** Creeper and wither skeleton head, oxeye daisy, enchanted golden apple, bricks and vines. */
        private val EMBLEMS = mapOf((397 to 4) to "cre", (397 to 1) to "sku", (38 to 8) to "flo", (322 to 1) to "moj", (45 to 0) to "bri", (106 to 0) to "cbo")

        /** The banner lies in any cell without dye. */
        private val LAYOUTS = mapOf(
        "..#......" to "tr", "....#...." to "mc", ".##..#..." to "rud", ".#.#.#..." to "tts",
        "...###..." to "ms", "......#.." to "bl", "..#.#.#.." to "dls", ".#..#..#." to "cs",
        "...#.#.#." to "bts", ".#.#.#.#." to "mr", ".#.###.#." to "sc", "...#..##." to "lud",
        "........#" to "br", "..#..#..#" to "rs", "....#.#.#" to "bt", ".#..#.#.#" to "gru",
        ".....#.##" to "rd", ".##.##.##" to "vhr", "......###" to "bs", "...######" to "hhb",
        "#........" to "tl", "#.#.#...." to "tt", "#.##.#..." to "ss", "#..#..#.." to "ls",
        "#.#.#..#." to "gra", "#...#...#" to "drs", "#.#.#.#.#" to "cr", "##.#....." to "ld",
        "##.##.##." to "vh", "###......" to "ts", "####.####" to "bo", "######..." to "hh",
        )

        private val ViaItem.color get() = data().toInt() and 0xF

        private fun fireworkColors(dyes: List<ViaItem>) = IntArrayTag(IntArray(dyes.size) { FIREWORK_COLORS[dyes[it].color] })

        /** The mean of [colors], as bright as they are on average. */
        private fun mix(colors: List<Int>): Int {
            val mean = SHIFTS.map { shift -> colors.sumOf { it shr shift and 0xFF } / colors.size }
            val brightness = colors.sumOf { color -> SHIFTS.maxOf { color shr it and 0xFF } }.toFloat() / colors.size
            return mean.fold(0) { mixed, part -> (mixed shl 8) + (part * brightness / mean.max()).toInt() }
        }

        private val SHIFTS = intArrayOf(16, 8, 0)

        private fun item(id: Int, count: Int = 1, damage: Int = 0, tag: CompoundTag? = null) = DataItem(id, count.toByte(), damage.toShort(), tag?.copy())

        /** One of this item with a changed copy of its tag. */
        private fun ViaItem.with(change: (CompoundTag) -> Unit) = item(identifier(), 1, data().toInt(), (tag()?.copy() ?: CompoundTag()).also(change))

        private fun CompoundTag.child(name: String): CompoundTag = getCompoundTag(name) ?: CompoundTag().also { put(name, it) }
    }
}
