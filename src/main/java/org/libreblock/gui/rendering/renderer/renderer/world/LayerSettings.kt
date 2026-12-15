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

package org.libreblock.gui.rendering.renderer.renderer.world

import org.libreblock.gui.rendering.renderer.renderer.pipeline.world.PipelineElement
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.layer.RenderLayer

class LayerSettings {
    val elements: MutableList<PipelineElement> = mutableListOf()

    /** [skip] comes last, so a trailing lambda is the skip condition; pass [prepare] by name. */
    fun register(layer: RenderLayer, shader: Shader?, renderer: () -> Unit, prepare: (() -> Unit)? = null, skip: (() -> Boolean)? = null) {
        elements += PipelineElement(layer, shader, renderer, skip, prepare)
    }
}
