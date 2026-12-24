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

package org.libreblock.data.entities.block

import de.bixilon.kutil.json.JsonObject
import de.bixilon.kutil.json.MutableJsonObject
import org.libreblock.data.Tickable
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.registries.blocks.entites.BlockEntityType
import org.libreblock.data.predicates.BlockEntitySave
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.chunk.entities.BlockEntityRenderer
import org.libreblock.protocol.network.session.play.PlaySession
import java.util.concurrent.atomic.AtomicLong

abstract class BlockEntity(
    val session: PlaySession,
    val position: BlockPosition,
    state: BlockState,
) : Tickable {
    /** Grows with every block entity created; the ticks of a level run in this order. */
    val order = CREATED.getAndIncrement()
    var state = state
        private set
    lateinit var type: BlockEntityType<*>
    val typed get() = this::type.isInitialized
    fun typeOrNull(): BlockEntityType<*>? = if (typed) type else null
    var components: ItemComponents = ItemComponents.EMPTY
        protected set

    fun replaceComponents(value: ItemComponents) {
        components = value
    }

    fun toNbt(): Map<String, Any> = BlockEntitySave.save(session, this)
    open fun toNbt(nbt: MutableJsonObject) = Unit

    /** Starts from creation defaults, then applies [nbt] (block/entities, Loading). */
    open fun load(nbt: JsonObject) {
        components = BlockEntityNbt.run { nbt.blockEntityComponents(session) }
        read(nbt)
    }

    open fun updateNBT(nbt: JsonObject) = load(nbt)

    protected open fun read(nbt: JsonObject) = Unit

    open fun update(state: BlockState) {
        this.state = state
    }

    open fun accepts(state: BlockState): Boolean = !typed || BlockEntityTypes.typeOf(state.block.identifier)?.identifier == type.identifier

    open fun onRemoved() = Unit

    /** Called after the entity is created and has a level and type. */
    open fun onAddedToLevel() = Unit

    open fun createRenderer(context: RenderContext): BlockEntityRenderer? = null

    override fun tick() = Unit

    private companion object {
        val CREATED = AtomicLong()
    }
}
