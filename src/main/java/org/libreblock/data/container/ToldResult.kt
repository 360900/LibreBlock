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

package org.libreblock.data.container

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.protocol.via.ViaTranslation

/**
 * The result of a crafting grid on servers before 1.17, which do not correct what this client shows of it: the result the server told last is there only while the grid holds the same kinds of items as then.
 * What the server tells while the last click is unanswered may belong to an older grid, so it waits for that answer.
 */
class ToldResult(private val container: Container, val slot: Int, val inputs: IntRange) {
    private var cells: List<ItemStack?> = emptyList()
    private var stack: ItemStack? = null
    private var waiting: Told? = null
    private var unanswered: Int? = null
    private var ticks = 0

    val active get() = ViaTranslation.older(container.session.connection, ProtocolVersion.v1_17)

    fun clicked(number: Int) {
        unanswered = number
        ticks = 0
    }

    fun answered(number: Int) {
        if (number == unanswered) release()
    }

    /** The last resort against a server that never answers. */
    fun tick() {
        if (unanswered != null && ++ticks >= MAX_WAIT) release()
    }

    private fun release() {
        unanswered = null
        waiting?.let { accept(it.stack) }
    }

    /** No answer is to be expected any more, or it is of no use. */
    fun stopWaiting() {
        unanswered = null
        waiting = null
    }

    fun forget() {
        stopWaiting()
        accept(null)
    }

    fun tell(result: ItemStack?) {
        if (unanswered == null) accept(result) else waiting = Told(result)
    }

    fun accept(result: ItemStack?) {
        waiting = null
        stack = result
        cells = container.stacks(inputs)
        show()
    }

    /** The server changed a cell itself. It tells the result first, except before 1.12, where it does not tell it at all. */
    fun changeCell(change: () -> Unit) {
        val known = sameGrid && waiting == null && !ViaTranslation.older(container.session.connection, ProtocolVersion.v1_12)
        change()
        if (known) cells = container.stacks(inputs)
        show()
    }

    private val sameGrid get() = Container.sameKinds(cells, container.stacks(inputs))

    /** The server empties the grid of a closed menu without taking back the result. */
    fun show() {
        container.slots[slot].stack = if (sameGrid && cells.any { it != null }) stack else null
    }

    private class Told(val stack: ItemStack?)

    companion object {
        /** In ticks. */
        const val MAX_WAIT = 100
    }
}
