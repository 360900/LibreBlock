/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.title

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.BaseComponent
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.bidi.BidiUtil
import org.libreblock.data.text.events.click.ClickEvent
import org.libreblock.gui.narrator.CycleNarration
import org.libreblock.gui.narrator.NarratableWidget
import org.libreblock.gui.narrator.NarrationOutput
import org.libreblock.gui.narrator.NarratorSync
import org.libreblock.gui.narrator.WidgetNarration
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.Element
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.gui.EscapeHandler
import org.libreblock.gui.rendering.gui.gui.popper.Popper
import org.libreblock.gui.rendering.gui.gui.popper.text.TextPopper
import org.libreblock.gui.rendering.gui.gui.screen.ScreenCanvas
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.AccessibilityMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.MusicSettingsMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.SpecScreen
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.input.mouse.MouseActions
import org.libreblock.gui.rendering.gui.input.mouse.MouseButtons
import org.libreblock.gui.rendering.gui.mesh.GUIVertexOptions
import org.libreblock.gui.rendering.gui.mesh.consumer.GuiVertexConsumer
import org.libreblock.gui.rendering.gui.widgets.GlyphWidths
import org.libreblock.gui.rendering.gui.widgets.TextWrap
import org.libreblock.gui.rendering.system.window.KeyChangeTypes
import org.libreblock.gui.rendering.title.Panorama
import org.libreblock.protocol.network.session.play.tick.TickUtil
import kotlin.math.ceil

/**
 * The accessibility onboarding screen of spec other/gaps-6 statements 22 to 29, shown once per run at startup while the onboarding option is on.
 * LibreBlock draws its own wordmark in the logo slot and no edition banner.
 */
class AccessibilityOnboardingScreen(guiRenderer: GUIRenderer, private val next: () -> Unit) : SpecScreen(guiRenderer), EscapeHandler, NarratorSync {
    private val narrator = context.narrator
    private val speaks = narrator.backend.active
    private val fades = Fades()
    private val prompt = Prompt()
    private val wordmark = TitleScreen.Wordmark(guiRenderer)
    private val panel = add(TextPanel { IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("accessibility.onboarding.screen.title")) })
    val narratorButton = button("", ScreenSpec.BUTTON_WIDTH) { narrator.change(narrator.mode.next()); syncNarrator() }.apply {
        disabled = !speaks
        previousStep = { narrator.change(narrator.mode.previous()); syncNarrator() }
        cycle = { CycleNarration(tr("options.narrator").message, label(narrator.mode), label(narrator.mode.next())) }
    }
    val sounds = add(IconTextButton("options.sounds", "icon/music_notes", 16, 16, null) { open(MusicSettingsMenu(guiRenderer)) })
    val accessibility = add(IconTextButton("accessibility.onboarding.accessibility.button", "icon/accessibility", 15, 15, "options.accessibility.tooltip") { open(AccessibilityMenu(guiRenderer)) }.apply { narrationTitle = { it.tr("accessibility.onboarding.accessibility.button.narration") } })
    val language = add(IconTextButton("options.language", "icon/language", 15, 15, "options.language.tooltip") { open(LanguageSettingsMenu(guiRenderer)) }.apply { narrationTitle = { it.tr("options.language.narration") } })
    val proceed = trButton("gui.continue") { fades.startOut(System.currentTimeMillis()) }
    private val grid = listOf(narratorButton, sounds, accessibility, language)
    private var done = false
    private var opened = false

    init {
        Panorama.stopped = true
        relabelled(narratorButton, ::narratorLabel)
        syncNarrator()
        wordmark.label.parent = this
        wordmark.outline.parent = this
    }

    override val animated get() = true
    override val keepsState get() = true
    override val narrationTitle get() = tr("accessibility.onboarding.screen.title").plain

    override fun syncNarrator() {
        narratorButton.textElement.text = narratorLabel()
    }

    private fun narratorLabel() = OptionsSpec.generic(tr("options.narrator").message, label(narrator.mode), optionLabels)

    private fun label(mode: NarratorModes) = OptionsSpec.narrator(mode, speaks) { tr(it).message }

    private fun open(screen: SpecScreen) {
        narrator.clearPending()
        guiRenderer.gui.push(screen)
    }

    override fun onOpen() {
        super.onOpen()
        syncNarrator()
        if (!opened && speaks) focus(narratorButton)
        opened = true
    }

    override fun relabel() {
        super.relabel()
        panel.refresh()
        layout(width, height)
    }

    override fun layout(width: Int, height: Int) {
        val layout = layout(width, height, panel.lines.size)
        move(panel, layout.panel.x, layout.panel.y)
        for ((index, button) in grid.withIndex()) move(button, layout.buttons[index].x, layout.buttons[index].y)
        move(proceed, layout.proceed.x, layout.proceed.y)
    }

    override fun onEscape() = fades.startOut(System.currentTimeMillis())

    override fun tick() {
        super.tick()
        if (speaks && prompt.tick(context.window.focused)) narrator.sayDirect(tr("accessibility.onboarding.screen.narrator").message)
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        val now = System.currentTimeMillis()
        val alpha = fades.alpha(now)
        for (entry in placed) entry.alpha = alpha
        super.forceRender(offset, consumer, options)
        wordmark.draw(HudCanvas(guiRenderer, offset, consumer, options), width, height, LOGO_Y)
        if (fades.finished(now) && !done) {
            done = true
            context.queue += { finish() }
        }
    }

    private fun finish() {
        GameOptionsManager.options.onboardAccessibility.set(false)
        GameOptionsManager.save()
        narrator.clearPending()
        next()
    }

    /** The focusable title text panel (statement 24.1), narrated as focusable text (ui/narration 34). */
    private inner class TextPanel(private val source: () -> ChatComponent) : Element(guiRenderer), NarratableWidget {
        var text = source()
            private set
        var lines = lines()
            private set
        private var focused = false

        init {
            size = Vec2f(PANEL_WIDTH, panelHeight(lines.size))
        }

        private fun lines(): List<String> = wrap(text.message, WRAP, GlyphWidths.of(context))

        fun refresh() {
            text = source()
            lines = lines()
            size = Vec2f(PANEL_WIDTH, panelHeight(lines.size))
            cacheUpToDate = false
        }

        override val canFocus get() = true

        override fun narrate(output: NarrationOutput, focused: Boolean) = WidgetNarration.text(output, text.plain)

        override fun forceSilentApply() = Unit

        override fun onFocusChange(focused: Boolean) {
            this.focused = focused
            cacheUpToDate = false
        }

        override fun onMouseAction(position: Vec2f, button: MouseButtons, action: MouseActions, count: Int): Boolean {
            if (button == MouseButtons.LEFT && action == MouseActions.PRESS) select()
            return true
        }

        override fun onKey(key: KeyCodes, type: KeyChangeTypes): Boolean {
            if (type == KeyChangeTypes.RELEASE || (key != KeyCodes.KEY_ENTER && key != KeyCodes.KEY_SPACE && key != KeyCodes.KEY_KP_ENTER)) return false
            select()
            return true
        }

        private fun select() = clickEvent(text)?.onClick(guiRenderer, Vec2f.EMPTY, MouseButtons.LEFT, MouseActions.PRESS)

        /** The first click event of [text]. */
        private fun clickEvent(text: ChatComponent): ClickEvent? = when (text) {
            is TextComponent -> text.clickEvent
            is BaseComponent -> text.parts.firstNotNullOfOrNull { clickEvent(it) }
            else -> null
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            val canvas = HudCanvas(guiRenderer, offset, consumer, options)
            val height = size.y.toInt()
            canvas.fill(1, 0, PANEL_WIDTH, height, BLACK)
            val outline = if (focused) HudCanvas.WHITE else OUTLINE
            canvas.fill(0, 0, PANEL_WIDTH, 1, outline)
            canvas.fill(0, height - 1, PANEL_WIDTH, height, outline)
            canvas.fill(0, 0, 1, height, outline)
            canvas.fill(PANEL_WIDTH - 1, 0, PANEL_WIDTH, height, outline)
            for ((index, line) in lines.withIndex()) {
                val component = TextComponent(line)
                canvas.text(component, (PANEL_WIDTH / 2 - canvas.width(TextComponent(shaped(line))) / 2).toFloat(), (PADDING + index * GlyphWidths.LINE_HEIGHT).toFloat(), maxWidth = PANEL_WIDTH.toFloat())
            }
        }
    }

    /** A button with its text and an icon at its right edge (the offset-icon layout of ui/widgets 36), labelled again after a language change (statement 28). */
    inner class IconTextButton(text: String, private val sprite: String, private val iconWidth: Int, private val iconHeight: Int, private val tooltip: String?, onSubmit: () -> Unit) : ButtonElement(guiRenderer, tr(text), false, onSubmit) {
        private var popper: TextPopper? = null
        override val labelRight get() = size.x.toInt() - iconWidth - 4

        init {
            size = Vec2f(ScreenSpec.BUTTON_WIDTH, ScreenSpec.BUTTON_HEIGHT)
            if (tooltip != null) tooltipNarration = { tr(tooltip).plain }
            relabelled(this) { tr(text) }
        }

        override fun onMouseEnter(position: Vec2f, absolute: Vec2f): Boolean {
            if (tooltip != null && popper == null) popper = TextPopper(guiRenderer, absolute, tr(tooltip), widget = Popper.widget(this, position, absolute)).apply { show() }
            return super.onMouseEnter(position, absolute)
        }

        override fun onMouseLeave(): Boolean {
            popper?.let { guiRenderer.popper -= it }
            popper = null
            return super.onMouseLeave()
        }

        override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
            super.forceRender(offset, consumer, options)
            val width = size.x.toInt()
            val height = size.y.toInt()
            ScreenCanvas(guiRenderer, offset, consumer, options).animated(sprite, width - iconWidth - 2, height / 2 - iconHeight / 2, iconWidth, iconHeight, HudCanvas.WHITE, System.currentTimeMillis() / TickUtil.INTERVAL.inWholeMilliseconds)
        }
    }

    /** Fade-in from the first frame and fade-out from Continue or Escape, real time in ms (statement 27). */
    class Fades {
        private var inStart = -1L
        private var outStart = -1L
        var fadingIn = true
            private set

        fun startOut(now: Long) {
            if (outStart < 0) outStart = now
        }

        fun alpha(now: Long): Float {
            var alpha = 1.0f
            if (fadingIn) {
                if (inStart < 0) inStart = now
                val f = (now - inStart) / FADE_IN
                if (f < 1.0f) alpha = ((f - 0.5f) / 0.5f).coerceIn(0.0f, 1.0f) else fadingIn = false
            }
            if (outStart >= 0) alpha = ((out(now) - 0.5f) / 0.5f).coerceIn(0.0f, 1.0f)
            return alpha
        }

        private fun out(now: Long) = 1.0f - (now - outStart) / FADE_OUT

        fun finished(now: Long) = outStart >= 0 && out(now) <= 0.0f
    }

    /** The spoken prompt: once, on the first tick after 40 counted ticks with the window focused (statement 29). */
    class Prompt {
        private var ticks = 0
        private var spoken = false

        fun tick(focused: Boolean): Boolean {
            ticks++
            if (spoken || ticks <= PROMPT_TICKS || !focused) return false
            spoken = true
            return true
        }
    }

    data class Point(val x: Int, val y: Int)
    data class Layout(val top: Int, val panel: Point, val buttons: List<Point>, val proceed: Point)

    companion object {
        const val HEADER = 90
        const val FOOTER = 33
        const val PANEL_WIDTH = 374
        const val WRAP = 366
        const val PADDING = 4
        const val PANEL_PADDING = 8
        const val CELL_PADDING = 4
        const val LOGO_Y = 30
        const val PROMPT_TICKS = 40
        const val FADE_IN = 2000.0f
        const val FADE_OUT = 1000.0f
        private const val BLACK = 0xFF000000.toInt()
        private const val OUTLINE = 0xFFA0A0A0.toInt()

        /** Arabic letters are drawn joined, which makes them wider than the letters of the text itself. */
        private fun shaped(text: String) = BidiUtil.shape(text) ?: text

        /** The lines of [text], none of which is drawn wider than [room]. */
        fun wrap(text: String, room: Int, glyphs: GlyphWidths): List<String> {
            var width = room
            while (true) {
                val lines = TextWrap.lines(text, width, glyphs)
                if (width <= 1 || shaped(text) == text) return lines
                val widest = lines.maxOf { line -> shaped(line).codePoints().toArray().sumOf { glyphs.advance(it).toDouble() } }
                if (widest <= room) return lines
                width = maxOf(1, width - ceil(widest - room).toInt())
            }
        }

        fun panelHeight(lines: Int) = GlyphWidths.LINE_HEIGHT * lines + 2 * PADDING

        fun contentHeight(lines: Int) = 9 * lines + 88

        /** Statement 24 for a W by H GUI and [lines] text lines. */
        fun layout(width: Int, height: Int, lines: Int): Layout {
            val frame = ScreenSpec.HeaderFooter(width, height, HEADER, FOOTER)
            val top = frame.contentTop(contentHeight(lines))
            val contentWidth = PANEL_WIDTH + 2 * PANEL_PADDING
            val left = frame.centerX(contentWidth)
            val panel = Point(left + PANEL_PADDING, top + PANEL_PADDING)
            val gridTop = top + panelHeight(lines) + 2 * PANEL_PADDING + CELL_PADDING + CELL_PADDING
            val cell = ScreenSpec.BUTTON_WIDTH + 2 * CELL_PADDING
            val gridLeft = left + ScreenSpec.alignX(contentWidth, 2 * cell + 2 * CELL_PADDING) + CELL_PADDING + CELL_PADDING
            val row = ScreenSpec.BUTTON_HEIGHT + 2 * CELL_PADDING
            val buttons = (0 until 4).map { Point(gridLeft + (it % 2) * cell, gridTop + (it / 2) * row) }
            return Layout(top, panel, buttons, Point(frame.centerX(ScreenSpec.BUTTON_WIDTH), frame.footerButtonY))
        }

        /** Opens the screen when the onboarding option is on; [next] opens the following start-up screen. */
        fun openOrNext(guiRenderer: GUIRenderer, next: () -> Unit) {
            if (!GameOptionsManager.options.onboardAccessibility.value) return next()
            guiRenderer.gui.open(AccessibilityOnboardingScreen(guiRenderer, next))
        }
    }
}
