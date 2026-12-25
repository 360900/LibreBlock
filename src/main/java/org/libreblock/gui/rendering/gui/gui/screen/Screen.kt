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

package org.libreblock.gui.rendering.gui.gui.screen

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.LayoutedElement
import org.libreblock.gui.rendering.gui.elements.primitive.AtlasImageElement
import org.libreblock.gui.rendering.gui.gui.GUIMeshElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenBackground
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.mesh.DrawnState
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable

abstract class Screen(
    guiRenderer: GUIRenderer,
) : Element(guiRenderer), LayoutedElement, AsyncDrawable {
    protected val background = AtlasImageElement(guiRenderer, context.textures.whiteTexture, size = guiRenderer.scaledSize, tint = RGBAColor(0.0f, 0.0f, 0.0f, 0.8f))
    override val layoutOffset: Vec2f = Vec2f(0, 0)

    /**
     * Whether the screen background requests the menu background blur
     */
    open val menuBlur: Boolean get() = true

    /** Whether the screen reports itself as an in-game interface. */
    open val isInGameInterface: Boolean get() = false

    /** The screen drawn below this one, in an own stratum. */
    open val backgroundScreen: Screen? get() = null

    /** Whether the [backgroundScreen] keeps the blur it requests below its own drawing, instead of being blurred as a whole below this screen. */
    open val keepsBackgroundBlur: Boolean get() = false

    /**
     * Runs what lies between the world and this screen, as the top screen, in order: the [backgroundScreen] with [draw], the [panorama] and the menu blur with [blurMenu].
     * [blur] tells whether the menu background blur option asks for a blur at all.
     */
    fun drawBelow(blur: Boolean, panorama: () -> Unit, draw: (Screen) -> Unit, blurMenu: () -> Unit) {
        val behind = backgroundScreen
        when {
            behind == null -> if (blur && menuBlur) {
                if (this.panorama) panorama()
                blurMenu()
            }
            keepsBackgroundBlur -> {
                behind.drawBelow(blur, panorama, draw, blurMenu)
                draw(behind)
            }
            else -> {
                draw(behind)
                if (blur && menuBlur) blurMenu()
            }
        }
    }

    /** The screen's deferred tooltip, drawn after the composition popup. */
    open val tooltipLayer: GUIMeshElement<*>? get() = null

    /** Whether the screen uses the panorama: without a world, or even while one is loaded (the terrain loading screen's Other background). */
    open val panorama: Boolean get() = !context.inWorld

    override var _size: Vec2f
        get() = guiRenderer.scaledSize
        set(value) {}

    override fun forceSilentApply() {
        background.size = guiRenderer.scaledSize
        _size = guiRenderer.scaledSize
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val canvas = HudCanvas(guiRenderer, offset, consumer, options)
        val blurred = menuBlur && blurs
        ScreenBackground.draw(canvas, if (isInGameInterface) SpecScreen.Backgrounds.IN_GAME else SpecScreen.Backgrounds.MENU, blurred, panorama)
    }

    private val drawn = DrawnState()

    /** Adds what the screen shows that changes without an event of its own. */
    protected open fun addDrawn(state: DrawnState) {
        state.add(menuBlur && blurs)
        state.add(panorama)
        state.add(context.inWorld)
        state.add(context.session)
        state.add(guiRenderer.hud?.backgroundCaptionsShown == true)
    }

    private val blurs get() = (context.environmentOrNull?.profiles?.gui?.menuBackgroundBlur ?: 0) >= 1

    override fun drawAsync() {
        drawn.begin()
        addDrawn(drawn)
        if (drawn.changed()) cacheUpToDate = false
    }

    /** Whether the screen below this one is drawn behind its menu blur. */
    open val drawParentBehind: Boolean get() = false

    /** Draws what the screen shows behind its menu blur, before the blur pass; called while the screen is the top one. */
    open fun drawBehindBlur() = Unit

    /** If [drawBehindBlur] draws something. */
    open val drawsBehindBlur: Boolean get() = false

    /** Draws what stays unblurred after the menu blur pass, before the screen's own mesh. */
    open fun drawAfterBlur() = Unit

    /** The pointer moved in this frame while a mouse button is held. */
    open fun onPointerDrag() = Unit

    /** The input changed from the mouse to the keyboard. */
    open fun onKeyboardInput() = Unit

    /** The relayout step of the current screen on a GUI resize, after its widgets were placed for the new size. */
    open fun onGuiResize() = Unit
}
