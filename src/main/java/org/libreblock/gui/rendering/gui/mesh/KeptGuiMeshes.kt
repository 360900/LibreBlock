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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.ints.IntList
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.util.mesh.Mesh
import org.libreblock.util.collections.floats.FloatListUtil
import org.libreblock.util.collections.floats.FloatListUtil.sameBits
import org.libreblock.util.collections.ints.IntListUtil

/** The meshes of quads that are listed again in every frame: only what differs from the frame before is uploaded. */
class KeptGuiMeshes(private val gui: GUIRenderer) {
    private val context = gui.context
    // made again after an unload: the title goes on with new assets
    private var data: FloatList? = null
    private var index: IntList? = null
    private val meshes = ArrayList<Kept>()
    private var next = 0

    /** Draws the quads of [build]; [setup] runs right before that. */
    fun draw(setup: () -> Unit, build: (GuiMeshBuilder) -> Unit) {
        val data = data ?: FloatListUtil.direct(512, false).also { this.data = it }
        val index = index ?: IntListUtil.direct(128, false).also { this.index = it }
        val builder = GuiMeshBuilder(context, gui.halfSize, data, index)
        build(builder)
        if (data.isEmpty) return
        val kept = meshes.getOrNull(next) ?: Kept().also { meshes += it }
        next++
        kept.update(builder, data)
        setup()
        kept.mesh?.draw()
    }

    /** Ends the frame: frees what was not drawn in it. */
    fun finish() {
        while (meshes.size > next) meshes.removeLast().unload()
        next = 0
    }

    fun unload() {
        next = 0
        finish()
        data?.free()
        data = null
        index?.free()
        index = null
    }

    /** What a mesh is built from besides its quads: text for the shader of a [pack] keeps the size of the GUI. */
    private data class State(val halfSize: Vec2f, val framebuffer: Vec2f, val fonts: Int, val pack: Any?)

    private inner class Kept {
        private val drawn = FloatListUtil.direct(512, false)
        private var state: State? = null
        var mesh: Mesh? = null
            private set

        fun update(builder: GuiMeshBuilder, data: FloatList) {
            val state = State(builder.halfSize, builder.framebuffer, context.fontRevision, context.packText)
            if (mesh != null && this.state == state && drawn.sameBits(data)) return
            this.state = state
            drawn.clear()
            drawn.add(data)
            mesh?.unload()
            mesh = null
            builder.fixIndex()
            mesh = builder.bake().apply { load() }
        }

        fun unload() {
            mesh?.unload()
            mesh = null
            drawn.free()
        }
    }
}
