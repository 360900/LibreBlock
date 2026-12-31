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

package org.libreblock.gui.rendering.gui.gui.screen.menu.options

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.data.text.ChatComponent
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.rendering.font.text.TextLayout
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.TooltipButtonElement
import org.libreblock.gui.rendering.gui.gui.screen.credits.CreditsAndAttributionScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import kotlin.math.roundToInt

/** The options screen (spec ui/screens statement 37); keep class, each button opens a new sub-screen (spec ui/gaps A3, A4). */
class OptionsMenu(guiRenderer: GUIRenderer) : SpecScreen(guiRenderer) {
    override val keepsState get() = true
    override val narrationTitle get() = tr("options.title").plain
    private val camera = guiRenderer.context.profile.camera
    private val fov = run {
        fun current() = camera.fov.roundToInt().coerceIn(30, 110)
        fun raw(value: Int) = 30.0 + OptionsSpec.toSlider(value, 30, 110).toDouble() * 80.0
        fun at(position: Double) = OptionsSpec.fromSlider(((position - 30.0) / 80.0).coerceIn(0.0, 1.0).toFloat(), 30, 110)
        lateinit var slider: SliderElement
        slider = SliderElement(guiRenderer, tr("options.fov").message, 30.0, 110.0, raw(current()), { OptionsSpec.fov(at(it), optionLabels) }) {
            camera.fov = at(it).toFloat()
        }
        slider.discreteStep = { value, forward -> OptionsSpec.stepInteger(value, 30, 110, forward) }
        slider.onRelease = { slider.value = raw(current()) }
        add(slider)
    }
    private val serverListing: TooltipButtonElement = relabelled(add(TooltipButtonElement(guiRenderer, serverListingText(), tr(SERVER_LISTING_TOOLTIP)) {
        GameOptionsManager.options.allowServerListing.let { it.set(!it.value) }
        relabelServerListing()
    }.apply {
        size = Vec2f(ScreenSpec.BUTTON_WIDTH, ScreenSpec.BUTTON_HEIGHT)
        cycle = { GameOptionsManager.options.allowServerListing.value.let { CycleNarration(tr(SERVER_LISTING).message, onOff(it), onOff(!it)) } }
    }), ::serverListingText)
    private val telemetry = TooltipButtonElement(guiRenderer, tr("options.telemetry"), tr(TELEMETRY_TOOLTIP)) {}.apply { size = Vec2f(ScreenSpec.BUTTON_WIDTH, ScreenSpec.BUTTON_HEIGHT); disabled = true }
    private val grid: List<Element> = listOf(
        trButton("options.skinCustomisation") { guiRenderer.gui.push(SkinCustomizationMenu(guiRenderer)) },
        trButton("options.sounds") { guiRenderer.gui.push(MusicSettingsMenu(guiRenderer)) },
        trButton("options.video") { guiRenderer.gui.push(VideoSettingsMenu(guiRenderer)) },
        trButton("options.controls") { guiRenderer.gui.push(ControlsSettingsMenu(guiRenderer)) },
        trButton("options.language") { guiRenderer.gui.push(LanguageSettingsMenu(guiRenderer)) },
        trButton("options.chat") { guiRenderer.gui.push(ChatSettingsMenu(guiRenderer)) },
        trButton("options.resourcepack") { guiRenderer.gui.push(PackSelectionScreen(guiRenderer)) },
        trButton("options.accessibility") { guiRenderer.gui.push(AccessibilityMenu(guiRenderer)) },
        relabelled(add(telemetry)) { tr("options.telemetry") },
        trButton("options.credits_and_attribution") { guiRenderer.gui.push(CreditsAndAttributionScreen(guiRenderer)) },
    )
    private val done = trButton("gui.done", 200) { guiRenderer.gui.pop() }

    init {
        fov.size = Vec2f(ScreenSpec.BUTTON_WIDTH, ScreenSpec.BUTTON_HEIGHT)
    }

    val buttons get() = grid
    private var cachedTitleWidth: Int? = null
    private val titleWidth get() = cachedTitleWidth ?: TextLayout.width(tr("options.title"), context.font).also { cachedTitleWidth = it }

    private fun onOff(on: Boolean) = tr(if (on) "options.on" else "options.off").message
    private fun serverListingText() = OptionsSpec.onOff(tr(SERVER_LISTING).message, GameOptionsManager.options.allowServerListing.value, optionLabels)
    private fun relabelServerListing() {
        serverListing.textElement.text = serverListingText()
    }

    override fun relabel() {
        super.relabel()
        cachedTitleWidth = null
        serverListing.tooltip = tr(SERVER_LISTING_TOOLTIP)
        telemetry.tooltip = tr(TELEMETRY_TOOLTIP)
    }

    override fun onHide() {
        super.onHide()
        GameOptionsManager.save()
    }

    override fun onClose() {
        super.onClose()
        GameOptionsManager.save()
    }

    override fun layout(width: Int, height: Int) {
        val layout = OptionsSpec.options(width, height)
        move(fov, layout.fov.x, layout.fov.y)
        move(serverListing, layout.serverListing.x, layout.serverListing.y)
        for ((index, button) in grid.withIndex()) move(button, layout.buttons[index].x, layout.buttons[index].y)
        move(done, layout.done.x, layout.done.y)
    }

    /** The title, cut to the box of its first text */
    fun title(): ChatComponent {
        val title = tr("options.title")
        return if (TextLayout.width(title, context.font) > titleWidth) TextLayout.ellipsis(title, titleWidth.toFloat(), context.font) else title
    }

    val titleX get() = ScreenSpec.stackX(width, 2 * ScreenSpec.BUTTON_WIDTH + 8, titleWidth)

    override fun drawForeground(canvas: HudCanvas) {
        val title = title()
        canvas.text(title, titleX, OptionsSpec.optionsTitleY(height))
    }

    companion object : GUIBuilder<LayoutedGUIElement<OptionsMenu>> {
        private const val SERVER_LISTING = "options.allowServerListing"
        private const val SERVER_LISTING_TOOLTIP = "$SERVER_LISTING.tooltip"
        private const val TELEMETRY_TOOLTIP = "options.telemetry.disabled"

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<OptionsMenu> {
            return LayoutedGUIElement(OptionsMenu(guiRenderer))
        }
    }
}
