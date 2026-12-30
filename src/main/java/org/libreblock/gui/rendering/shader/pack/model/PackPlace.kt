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

package org.libreblock.gui.rendering.shader.pack.model

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.glint.GlintTexture
import org.libreblock.gui.rendering.glint.ItemGlint
import org.libreblock.gui.rendering.shader.pack.PackAtlas
import org.libreblock.gui.rendering.shader.pack.PackSampled
import org.libreblock.gui.rendering.shader.pack.PackTexture
import org.libreblock.gui.rendering.system.base.texture.TextureSampler
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTexture
import org.libreblock.gui.rendering.system.base.texture.shader.TextureSurface
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.textures.atlas.AtlasSprite

/** Where the texels of a layer are in the [texture] the shaders of resource packs read: its atlas, or a texture of its own */
class PackPlace(val texture: PackSampled, private val u: Float, private val v: Float, private val width: Float, private val height: Float) {
    fun u(u: Float) = this.u + u * width
    fun v(v: Float) = this.v + v * height

    /** The texture matrix that moves the texture by [offset] in the coordinates of the layer */
    fun scroll(offset: Vec2f): Mat4f = MMat4f().apply {
        this[0, 3] = offset.x * width
        this[1, 3] = offset.y * height
    }.unsafe

    companion object {
        private val END = Vec2f(1.0f, 1.0f)

        fun of(texture: ShaderTexture): PackPlace {
            val texture = plain(texture)
            val end = texture.transformUV(END)
            val sprite = (texture as? Texture)?.sprite
            val atlas = (texture as? Texture)?.atlas
            if (sprite != null && atlas != null) return of(PackAtlas(atlas), sprite, end)
            val repeat = (texture as? Texture)?.sampler?.addressing == TextureSampler.Addressing.REPEAT
            return PackPlace(PackTexture(texture.shaderId, width = end.x, height = end.y, repeat = repeat), 0.0f, 0.0f, 1.0f / end.x, 1.0f / end.y)
        }

        /** [texture] in coordinates from 0 to 1 over all of it, whatever part of its layer it fills */
        fun whole(texture: Texture): PackPlace {
            val sprite = texture.sprite
            val atlas = texture.atlas
            if (sprite != null && atlas != null) return PackPlace(PackAtlas(atlas), sprite.u0, sprite.v0, sprite.u1 - sprite.u0, sprite.v1 - sprite.v0)
            val end = texture.transformUV(END)
            return PackPlace(PackTexture(texture.shaderId, width = end.x, height = end.y), 0.0f, 0.0f, 1.0f, 1.0f)
        }

        /** [texture] in coordinates of its own that go on beyond its edges */
        fun repeated(texture: Texture): PackPlace {
            val end = texture.transformUV(END)
            return PackPlace(PackTexture(texture.shaderId, width = end.x, height = end.y, repeat = true), 0.0f, 0.0f, 1.0f, 1.0f)
        }

        /** [texture] without what tells the client's own shaders how to draw it */
        fun plain(texture: ShaderTexture): ShaderTexture = when (texture) {
            is GlintTexture -> plain(texture.texture)
            is TextureSurface.Texture -> plain(texture.texture)
            else -> texture
        }

        private fun of(texture: PackSampled, sprite: AtlasSprite, end: Vec2f): PackPlace {
            val (u, v, width, height) = ItemGlint.source(sprite.u0, sprite.v0, sprite.u1, sprite.v1, end).toList()
            return PackPlace(texture, u, v, width, height)
        }

        /** A whole layer of a texture array, such as a skin */
        fun layer(id: Int) = PackPlace(PackTexture(id), 0.0f, 0.0f, 1.0f, 1.0f)
    }
}
