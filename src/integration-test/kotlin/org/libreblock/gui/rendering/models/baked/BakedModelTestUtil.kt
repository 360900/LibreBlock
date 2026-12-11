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

package org.libreblock.gui.rendering.models.baked

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import de.bixilon.kutil.stream.InputStreamUtil.readAll
import org.libreblock.LibreBlock
import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.assets.TestAssetsManager.box
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.RenderEnvironment
import org.libreblock.gui.rendering.Rendering
import org.libreblock.gui.rendering.models.block.element.face.ModelFace
import org.libreblock.gui.rendering.models.block.state.baked.BakedModel
import org.libreblock.gui.rendering.system.base.texture.TextureManager
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.loader.MemoryLoader
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.util.KUtil.toResourceLocation
import org.testng.Assert
import kotlin.math.abs

object BakedModelTestUtil {
    private val texture = LibreBlock::class.java.getResourceAsStream("/assets/libreblock/textures/debug.png")!!.readAll()
    private val session by lazy { createSession() }
    private val rendering by lazy {
        val rendering = Rendering(RenderEnvironment.from(session))
        rendering.context.textures::debugTexture.forceSet(Texture(MemoryLoader { RGBA8Buffer(Vec2i(0, 0)) }))
        return@lazy rendering
    }


    fun createTextureManager(vararg names: String): TextureManager {
        val assets = MemoryAssetsManager()
        for (name in names) {
            assets.push(name.toResourceLocation().texture(), texture)
        }
        session::assets.forceSet(assets.box())

        return rendering.context.textures
    }

    fun createFaces(rotation: Int = 0, texture: String = "#test"): Map<Directions, ModelFace> {
        val map: MutableMap<Directions, ModelFace> = mutableMapOf()

        for (direction in Directions) {
            map[direction] = ModelFace(texture, null, rotation = rotation)
        }

        return map
    }

    /** Corner of the expected arrays that is the quad's own corner 0 (the expected arrays start at the lowest corner of each face) */
    private val FIRST = intArrayOf(1, 0, 2, 1, 1, 2)

    /**
     * The expected arrays list the corners starting at a fixed corner of each direction; the baked quad starts at its own corner 0 (rendering/terrain rule 21).
     */
    fun BakedModel.assertFace(direction: Directions, vertices: FloatArray? = null, uv: FloatArray? = null, shade: Float? = null, texture: String? = null) {
        val faces = this.faces[direction.ordinal]
        if (faces.size != 1) throw IllegalArgumentException("Model has more/less than once face: ${faces.size}!")
        val face = faces.first()
        val shift = FIRST[direction.ordinal]

        vertices?.let { if (!matches(face.positions, it, 3, shift)) throw AssertionError("Vertices mismatch: expected ${it.contentToString()}, but got ${face.positions.contentToString()}") }
        uv?.let { if (!matches(face.uv.raw, it, 2, shift)) throw AssertionError("UV mismatch, expected ${it.contentToString()}, but got ${face.uv.raw.contentToString()}") }
        shade?.let { Assert.assertEquals(face.shade.shade, it, "Shade mismatch") }
        texture?.toResourceLocation()?.texture()?.let { Assert.assertEquals(face.texture, it, "Texture mismatch") }
    }

    private fun matches(actual: FloatArray, expected: FloatArray, components: Int, shift: Int): Boolean {
        if (actual.size != expected.size) return false
        for (i in actual.indices) {
            val other = (i + shift * components) % expected.size
            if (abs(actual[i] - expected[other]) > 0.01f) return false
        }
        return true
    }

}
