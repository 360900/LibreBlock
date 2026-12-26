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
import org.libreblock.gui.rendering.gui.GUIShader
import org.libreblock.gui.rendering.system.base.shader.ShaderUniforms
import org.libreblock.gui.rendering.system.base.texture.FloatTable
import org.libreblock.gui.rendering.system.base.texture.array.TextureArrayStates
import org.libreblock.gui.rendering.system.base.texture.shader.ShaderTextureIds
import org.libreblock.gui.rendering.system.base.texture.TextureStates
import org.libreblock.gui.rendering.system.base.texture.texture.Texture
import org.libreblock.gui.rendering.system.base.texture.texture.TextureRenderData
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import org.lwjgl.system.MemoryUtil.memAllocFloat
import org.lwjgl.system.MemoryUtil.memFree

/** Uploads the glint matrices, textures, source UV table and strength to every [GlintShader] once per frame. */
class GlintManager(val context: RenderContext) {
    private val profile get() = context.profile.glint
    private var table: FloatTable? = null
    private var revision = -1

    fun register() {
        context.textures.static.create(ITEM_TEXTURE, mipmaps = false)
        context.textures.static.create(ARMOR_TEXTURE, mipmaps = false)
    }

    /** One vector per static texture, at (layer, array): its glint source UV offset and scale ([ItemGlint.source]); shield layers map into the shield base sprite. */
    private fun table(): FloatTable? {
        val static = context.textures.static
        if (static.state != TextureArrayStates.UPLOADED) return table
        if (revision == static.revision) return table
        val table = table ?: context.system.createFloatTable()?.also { table = it } ?: return null
        revision = static.revision
        val textures = static.uploaded().filter { it.uploaded }
        val width = (textures.maxOfOrNull { ShaderTextureIds.layer(it.shaderId) } ?: 0) + 1
        val data = memAllocFloat(width * ShaderTextureIds.MAX_ARRAYS * 4)
        for (index in 0 until width * ShaderTextureIds.MAX_ARRAYS) data.put(index * 4 + 2, 1.0f).put(index * 4 + 3, 1.0f)
        val shield = textures.firstNotNullOfOrNull { it.sprite?.takeIf { sprite -> sprite.id == ItemGlint.SHIELD_BASE } }
        for (texture in textures) {
            val id = texture.shaderId
            val sprite = texture.sprite?.let { if (shield != null && ItemGlint.shieldLayer(it.id)) shield else it }
            val end = texture.transformUV(Vec2f(1.0f, 1.0f))
            val rect = if (sprite == null) ItemGlint.source(0.0f, 0.0f, 1.0f, 1.0f, end) else ItemGlint.source(sprite.u0, sprite.v0, sprite.u1, sprite.v1, end)
            data.put((ShaderTextureIds.array(id) * width + ShaderTextureIds.layer(id)) * 4, rect)
        }
        table.upload(width, ShaderTextureIds.MAX_ARRAYS, data)
        memFree(data)
        return table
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
        val itemId = itemTexture?.shaderId ?: 0
        val armorId = armorTexture?.shaderId ?: 0
        val strength = if (itemTexture == null) 0.0f else profile.strength
        val table = table()

        for (shader in context.system.shader) {
            if (shader !is GlintShader) continue
            if ((shader is GUIShader && shader.basic) || "NO_GLINT" in shader.native.defines) continue
            shader.use()
            val native = shader.native
            native["uGlintItemMatrix"] = item
            native["uGlintEntityMatrix"] = entity
            native["uGlintArmorMatrix"] = armor
            native.setUInt("uGlintTexture", itemId)
            native["uGlintUVEnd"] = itemTexture?.renderData?.transformUV(Vec2f(1.0f, 1.0f)) ?: Vec2f(1.0f, 1.0f)
            native["uGlintSize"] = itemTexture?.size?.let { Vec2f(it.x.toFloat(), it.y.toFloat()) } ?: Vec2f(1.0f, 1.0f)
            native.setUInt("uGlintArmorTexture", armorId)
            native["uGlintArmorUVEnd"] = armorTexture?.renderData?.transformUV(Vec2f(1.0f, 1.0f)) ?: Vec2f(1.0f, 1.0f)
            native["uGlintArmorSize"] = armorTexture?.size?.let { Vec2f(it.x.toFloat(), it.y.toFloat()) } ?: Vec2f(1.0f, 1.0f)
            native["uGlintStrength"] = strength
            native.setUInt("uGlintTable", table?.unit ?: NO_TABLE)
            if (shader is GUIShader && shader.singleArray) {
                native.setTexture("uGlintItemSampler", ShaderTextureIds.array(itemId))
                native.setTexture("uGlintArmorSampler", ShaderTextureIds.array(armorId))
                native.setTexture("uGlintTableSampler", table?.unit ?: 0)
            } else if (table != null) native.setTexture("${ShaderUniforms.TEXTURES}[${table.unit}]", table.unit)
        }
    }

    companion object {
        const val NO_TABLE = -1
        val ITEM_TEXTURE = ItemGlint.ITEM_TEXTURE.texture()
        val ARMOR_TEXTURE = ItemGlint.ARMOR_TEXTURE.texture()
    }
}
