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
import org.libreblock.data.accounts.Account
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.system.base.texture.dynamic.DynamicTexture
import org.libreblock.gui.rendering.textures.TextureUtil.readTexture
import org.libreblock.gui.rendering.textures.TextureUtil.texture
import java.io.ByteArrayInputStream

class SkinHeadElement(
    guiRenderer: GUIRenderer,
    account: Account,
    size: Vec2f,
) : Element(guiRenderer, 1) {
    private val image = DynamicImageElement(guiRenderer, headTexture(guiRenderer, account), HEAD_UV_START, HEAD_UV_END, size, parent = this)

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

    /** The head texture changed (it loads after the head was built): its size did not */
    override fun onChildChange(child: Element) {
        cacheUpToDate = false
    }

    override fun forceSilentApply() {
        image.silentApply()
        cacheUpToDate = false
    }

    companion object {
        private const val HEAD_SIZE = 64.0f
        private const val HEAD_X = 8.0f
        private const val HEAD_Y = 8.0f
        private val HEAD_UV_START = Vec2f(HEAD_X / HEAD_SIZE, HEAD_Y / HEAD_SIZE)
        private val HEAD_UV_END = Vec2f((HEAD_X + 8.0f) / HEAD_SIZE, (HEAD_Y + 8.0f) / HEAD_SIZE)

        private fun headTexture(guiRenderer: GUIRenderer, account: Account): DynamicTexture? {
            val textures = guiRenderer.context.textures.dynamic
            account.properties?.textures?.skin?.let { skin ->
                return textures.push("account-head:${skin.getHash()}", async = true) { ByteArrayInputStream(skin.read()).readTexture() }
            }

            val assets = try {
                guiRenderer.context.environment.assets
            } catch (_: Throwable) {
                return null
            }
            for (name in listOf(minecraft("entity/player/wide/steve"), minecraft("entity/steve"), libreblock("misc/default_skin"))) {
                val path = name.texture()
                val data = assets.getOrNull(path)?.use { it.readBytes() } ?: continue
                return textures.push("account-head:$path", async = false) { ByteArrayInputStream(data).readTexture() }
            }
            return null
        }
    }
}
