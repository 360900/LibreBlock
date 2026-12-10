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

package org.libreblock.data.entities.block.container.storage

import org.libreblock.data.entities.block.BlockActionEntity
import org.libreblock.data.entities.block.container.ContainerBlockEntity
import org.libreblock.data.registries.blocks.state.BlockState
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.session.play.PlaySession

abstract class StorageBlockEntity(session: PlaySession, position: BlockPosition, state: BlockState, slots: Int) : ContainerBlockEntity(session, position, state, slots), BlockActionEntity {
    var viewing: Int = 0
        private set

    var target: Int = 0
        private set

    var openness: Float = 0.0f
        private set
    var previousOpenness: Float = 0.0f
        private set

    override fun setBlockActionData(type: Int, data: Int) = when (type) {
        1 -> applyOpenerCount(data and 0xFF)
        else -> Unit
    }

    protected open fun applyOpenerCount(count: Int) {
        target = if (count > 0) 1 else 0
        setViewing(count)
    }

    protected fun setViewing(viewing: Int) {
        if (this.viewing == viewing) return
        val previous = this.viewing
        this.viewing = viewing

        when {
            viewing == 0 -> onClose()
            previous == 0 -> onOpen()
            else -> onViewingChange(viewing)
        }
    }

    protected open fun onViewingChange(viewing: Int) = Unit

    protected open fun onOpen() = Unit

    protected open fun onClose() = Unit

    override fun tick() {
        previousOpenness = openness
        val targetValue = target.toFloat()
        openness = when {
            openness < targetValue -> (openness + 0.1f).coerceAtMost(1.0f)
            openness > targetValue -> (openness - 0.1f).coerceAtLeast(0.0f)
            else -> openness
        }
    }
}
