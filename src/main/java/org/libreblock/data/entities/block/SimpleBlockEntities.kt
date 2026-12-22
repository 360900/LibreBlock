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
import de.bixilon.kutil.json.JsonUtil.toJsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.predicates.AdventurePredicates
import org.libreblock.data.direction.Directions
import org.libreblock.data.entities.block.BlockEntityNbt.boolean
import org.libreblock.data.entities.block.BlockEntityNbt.byte
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.itemStack
import org.libreblock.data.entities.block.BlockEntityNbt.itemTemplate
import org.libreblock.data.entities.block.BlockEntityNbt.list
import org.libreblock.data.entities.block.BlockEntityNbt.long
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.entities.block.BlockEntityNbt.stringOrNull
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.pot.DecoratedPotBlockEntityRenderer
import org.libreblock.gui.rendering.textures.atlas.MissingTexture
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.abs

class BrushableBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    var hitDirection: Directions? = null
    var item: ItemStack? = null
    var lootTable: String? = null
    var lootTableSeed = 0L

    override fun read(nbt: JsonObject) {
        hitDirection = if (nbt["hit_direction"] is Number) Directions[abs(nbt.byte("hit_direction", 0) % 6)] else null
        val table = nbt.stringOrNull("LootTable")?.let { AdventurePredicates.normalizeIdentifier(it) }
        lootTable = table
        lootTableSeed = nbt.long("LootTableSeed", 0)
        item = if (table != null) null else itemStack(session, nbt["item"])
    }

    fun dusted(): Int = state.getOrNull(BlockProperties.DUSTED) ?: 0

    fun anchor(): Triple<Double, Double, Double>? {
        val direction = hitDirection ?: return null
        if (item == null || dusted() <= 0) return null
        val o = dusted() / 10.0 * 0.75
        var x = 0.5
        var y = 0.0
        var z = 0.5
        when (direction) {
            Directions.EAST -> x = 0.73 + o
            Directions.WEST -> x = 0.25 - o
            Directions.UP -> y = 0.25 + o
            Directions.DOWN -> y = -0.23 - o
            Directions.NORTH -> z = 0.25 - o
            Directions.SOUTH -> z = 0.73 + o
        }
        y += 0.5
        return Triple(x, y, z)
    }

    companion object : BlockEntityFactory<BrushableBlockEntity> {
        override val identifier = minecraft("brushable_block")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BrushableBlockEntity(session, position, state)
    }
}

class DecoratedPotBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state), BlockActionEntity {
    enum class Wobble { POSITIVE, NEGATIVE }

    val sherds: MutableMap<String, String> = mutableMapOf()
    private val patterns: MutableMap<String, String> = mutableMapOf()
    var item: ItemStack? = null
    var lootTable: String? = null
    var lootTableSeed = 0L
    var wobbleStart = 0L
    var wobble: Wobble? = null

    override fun setBlockActionData(type: Int, data: Int) {
        if (type != 1 || data > 1) return
        wobbleStart = session.world.time.age
        wobble = if (data == 0) Wobble.POSITIVE else Wobble.NEGATIVE
    }

    fun setTemplate(key: String, template: ItemStack) {
        sherds[key] = template.item.identifier.toString()
        pattern(session.registries, template)?.let { patterns[key] = it } ?: patterns.remove(key)
    }

    override fun read(nbt: JsonObject) {
        sherds.clear()
        patterns.clear()
        val sherds = nbt.map("sherds")
        if (sherds != null) {
            for (key in listOf("back", "left", "right", "front")) {
                val value = sherds[key] ?: continue
                val template = itemTemplate(session, value) ?: continue
                setTemplate(key, template)
            }
        }
        val table = nbt.stringOrNull("LootTable")?.let { AdventurePredicates.normalizeIdentifier(it) }
        lootTable = table
        lootTableSeed = nbt.long("LootTableSeed", 0)
        item = if (table != null) null else itemStack(session, nbt["item"])
    }

    override fun createRenderer(context: RenderContext): BlockEntityRenderer = DecoratedPotBlockEntityRenderer(this, context)

    /** The asset id of the pattern on side [key] as [pattern] gives it, null when blank. */
    fun side(key: String): String? = patterns[key]

    fun wobbleTransform(gameTime: Long, partial: Float): WobbleTransform? {
        val wobble = wobble ?: return null
        val duration = if (wobble == Wobble.POSITIVE) 7.0f else 10.0f
        val g = ((gameTime - wobbleStart).toFloat() + partial) / duration
        if (g < 0.0f || g > 1.0f) return null
        return if (wobble == Wobble.POSITIVE) {
            val theta = g * (2.0 * PI).toFloat()
            val x = 1.5f * (SineTable.cos(theta.toDouble()) + 0.5f) * SineTable.sin((theta / 2.0f).toDouble()) * 0.015625f
            val z = SineTable.sin(theta.toDouble()) * 0.015625f
            WobbleTransform(x, 0.0f, z)
        } else {
            val y = SineTable.sin((g * 3.0f * PI.toFloat()).toDouble()) * 0.125f * (1.0f - g)
            WobbleTransform(0.0f, y, 0.0f)
        }
    }

    data class WobbleTransform(val x: Float, val y: Float, val z: Float)

    companion object : BlockEntityFactory<DecoratedPotBlockEntity> {
        override val identifier = minecraft("decorated_pot")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = DecoratedPotBlockEntity(session, position, state)

        /** The asset id of the pattern [sherd] shows: the missing texture for a pattern without data, null for the blank side. */
        fun pattern(registries: Registries, sherd: ItemStack): String? {
            if (ItemData[sherd, SyncedData.PROVIDES_POT_PATTERN] == null) return null
            return SyncedData.potPatternAsset(registries, sherd) ?: MissingTexture.ID.toString()
        }
    }
}

class ShelfBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : BlockEntity(session, position, state) {
    val items: Array<ItemStack?> = arrayOfNulls(3)
    var alignToBottom = false

    override fun read(nbt: JsonObject) {
        for (index in items.indices) items[index] = null
        val data = nbt.list("Items")
        if (data != null) for (value in data) {
            val entry = value?.toJsonObject() ?: continue
            val slot = entry.int("Slot", 0)
            if (slot !in 0..2) continue
            itemStack(session, entry)?.let { items[slot] = it }
        }
        alignToBottom = nbt.boolean("align_items_to_bottom", false)
    }

    fun seed(slot: Int): Int {
        val raw = position.raw
        val high = (raw ushr 32).toInt()
        val low = raw.toInt()
        return (high xor low) + slot
    }

    fun ownerRotation(): Float {
        val facing = state.getOrNull(org.libreblock.data.registries.blocks.properties.BlockProperties.FACING_HORIZONTAL) ?: org.libreblock.data.direction.Directions.NORTH
        return when (facing.inverted) {
            org.libreblock.data.direction.Directions.SOUTH -> 0.0f
            org.libreblock.data.direction.Directions.WEST -> 90.0f
            org.libreblock.data.direction.Directions.NORTH -> 180.0f
            org.libreblock.data.direction.Directions.EAST -> 270.0f
            else -> 0.0f
        }
    }

    companion object : BlockEntityFactory<ShelfBlockEntity> {
        override val identifier = minecraft("shelf")

        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = ShelfBlockEntity(session, position, state)
    }
}
