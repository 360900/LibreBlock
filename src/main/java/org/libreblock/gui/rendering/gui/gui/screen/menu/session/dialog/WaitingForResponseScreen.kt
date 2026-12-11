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


package org.libreblock.gui.rendering.gui.gui.screen.menu.session.dialog

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.rendering.font.renderer.element.TextRenderProperties
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.HorizontalAlignments
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.spacer.SpacerElement
import org.libreblock.gui.rendering.gui.elements.text.TextElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.Menu
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.protocol.network.session.play.PlaySession

/** Shown after a dialog action that waits for the server; its Back button unlocks after five seconds */
class WaitingForResponseScreen(
    guiRenderer: GUIRenderer,
    val session: PlaySession,
) : Menu(guiRenderer) {
    private var ticks = 0
    private var state = state(0)
    private val back = object : ButtonElement(guiRenderer, "gui.back".i18n(), true, { guiRenderer.gui.pop() }) {
        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            if (state.visible) super.forceRender(offset, consumer, options)
        }
    }

    init {
        canPop = false
        this += TextElement(guiRenderer, "gui.waitingForResponse.title".i18n(), background = null, properties = TextRenderProperties(HorizontalAlignments.CENTER, scale = 1.5f))
        this += SpacerElement(guiRenderer, Vec2f(0.0f, 20.0f))
        this += back
    }

    override fun tick() {
        state = state(ticks++)
        canPop = state.active
        back.disabled = !state.active
        back.textElement.text = state.countdown?.let { IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("gui.waitingForResponse.button.inactive"), it) } ?: "gui.back".i18n()
        back.forceApply()
        super.tick()
    }

    data class State(val visible: Boolean, val active: Boolean, val countdown: Int?)

    companion object {
        const val VISIBLE_DELAY = 20
        const val ACTIVE_DELAY = 100

        fun state(ticks: Int): State {
            val seconds = ticks / 20
            return State(ticks >= VISIBLE_DELAY, ticks >= ACTIVE_DELAY, if (seconds in 1..4) 5 - seconds else null)
        }
    }
}
