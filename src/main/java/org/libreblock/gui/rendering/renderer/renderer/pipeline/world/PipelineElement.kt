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

package org.libreblock.gui.rendering.renderer.renderer.pipeline.world

import de.bixilon.kutil.profiler.stack.StackedProfiler.Companion.invoke
import de.bixilon.kutil.reflection.ReflectionUtil.realName
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.shader.Shader
import org.libreblock.gui.rendering.system.base.layer.RenderLayer

class PipelineElement(
    val layer: RenderLayer,
    val shader: Shader?,
    val renderer: () -> Unit,
    val skip: (() -> Boolean)?,
    /** Runs before the solid world pass when improved transparency is on, even if this element has nothing to draw. */
    val prepare: (() -> Unit)? = null,
) : Comparable<PipelineElement> {
    private val name = renderer::class.java.realName

    fun skipped() = skip != null && skip.invoke()

    fun draw(context: RenderContext) {
        if (skipped()) return

        context.system.set(layer.settings)
        shader?.use()
        context.profiler(name) { renderer.invoke() }
    }

    override fun compareTo(other: PipelineElement): Int {
        return layer.priority.compareTo(other.layer.priority)
    }
}
