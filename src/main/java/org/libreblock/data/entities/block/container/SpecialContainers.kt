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

package org.libreblock.data.entities.block.container

import de.bixilon.kutil.json.JsonObject
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.block.BlockEntityFactory
import org.libreblock.data.entities.block.BlockEntityNbt.float
import org.libreblock.data.entities.block.BlockEntityNbt.int
import org.libreblock.data.entities.block.BlockEntityNbt.intArray
import org.libreblock.data.entities.block.BlockEntityNbt.itemStack
import org.libreblock.data.entities.block.BlockEntityNbt.map
import org.libreblock.data.registries.blocks.properties.BlockProperties
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.item.behavior.ItemData
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.book.LecternBookRenderer
import org.libreblock.protocol.network.session.play.PlaySession

open class FurnaceBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : ContainerBlockEntity(session, position, state, 3) {
    override val lootCapable get() = false
    var cookingTimeSpent = 0
    var cookingTotalTime = 0
    var litTimeRemaining = 0
    var litTotalTime = 0
    var speedMultiplier = 1.0f
    val recipesUsed: MutableMap<String, Int> = mutableMapOf()

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        cookingTimeSpent = nbt.int("cooking_time_spent", 0)
        cookingTotalTime = nbt.int("cooking_total_time", 0)
        litTimeRemaining = nbt.int("lit_time_remaining", 0)
        litTotalTime = nbt.int("lit_total_time", 0)
        speedMultiplier = nbt.float("speed_multiplier", 1.0f)
        recipesUsed.clear()
        nbt.map("RecipesUsed")?.forEach { (key, value) -> (value as? Number)?.let { recipesUsed[key] = it.toInt() } }
    }

    companion object : BlockEntityFactory<FurnaceBlockEntity> {
        override val identifier = minecraft("furnace")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = FurnaceBlockEntity(session, position, state)
    }
}

class SmokerBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : FurnaceBlockEntity(session, position, state) {
    companion object : BlockEntityFactory<SmokerBlockEntity> {
        override val identifier = minecraft("smoker")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = SmokerBlockEntity(session, position, state)
    }
}

class BlastFurnaceBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : FurnaceBlockEntity(session, position, state) {
    companion object : BlockEntityFactory<BlastFurnaceBlockEntity> {
        override val identifier = minecraft("blast_furnace")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BlastFurnaceBlockEntity(session, position, state)
    }
}

class BrewingStandBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : ContainerBlockEntity(session, position, state, 5) {
    override val lootCapable get() = false
    var brewTime = 0
    var totalBrewTime = 0
    var fuel = 0
    var totalFuel = 0
    var speedMultiplier = 1.0f

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        brewTime = nbt.int("BrewTime", 0)
        totalBrewTime = nbt.int("total_brew_time", 400)
        fuel = nbt.int("Fuel", 0)
        totalFuel = nbt.int("total_fuel", 20)
        speedMultiplier = nbt.float("speed_multiplier", 1.0f)
    }

    companion object : BlockEntityFactory<BrewingStandBlockEntity> {
        override val identifier = minecraft("brewing_stand")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = BrewingStandBlockEntity(session, position, state)
    }
}

class HopperBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : ContainerBlockEntity(session, position, state, 5) {
    var transferCooldown = -1

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        transferCooldown = nbt.int("TransferCooldown", -1)
    }

    companion object : BlockEntityFactory<HopperBlockEntity> {
        override val identifier = minecraft("hopper")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = HopperBlockEntity(session, position, state)
    }
}

class CrafterBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : ContainerBlockEntity(session, position, state, 9) {
    var craftingTicksRemaining = 0
    var triggered = 0
    val disabledSlots: MutableSet<Int> = mutableSetOf()

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        craftingTicksRemaining = nbt.int("crafting_ticks_remaining", 0)
        triggered = nbt.int("triggered", 0)
        disabledSlots.clear()
        val data = nbt.intArray("disabled_slots") ?: return
        for (slot in data) if (slot in 0..8 && items[slot] == null) disabledSlots += slot
    }

    companion object : BlockEntityFactory<CrafterBlockEntity> {
        override val identifier = minecraft("crafter")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = CrafterBlockEntity(session, position, state)
    }
}

class ChiseledBookshelfBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : ContainerBlockEntity(session, position, state, 6) {
    override val lootCapable get() = false
    var lastInteractedSlot = -1

    override fun read(nbt: JsonObject) {
        super.read(nbt)
        lastInteractedSlot = nbt.int("last_interacted_slot", -1)
    }

    companion object : BlockEntityFactory<ChiseledBookshelfBlockEntity> {
        override val identifier = minecraft("chiseled_bookshelf")
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = ChiseledBookshelfBlockEntity(session, position, state)
    }
}

class LecternBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState) : ContainerBlockEntity(session, position, state, 1) {
    override val lootCapable get() = false
    var book: ItemStack? = null
    var page = 0

    override fun createRenderer(context: RenderContext): BlockEntityRenderer? {
        if (state.getOrNull(BlockProperties.LECTERN_BOOK) != true) return null
        return LecternBookRenderer(this, context)
    }

    override fun read(nbt: JsonObject) {
        book = null
        lock = null
        customName = null
        lootTable = null
        lootTableSeed = 0
        items[0] = null
        book = itemStack(session, nbt["Book"])
        page = nbt.int("Page", 0).coerceIn(0, maxOf(pages - 1, 0))
    }

    private fun content(type: String) = book?.let { ItemData[it, type] as? Map<*, *> }

    /** The book's written pages, else its writable pages, else 0. */
    val pages: Int get() = ((content(WRITTEN) ?: content(WRITABLE))?.get("pages") as? List<*>)?.size ?: 0
    val readable: Boolean get() = content(WRITABLE) != null || content(WRITTEN) != null

    companion object : BlockEntityFactory<LecternBlockEntity> {
        override val identifier = minecraft("lectern")
        private const val WRITABLE = "minecraft:writable_book_content"
        private const val WRITTEN = "minecraft:written_book_content"
        override fun build(session: PlaySession, position: BlockPosition, state: BlockState) = LecternBlockEntity(session, position, state)
    }
}
