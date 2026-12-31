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
import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.options.FullscreenResolutionOption
import org.libreblock.config.options.GameOption
import org.libreblock.config.options.GameOptions
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec as VideoOptionsSpec
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.elements.input.button.ButtonElement
import org.libreblock.gui.rendering.gui.elements.input.slider.SliderElement
import org.libreblock.gui.rendering.gui.gui.GUIBuilder
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugMenu
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsListScreen
import org.libreblock.gui.rendering.gui.gui.screen.spec.OptionsSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenText
import org.libreblock.gui.rendering.gui.hud.HudCanvas
import org.libreblock.gui.rendering.gui.gui.screen.title.profile.ProfilesScreen
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import kotlin.math.sign

/**
 * Video Settings (spec ui/screens statement 40, ui/options-video): the rows of every option whose feature LibreBlock has, bound to `options.txt`.
 * LibreBlock's own screens and toggles sit at the end.
 */
class VideoSettingsMenu(guiRenderer: GUIRenderer) : OptionsListScreen(guiRenderer, ScreenText.tr(guiRenderer.context, "options.videoTitle")) {
    private val rendering = guiRenderer.context.profile
    private val window = guiRenderer.context.window
    private var modes = window.videoModes
    private val textures = textureState()
    private val resolution = options.fullscreenResolution.value
    private val refreshers = ArrayList<Pair<Any, () -> Unit>>()
    private var refreshing = false
    private lateinit var guiScale: SliderElement
    private var monitor = window.monitor
    private var warning = GameOptionsManager.restartRequired()

    init {
        rows()
    }

    private fun rows() {
        header(tr("options.video.display.header"))
        big(resolution())
        small(
            mapped("options.framerateLimit", 1, { VideoOptionsSpec.UNLIMITED_FPS / 10 }, { options.maxFps.value / 10 }, { options.maxFps.set(it * 10) }) { if (it * 10 >= VideoOptionsSpec.UNLIMITED_FPS) tr("options.framerateLimit.max").message else tr("options.framerate", it * 10).message },
            toggle("options.vsync", options.enableVsync),
            cycle("options.inactivityFpsLimit", options.inactivityFpsLimit, listOf("minimized", GameOptions.AFK)) { tr("options.inactivityFpsLimit.$it").message },
            mapped("options.guiScale", 0, { maxOf(1, options.maxGuiScale()) }, { options.guiScale.value }, { options.guiScale.set(it) }) { if (it == 0) tr("options.guiScale.auto").message else "$it" }.also { guiScale = it },
            toggle("options.fullscreen", options.fullscreen) { window.fullscreen = it; options.fullscreen.set(window.fullscreen) },
            toggle("options.exclusiveFullscreen", options.exclusiveFullscreen) { options.exclusiveFullscreen.set(it); window.refreshFullscreen() },
            tr("options.gamma").message.let { caption -> slider(caption, 0.0, 1.0, options.gamma.value, { OptionsSpec.brightness(it, optionLabels) }) { changed(null) { options.gamma.set(it) } } },
            cycle("options.graphicsApi", options.preferredGraphicsBackend, listOf("default", "opengl", "vulkan")) { tr("options.graphicsApi.${if (it == "vulkan") "vulkanNonExperimental" else it}").message }.apply { disabled = true }, // only one graphics API exists
            *(if (PlatformInfo.OS == OSTypes.WINDOWS) arrayOf(toggle("options.preferDXGIPresent.experimental", options.preferDXGIPresent)) else emptyArray()),
            *(if (PlatformInfo.OS == OSTypes.MAC) arrayOf(toggle("options.macFullscreenMenuVisibility", options.macFullscreenMenuVisibility)) else emptyArray()),
        )
        header(tr("options.video.quality.header"))
        big(preset())
        small(
            mapped("options.biomeBlendRadius", 0, { 7 }, { options.biomeBlendRadius.value }, { options.biomeBlendRadius.set(it) }, true) { ScreenText.trOrNull(context, OptionsSpec.biomeBlendKey(it))?.message ?: "${2 * it + 1}x${2 * it + 1}" },
            mapped("options.renderDistance", 2, { options.maxDistance }, { options.renderDistance.value }, { options.renderDistance.set(it) }, true, label = ::chunks),
            cycle("options.prioritizeChunkUpdates", options.prioritizeChunkUpdates, listOf(0, 1, 2)) { tr("options.prioritizeChunkUpdates.${CHUNK_BUILDER[it]}").message },
            mapped("options.simulationDistance", options.simulationDistance.min, { options.maxDistance }, { options.simulationDistance.value }, { options.simulationDistance.set(it) }, true, label = ::chunks),
            toggle("options.ao", options.ao),
            cycle("options.renderClouds", options.renderClouds, listOf("false", "fast", "true")) { tr(when (it) { "false" -> "options.off"; "fast" -> "options.clouds.fast"; else -> "options.clouds.fancy" }).message },
            cycle("options.particles", options.particles, listOf(0, 1, 2)) { tr("options.particles.${PARTICLES[it]}").message },
            mapped("options.mipmapLevels", 0, { 4 }, { options.mipmapLevels.value }, { options.mipmapLevels.set(it) }, off = true) { "$it" },
            toggle("options.entityShadows", options.entityShadows),
            mapped("options.entityDistanceScaling", 2, { 20 }, { (options.entityDistanceScaling.value * 4.0).toInt() }, { options.entityDistanceScaling.set(it / 4.0) }, percent = true) { "${it * 25}" },
            mapped("options.accessibility.menu_background_blurriness", 0, { 10 }, { options.menuBackgroundBlurriness.value }, { options.menuBackgroundBlurriness.set(it) }, off = true) { "$it" },
            mapped("options.renderCloudsDistance", 2, { 128 }, { options.cloudRange.value }, { options.cloudRange.set(it) }, label = ::chunks),
            toggle("options.cutoutLeaves", options.cutoutLeaves),
            mapped("options.weatherRadius", 3, { 10 }, { options.weatherRadius.value }, { options.weatherRadius.set(it) }) { tr("options.blocks", it).message },
            cycle("options.textureFiltering", options.textureFiltering, listOf(0, 1, 2)) { tr("options.textureFiltering.${FILTERING[it]}").message },
            mapped("options.maxAnisotropy", 1, { 3 }, { options.maxAnisotropyBit.value }, { options.maxAnisotropyBit.set(it) }, active = { options.textureFiltering.value == ANISOTROPIC }) { OptionsSpec.anisotropic(it, optionLabels) },
            toggle("options.improvedFog", options.improvedFog),
            toggle("options.improvedTransparency", options.improvedTransparency),
        )
        header(tr("options.video.preferences.header"))
        small(
            toggle("options.autosaveIndicator", options.showAutosaveIndicator),
            toggle("options.vignette", options.vignette),
            cycle("options.attackIndicator", options.attackIndicator, listOf(0, 1, 2)) { tr(when (it) { 0 -> "options.off"; 1 -> "options.attack.crosshair"; else -> "options.attack.hotbar" }).message },
            chunkFade(),
            ButtonElement(guiRenderer, tr("menu.options.video.gui")) { guiRenderer.gui.push(GUISettingsMenu(guiRenderer)) },
            ButtonElement(guiRenderer, tr("menu.options.video.clouds")) { guiRenderer.gui.push(CloudSettingsMenu(guiRenderer)) },
            toggle(tr("menu.options.video.fog").message, { rendering.fog.enabled }) { rendering.fog.enabled = it },
            toggle(tr("menu.options.video.fullbright").message, { rendering.light.fullbright }) { rendering.light.fullbright = it },
            fovEffects(),
            ButtonElement(guiRenderer, tr("menu.pause.options.debug"), disabled = context.session == null) { guiRenderer.gui.push(DebugMenu) },
            ButtonElement(guiRenderer, tr("profiles.title")) { ProfilesScreen.open(guiRenderer) },
        )
        refresh()
    }

    override val headerLines get() = if (warning) 1 else 0

    override fun tick() {
        super.tick()
        val next = GameOptionsManager.restartRequired()
        if (next == warning) return
        warning = next
        onGuiResize()
    }

    override fun drawForeground(canvas: HudCanvas) {
        super.drawForeground(canvas)
        if (!warning) return
        val text = tr("options.restartRequired")
        canvas.text(text, ScreenSpec.centeredLeft(width / 2, canvas.width(text)), titleY + ScreenSpec.FONT_HEIGHT + 2, ScreenSpec.WARNING_COLOR)
    }

    /** LibreBlock's own child screens (clouds, profiles) change options shown here, so a return re-reads every row; the monitor or its modes may have changed too. */
    override fun onOpen() {
        super.onOpen()
        if (window.monitor != monitor || window.videoModes != modes) return reread()
        refresh()
    }

    /**
     * After the keep steps, a window now on another monitor applies the waiting sliders and rebuilds the list.
     * Otherwise the rows keep their values; only GUI Scale is re-read, as its range follows the new cap.
     */
    override fun relayoutKeep() {
        super.relayoutKeep()
        if (window.monitor == monitor) return update { it === guiScale }
        reread()
    }

    private fun reread() {
        flush()
        rebuildList {
            refreshers.clear()
            monitor = window.monitor
            modes = window.videoModes
            rows()
        }
    }

    private fun textureState() = Triple(options.mipmapLevels.value, options.textureFiltering.value, options.maxAnisotropyBit.value)

    private fun chunks(value: Int) = tr("options.chunks", value).message

    /** Runs a change made on [source] and updates every other row, as presets and the switch to Custom change several options at once. */
    private fun changed(source: Any?, apply: () -> Unit) {
        if (refreshing) return
        apply()
        refresh(source)
    }

    fun refresh(source: Any? = null) = update { it !== source }

    private fun update(filter: (Any) -> Boolean) {
        refreshing = true
        try {
            for ((element, update) in refreshers) if (filter(element)) update()
        } finally {
            refreshing = false
        }
    }

    private fun toggle(key: String, option: GameOption<Boolean>, set: (Boolean) -> Unit = { option.set(it) }): ButtonElement {
        val caption = tr(key).message
        val button = toggle(caption, { option.value }) { changed(null) { set(it) } }
        refreshers += Pair(button) { button.textElement.text = OptionsSpec.onOff(caption, option.value, optionLabels) }
        return button
    }

    private fun <T> cycle(key: String, option: GameOption<T>, values: List<T>, label: (T) -> String): ButtonElement {
        val caption = tr(key).message
        val button = cycleButton(caption, values, { option.value }, { value -> changed(null) { option.set(value) } }, label)
        refreshers += Pair(button) { button.textElement.text = OptionsSpec.generic(caption, label(option.value), optionLabels) }
        return button
    }

    /** An integer slider over `[min, max]`, its cap re-read on each refresh; [delay] applies 600 ms after the last change, [off] reads OFF at 0. */
    private fun mapped(key: String, min: Int, max: () -> Int, get: () -> Int, set: (Int) -> Unit, delay: Boolean = false, off: Boolean = false, percent: Boolean = false, active: () -> Boolean = { true }, label: (Int) -> String): SliderElement {
        lateinit var slider: SliderElement
        slider = intSlider(tr(key).message, min, max(), get(), {
            val caption = tr(key).message
            when {
                off && it == 0 -> OptionsSpec.off(caption, optionLabels)
                percent -> optionLabels.tr("options.percent_value", caption, label(it))
                else -> OptionsSpec.generic(caption, label(it), optionLabels)
            }
        }, stored = if (delay) null else get) {
            if (refreshing) return@intSlider
            if (delay) delayed(key) { set(it); refresh() } else changed(slider) { set(it) }
        }
        refreshers += Pair(slider) {
            val top = max()
            if (!isPending(key)) slider.range(min.toDouble(), top.toDouble(), min + VideoOptionsSpec.sliderPosition(get().coerceIn(min, top), min, top) * (top - min))
            slider.disabled = !active()
        }
        if (!delay) slider.onRelease = { refresh() }
        return slider
    }

    /** Chunk Fade, whole twentieths of a second over 0..2 s, its texts holding the caption, applied at once and snapped back on release. */
    private fun chunkFade(): SliderElement {
        fun current() = Math.round(options.chunkSectionFadeInTime.value * 20.0).toInt()
        lateinit var slider: SliderElement
        slider = intSlider("", 0, 40, current(), { OptionsSpec.chunkFade(it / 20.0, optionLabels) }, { current() }) {
            if (!refreshing) changed(slider) { options.chunkSectionFadeInTime.set(it / 20.0) }
        }
        refreshers += Pair(slider) { slider.value = current().let { VideoOptionsSpec.sliderPosition(it.coerceIn(0, 40), 0, 40) * 40 } }
        slider.onRelease = { refresh() }
        return slider
    }

    /** FOV Effects, a scale from 0 to 1 stored as the square of the slider position (rendering/camera rules 23 and 24, Data and identifiers). */
    private fun fovEffects(): SliderElement {
        val caption = tr("options.fovEffectScale").message
        lateinit var slider: SliderElement
        slider = SliderElement(guiRenderer, caption, 0.0, 1.0, VideoOptionsSpec.quadraticSlider(options.fovEffectScale.value), { OptionsSpec.percentOrOff(caption, options.fovEffectScale.value, optionLabels) }) {
            if (!refreshing) changed(slider) { options.fovEffectScale.set(VideoOptionsSpec.quadraticValue(it)) }
        }
        refreshers += Pair(slider) { slider.value = VideoOptionsSpec.quadraticSlider(options.fovEffectScale.value) }
        slider.onRelease = { refresh() }
        return slider
    }

    /** The exclusive fullscreen mode: the monitor's video modes, −1 being the current desktop mode; applied when the screen closes. */
    private fun resolution(): SliderElement {
        val caption = tr("options.fullscreen.exclusive.mode").message
        fun current(): Int = options.fullscreenResolution.mode()?.let { mode -> modes.indexOfFirst { it.matches(mode) } } ?: -1
        val slider = intSlider(caption, -1, maxOf(modes.size - 1, -1), current(), {
            OptionsSpec.generic(caption, when {
                modes.isEmpty() -> tr("options.fullscreen.unavailable").message
                it < 0 -> tr("options.fullscreen.current").message
                else -> modes[it].let { mode -> tr("options.fullscreen.entry", mode.width, mode.height, mode.refreshRate, mode.red + mode.green + mode.blue).message }
            }, optionLabels)
        }, { current() }) { index -> options.fullscreenResolution.set(modes.getOrNull(index)?.let { FullscreenResolutionOption.VideoMode(it.width, it.height, it.red, it.green, it.blue, it.refreshRate.toFloat()).write() }) }
        slider.disabled = modes.isEmpty()
        return slider
    }

    /** The graphics preset, a 4-stop slider; Fast, Fancy and Fabulous overwrite the options they cover (statement 41). */
    private fun preset(): SliderElement {
        val caption = tr("options.graphics.preset").message
        fun index() = PRESETS.indexOf(options.graphicsPreset.value).coerceAtLeast(0)
        lateinit var slider: SliderElement
        slider = SliderElement(guiRenderer, caption, 0.0, 1.0, OptionsSpec.toEnumSlider(index(), PRESETS.size).toDouble(), { OptionsSpec.generic(caption, tr("options.graphics.${PRESETS[OptionsSpec.fromEnumSlider(it.toFloat(), PRESETS.size)]}").message, optionLabels) }) {
            val preset = PRESETS[OptionsSpec.fromEnumSlider(it.toFloat(), PRESETS.size)]
            if (preset == options.graphicsPreset.value) return@SliderElement
            changed(slider) { options.applyPreset(preset, guiRenderer.context.system.anisotropyQuirk) }
        }
        refreshers += Pair(slider) { slider.value = OptionsSpec.toEnumSlider(index(), PRESETS.size).toDouble() }
        slider.discreteStep = { value, forward -> OptionsSpec.stepEnum(value, PRESETS.size, forward) }
        slider.onRelease = { refresh() }
        return slider
    }

    override fun onClose() {
        super.onClose()
        if (options.fullscreenResolution.value != resolution) window.refreshFullscreen()
        if (textureState() != textures) PackService.reload()
    }

    override fun onScroll(position: Vec2f, scrollOffset: Vec2f): Boolean {
        if (scrollOffset.y != 0.0f && guiRenderer.context.input.isKeyDown(ModifierKeys.shortcut())) {
            VideoOptionsSpec.guiScaleStep(options.guiScale.value, options.maxGuiScale(), sign(scrollOffset.y).toInt())?.let { changed(null) { options.guiScale.set(it) }; scrollTo(0.0); return true }
        }
        return super.onScroll(position, scrollOffset)
    }

    companion object : GUIBuilder<LayoutedGUIElement<VideoSettingsMenu>> {
        private const val ANISOTROPIC = 2
        private val PRESETS = listOf(GameOptions.FAST, GameOptions.FANCY, GameOptions.FABULOUS, GameOptions.CUSTOM)
        private val CHUNK_BUILDER = listOf("none", "byPlayer", "nearby")
        private val PARTICLES = listOf("all", "decreased", "minimal")
        private val FILTERING = listOf("none", "rgss", "anisotropic")

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<VideoSettingsMenu> {
            return LayoutedGUIElement(VideoSettingsMenu(guiRenderer))
        }
    }
}
