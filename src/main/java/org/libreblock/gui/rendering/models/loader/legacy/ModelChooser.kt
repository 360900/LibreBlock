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

package org.libreblock.gui.rendering.models.loader.legacy

import org.libreblock.data.registries.blocks.types.properties.StatedBlock
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.models.block.state.DirectBlockModel
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

interface ModelChooser : StatedBlock {

    fun bakeModel(context: RenderContext, model: DirectBlockModel) {
        fallback(model, this, context)
    }

    companion object {

        fun fallback(model: DirectBlockModel, block: StatedBlock, context: RenderContext? = null) {
            var failed = false
            for (state in block.states) {
                val apply = model.choose(state.properties)
                if (apply == null) {
                    Log.log(LogMessageType.LOADING, LogLevels.WARN) { "No block state model for $state" }
                    state.model = context?.models?.block?.missing
                    continue
                }
                state.model = try {
                    apply.bake()
                } catch (error: IllegalArgumentException) {
                    if (!failed) Log.log(LogMessageType.LOADING, LogLevels.WARN) { "Can not bake block state model for $state: $error" }
                    failed = true
                    context?.models?.block?.missing
                }
            }
        }
    }
}
