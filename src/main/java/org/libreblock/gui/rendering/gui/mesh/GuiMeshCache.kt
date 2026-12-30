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

package org.libreblock.gui.rendering.gui.mesh

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kutil.collections.primitive.floats.FloatList
import de.bixilon.kutil.collections.primitive.floats.HeapFloatList
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.mesh.consumer.CachedGuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.InputType
import org.libreblock.gui.rendering.system.base.buffer.vertex.PrimitiveTypes
import org.libreblock.gui.rendering.system.base.texture.dynamic.HeldTextures

class GuiMeshCache(
    val context: RenderContext,
    override var halfSize: Vec2f,
    estimate: Int = 12,
    override var data: FloatList = HeapFloatList(estimate * PrimitiveTypes.QUAD.vertices * GuiMeshBuilder.GUIMeshStruct.floats),
) : CachedGuiVertexConsumer {
    override val white = context.textures.whiteTexture.texture
    override val marked get() = context.packText != null
    override val held = HeldTextures()

    /** Set for drawing whose scissors round to framebuffer pixels */
    override var framebuffer: Vec2f? = null

    var revision = 0L
    var offset: Vec2f = Vec2f.EMPTY
    var options: GUIVertexOptions? = null

    /** The font revision the cached drawing was built with (RenderContext.fontRevision) */
    var fonts = -1

    /** The revision of the static textures the cached drawing was built with: a sprite that was still loading is left out of it */
    var textures = -1

    /** The input type the cached drawing was built with: it decides between hover and focus highlights */
    var input = InputType.NONE

    /** Whether the reload overlay covered the cached drawing: nothing is hovered below it */
    private var covered = false

    /** Whether the cached drawing changes every frame, see [GuiAnimation] */
    var animated = false

    /** Whether something every drawing depends on changed since [remember]. */
    fun outdated(gui: GUIRenderer, offset: Vec2f, options: GUIVertexOptions?): Boolean {
        if (fonts != context.fontRevision || textures != context.textures.static.revision) return true
        if (gui.resolutionUpdate || halfSize != gui.halfSize || this.offset != offset || this.options != options) return true
        return input != gui.widgetInput.inputType || covered != (gui.overlay != null)
    }

    /** Starts a new drawing: called before it, so that what changes during it counts for the next one. */
    fun remember(gui: GUIRenderer, offset: Vec2f, options: GUIVertexOptions?) {
        clear()
        fonts = context.fontRevision
        textures = context.textures.static.revision
        input = gui.widgetInput.inputType
        halfSize = gui.halfSize
        this.offset = offset
        this.options = options
        covered = gui.overlay != null
    }

    fun clear() {
        data.clear()
        held.clear()
        revision++
    }

    override fun ensureSize(primitives: Int) {
        data.ensureSize(primitives * PrimitiveTypes.QUAD.vertices * GuiMeshBuilder.GUIMeshStruct.floats)
    }
}
