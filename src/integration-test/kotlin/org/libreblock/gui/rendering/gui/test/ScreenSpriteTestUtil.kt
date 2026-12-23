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

package org.libreblock.gui.rendering.gui.test

import org.libreblock.assets.MemoryAssetsManager
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSprites
import org.libreblock.protocol.network.session.play.PlaySession
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO

/** Loads screen sprites from one-pixel textures of distinct colours and names the sprites a recording drew. */
object ScreenSpriteTestUtil {

    private fun png(color: Int): ByteArray {
        val image = BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB)
        image.setRGB(0, 0, color)
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    /** Pushes a texture for each of [sprites] into the session's assets and loads the screen sprite atlas of [gui]. */
    fun load(session: PlaySession, gui: GUIRenderer, vararg sprites: String) = load(session, gui, emptyMap(), *sprites)

    /** Pushes a texture for each of [sprites], with the `.png.mcmeta` sidecars in [metadata] keyed by sprite name, and loads the screen sprite atlas of [gui]. */
    fun load(session: PlaySession, gui: GUIRenderer, metadata: Map<String, String>, vararg sprites: String) {
        val assets = MemoryAssetsManager()
        for ((index, sprite) in sprites.withIndex()) {
            val path = "textures/gui/sprites/$sprite"
            assets.push(minecraft("$path.png"), png(0xFF000000.toInt() or (index * 0x404040 + 0x102030)))
            metadata[sprite]?.let { assets.push(minecraft("$path.png.mcmeta"), it.toByteArray()) }
        }
        session.assets += assets
        ScreenSprites.register(gui.atlas)
        gui.atlas.load()
    }

    /** Loads button sprites into the button atlas of [gui]; [button] then names the sprite it draws. */
    fun loadButton(session: PlaySession, gui: GUIRenderer) {
        val assets = MemoryAssetsManager()
        val names = mapOf("normal" to "button", "hovered" to "button_highlighted", "disabled" to "button_disabled")
        for ((index, name) in names.values.withIndex()) assets.push(minecraft("textures/gui/sprites/widget/$name.png"), png(0xFF000000.toInt() or (index + 1) * 0x404040))
        session.assets += assets
        val data = hashMapOf<String, Any>()
        for ((key, name) in names) data[key] = mapOf("0" to mapOf("texture" to "gui/sprites/widget/$name", "resolution" to listOf(200, 20)))
        gui.atlas.load(ButtonElement.ATLAS, data)
        gui.atlas.load()
    }

    /** The button sprite [recording] drew, normal, hovered or disabled. */
    fun button(gui: GUIRenderer, recording: RecordingGuiConsumer): String {
        val atlas = gui.atlas[ButtonElement.ATLAS]!!
        val drawn = recording.quads.mapNotNull { quad ->
            listOf("normal", "hovered", "disabled").firstOrNull { key ->
                val element = atlas[key]!!
                quad.texture === element.texture && quad.uvStart.x >= element.uvStart.x - 1e-6f && quad.uvStart.x <= element.uvEnd.x + 1e-6f &&
                    quad.uvStart.y >= element.uvStart.y - 1e-6f && quad.uvStart.y <= element.uvEnd.y + 1e-6f
            }
        }.distinct()
        return drawn.single()
    }

    /** The quads of [recording] that sample one of [sprites], each with the name of the sprite whose atlas region it samples. */
    fun drawn(gui: GUIRenderer, recording: RecordingGuiConsumer, vararg sprites: String): List<Pair<String, RecordingGuiConsumer.Quad>> {
        val elements = sprites.associateWith { requireNotNull(ScreenSprites[gui, it]) { "sprite $it is not loaded" } }
        return recording.quads.mapNotNull { quad ->
            val name = elements.entries.firstOrNull { (_, element) ->
                quad.texture === element.texture &&
                    quad.uvStart.x >= element.uvStart.x - 1e-6f && quad.uvStart.x <= element.uvEnd.x + 1e-6f &&
                    quad.uvStart.y >= element.uvStart.y - 1e-6f && quad.uvStart.y <= element.uvEnd.y + 1e-6f
            }?.key
            name?.let { it to quad }
        }
    }
}
