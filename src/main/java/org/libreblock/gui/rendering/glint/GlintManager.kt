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

package org.libreblock.gui.rendering.glint

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.base.texture.texture.TextureRenderData
import org.libreblock.gui.rendering.textures.TextureUtil.texture

/** Uploads the glint matrices, textures and strength to every [GlintShader] once per frame. */
class GlintManager(val context: RenderContext) {
    private val profile get() = context.profile.glint

    fun register() {
        context.textures.static.create(ITEM_TEXTURE, mipmaps = false)
        context.textures.static.create(ARMOR_TEXTURE, mipmaps = false)
    }

    private fun ready(texture: Texture?): Texture? {
        if (texture == null || texture.state != TextureStates.LOADED) return null
        val renderData: TextureRenderData? = texture.renderData
        return if (renderData == null) null else texture
    }

    fun draw() {
        val time = System.nanoTime() / 1_000_000L
        val speed = profile.speed.toDouble()
        val item = ItemGlint.matrix(time, speed, ItemGlint.ITEM_SCALE)
        val entity = ItemGlint.matrix(time, speed, ItemGlint.ENTITY_SCALE)
        val armor = ItemGlint.matrix(time, speed, ItemGlint.ARMOR_SCALE)
        val itemTexture = ready(context.textures.static[ITEM_TEXTURE])
        val armorTexture = ready(context.textures.static[ARMOR_TEXTURE]) ?: itemTexture
        val strength = if (itemTexture == null) 0.0f else profile.strength

        for (shader in context.system.shader) {
            if (shader !is GlintShader) continue
            shader.use()
            val native = shader.native
            native["uGlintItemMatrix"] = item
            native["uGlintEntityMatrix"] = entity
            native["uGlintArmorMatrix"] = armor
            native.setUInt("uGlintTexture", itemTexture?.shaderId ?: 0)
            native["uGlintUVEnd"] = itemTexture?.renderData?.transformUV(Vec2f(1.0f, 1.0f)) ?: Vec2f(1.0f, 1.0f)
            native["uGlintSize"] = itemTexture?.size?.let { Vec2f(it.x.toFloat(), it.y.toFloat()) } ?: Vec2f(1.0f, 1.0f)
            native.setUInt("uGlintArmorTexture", armorTexture?.shaderId ?: 0)
            native["uGlintArmorUVEnd"] = armorTexture?.renderData?.transformUV(Vec2f(1.0f, 1.0f)) ?: Vec2f(1.0f, 1.0f)
            native["uGlintArmorSize"] = armorTexture?.size?.let { Vec2f(it.x.toFloat(), it.y.toFloat()) } ?: Vec2f(1.0f, 1.0f)
            native["uGlintStrength"] = strength
        }
    }

    companion object {
        val ITEM_TEXTURE = ItemGlint.ITEM_TEXTURE.texture()
        val ARMOR_TEXTURE = ItemGlint.ARMOR_TEXTURE.texture()
    }
}
