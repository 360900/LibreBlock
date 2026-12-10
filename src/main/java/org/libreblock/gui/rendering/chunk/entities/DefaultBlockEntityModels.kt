/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.chunk.entities

import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.AbstractLatch.Companion.child
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModelRegistry
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.DoubleChestRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.chest.SingleChestRenderer
import org.libreblock.gui.rendering.chunk.entities.renderer.storage.shulker.ShulkerBoxRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object DefaultBlockEntityModels {
    val MODELS = listOf(
        SingleChestRenderer.NormalChest, SingleChestRenderer.TrappedChest, SingleChestRenderer.EnderChest,

        DoubleChestRenderer.NormalChest, DoubleChestRenderer.TrappedChest,

        ShulkerBoxRenderer,
    )


    fun load(loader: ModelLoader, latch: AbstractLatch?) {
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loading block entity models..." }
        val innerLatch = latch.child(MODELS.size)

        for (register in MODELS) {
            register.register(loader); innerLatch.dec()
        }
        BlockEntityModelRegistry.register(loader)
    }
}
