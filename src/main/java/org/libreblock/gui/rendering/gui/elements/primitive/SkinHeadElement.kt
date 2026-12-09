/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.elements.primitive

import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec2.i.Vec2i
import org.libreblock.data.accounts.Account
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.RGBA8Buffer
import org.libreblock.gui.rendering.system.base.texture.data.buffer.TextureBuffer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import java.io.ByteArrayInputStream

class SkinHeadElement(
    guiRenderer: GUIRenderer,
    account: Account,
    size: Vec2f,
) : Element(guiRenderer, 1) {
    private val image = DynamicImageElement(guiRenderer, headTexture(guiRenderer, account), size = size)

    override var size: Vec2f
        get() = super.size
        set(value) {
            super.size = value
            image.size = value
        }

    init {
        this.size = size
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        image.render(offset, consumer, options)
    }

    override fun forceSilentApply() {
        image.silentApply()
        cacheUpToDate = false
    }

    companion object {
        private const val HEAD_SIZE = 8
        private const val HEAD_X = 8
        private const val HEAD_Y = 8
        private const val OVERLAY_X = 40
        private const val OVERLAY_Y = 8

        private fun headTexture(guiRenderer: GUIRenderer, account: Account): DynamicTexture? {
            val textures = guiRenderer.context.textures.dynamic
            account.properties?.textures?.skin?.let { skin ->
                val overlay = guiRenderer.context.environment.profiles.eros.general.renderSkinOverlay
                return textures.push("account-head:${skin.getHash()}", async = true) {
                    cropHead(ByteArrayInputStream(skin.read()).readTexture(), overlay)
                }
            }

            val assets = try {
                guiRenderer.context.environment.assets
            } catch (_: Throwable) {
                return null
            }
            for (name in listOf(minecraft("entity/player/wide/steve"), minecraft("entity/steve"))) {
                val path = name.texture()
                val data = assets.getOrNull(path)?.use { it.readBytes() } ?: continue
                return textures.push(path, async = true) { cropHead(ByteArrayInputStream(data).readTexture(), overlay = false) }
            }
            return null
        }

        fun cropHead(skin: TextureBuffer, overlay: Boolean): TextureBuffer {
            val head = RGBA8Buffer(Vec2i(HEAD_SIZE))
            head.put(skin, Vec2i(HEAD_X, HEAD_Y), Vec2i.EMPTY, Vec2i(HEAD_SIZE))
            if (!overlay || skin.size.x < OVERLAY_X + HEAD_SIZE || skin.size.y < OVERLAY_Y + HEAD_SIZE) {
                return head
            }
            for (y in 0 until HEAD_SIZE) {
                for (x in 0 until HEAD_SIZE) {
                    val color = skin.getRGBA(OVERLAY_X + x, OVERLAY_Y + y)
                    if (color.alpha == 0) continue
                    head.setRGBA(x, y, color)
                }
            }
            return head
        }
    }
}
