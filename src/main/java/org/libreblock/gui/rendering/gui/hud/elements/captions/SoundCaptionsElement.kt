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

package org.libreblock.gui.rendering.gui.hud.elements.captions

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.TextComponent
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.hud.elements.HUDBuilder
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.gui.rendering.sound.AudioPlayer
import org.libreblock.gui.rendering.sound.SoundEngine

/** Sound captions in the bottom right corner (spec ui/hud statement 70). */
class SoundCaptionsElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable {
    private val profile = context.environment.profiles.gui.hud
    override val layoutOffset: Vec2f get() = Vec2f.EMPTY
    private var drawn = false

    /** Whether captions show, which fade and turn with the camera in every frame. */
    val shown get() = profile.subtitles && (context.session?.world?.audio as? AudioPlayer)?.captions?.empty == false

    override fun drawAsync() {
        val shown = shown
        if (shown || this.drawn) cacheUpToDate = false // also once after the last one, to clear it
        this.drawn = shown
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!profile.subtitles) return
        val session = context.session ?: return
        val captions = (session.world.audio as? AudioPlayer)?.captions ?: return
        val view = context.camera.view.view
        val listener = view.eyePosition
        val time = System.currentTimeMillis()
        val notification = profile.notificationDisplayTime
        val drawn = captions.update(time, notification, listener)
        if (drawn.isEmpty()) return

        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val texts = drawn.map { it.first.text }
        val left = TextComponent("<")
        val right = TextComponent(">")
        val leftWidth = canvas.width(left)
        val rightWidth = canvas.width(right)
        val half = (texts.maxOf { canvas.width(it) } + leftWidth + rightWidth + 2 * canvas.width(TextComponent(" "))) / 2
        val background = HudCanvas.backdrop(guiRenderer, 0.8f)
        val (forward, up) = SoundEngine.orientation(view.rotation.yaw, view.rotation.pitch)
        for ((row, pair) in drawn.withIndex()) {
            val (caption, chosen) = pair
            val x = canvas.width - half - 2
            val y = canvas.height - 35 - row * 10
            canvas.fill(x - half - 1, y - 5, x + half + 1, y + 5, background)
            val brightness = HudSpec.captionBrightness(time - chosen.time, caption.looping, notification)
            val color = (0xFF shl 24) or (brightness * 0x010101)

            when (HudSpec.captionArrow(forward, up, listener, chosen.location)) {
                1 -> canvas.text(right, x + half - rightWidth, y - 4, color)
                -1 -> canvas.text(left, x - half, y - 4, color)
            }
            val text = texts[row]
            canvas.text(text, x - canvas.width(text) / 2, y - 4, color)
        }
    }

    companion object : HUDBuilder<LayoutedGUIElement<SoundCaptionsElement>> {
        override val identifier = libreblock("sound_captions")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<SoundCaptionsElement> {
            return LayoutedGUIElement(SoundCaptionsElement(guiRenderer))
        }
    }
}
