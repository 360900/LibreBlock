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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import de.bixilon.kmath.vec.vec2.f.Vec2f
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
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
import org.libreblock.protocol.packets.c2s.play.DebugSubscriptionRequestC2SP
import org.libreblock.protocol.packets.c2s.play.PingC2SP
import org.libreblock.util.Initializable
import java.util.Locale
import kotlin.math.roundToLong

/** Frame, tick, ping and bandwidth charts of the debug overlay (spec ui/hud statements 78a and 79). */
class DebugChartsElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable, Initializable {
    private val session = context.requireSession()
    private val samples = session.debugSamples
    val toggles = HudSpec.ChartToggles()
    private var lastFrame = 0L
    private var subscribed = false

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun postInit() {
        register("debug_chart_profiler", KeyCodes.KEY_1) { toggles.press(HudSpec.Chart.PROFILER, overlayShown) }
        register("debug_chart_fps", KeyCodes.KEY_2) { toggles.press(HudSpec.Chart.FPS, overlayShown) }
        register("debug_chart_network", KeyCodes.KEY_3) { toggles.press(HudSpec.Chart.NETWORK, overlayShown) }
    }

    private fun register(name: String, key: KeyCodes, press: () -> Boolean) {
        context.input.bindings.register(libreblock(name), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(key))) {
            if (press()) debug?.enabled = true
        }
    }

    private val debug get() = guiRenderer.hud?.get(DebugHUDElement)
    private val overlayShown get() = debug?.enabled == true

    override fun drawAsync() {
        val now = System.nanoTime()
        if (lastFrame != 0L) samples.frames += now - lastFrame
        lastFrame = now
        cacheUpToDate = false
    }

    override fun tick() {
        val fps = overlayShown && toggles.fps
        if (fps != subscribed) {
            subscribed = fps
            session.connection.send(DebugSubscriptionRequestC2SP(if (fps) intArrayOf(TICK_TIME_SUBSCRIPTION) else IntArray(0)))
        }
        if (overlayShown && toggles.network) session.connection.send(PingC2SP(System.currentTimeMillis()))
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!overlayShown) return
        val framebuffer = guiRenderer.scaledSize * guiRenderer.guiScale.toFloat()
        val debugScale = HudSpec.debugScale(framebuffer.x.toInt(), framebuffer.y.toInt(), guiRenderer.environment.profiles.gui.hud.debugScale, guiRenderer.guiScale)
        val canvas = if (debugScale > 0) {
            HudCanvas(guiRenderer, offset, consumer, options, debugScale.toFloat() / guiRenderer.guiScale, (framebuffer.x / debugScale).toInt(), (framebuffer.y / debugScale).toInt())
        } else {
            HudCanvas(guiRenderer, offset, consumer, options)
        }
        val width = HudSpec.chartWidth(canvas.width)
        val millisecondsPerTick = 1000.0 / (session.world.tickRate.takeIf { it > 1.0f } ?: 20.0f)
        if (toggles.fps) {
            fpsChart(canvas, 0, width)
            val ticks = samples.ticks.toList()
            if (ticks.isNotEmpty()) tpsChart(canvas, canvas.width - width, width, ticks, millisecondsPerTick)
        }
        if (toggles.network) {
            bandwidthChart(canvas, 0, width)
            pingChart(canvas, canvas.width - width, width)
        }
    }

    private fun window(values: List<Long>, width: Int) = values.drop(values.size - HudSpec.chartWindow(values.size, width))

    private fun frame(canvas: HudCanvas, left: Int, width: Int, values: List<Long>, label: (Long) -> String, bar: (Int, Int) -> Unit): Int {
        val bottom = canvas.height
        val top = bottom - HudSpec.CHART_HEIGHT
        canvas.fill(left, top, left + width, bottom, BACKGROUND)
        for ((index, _) in values.withIndex()) bar(index, left + 1 + index)
        outline(canvas, left, top, width, HudSpec.CHART_HEIGHT)
        if (values.isNotEmpty()) {
            val min = text(label(values.min()) + " min")
            val avg = text(label((values.sum().toDouble() / values.size).roundToLong()) + " avg")
            val max = text(label(values.max()) + " max")
            canvas.text(min, left + 2, top - 9, LABEL)
            canvas.text(avg, left + width / 2 - canvas.width(avg) / 2, top - 9, LABEL)
            canvas.text(max, left + width - canvas.width(max) - 2, top - 9, LABEL)
        }
        return top
    }

    private fun fpsChart(canvas: HudCanvas, left: Int, width: Int) {
        val values = window(samples.frames.toList(), width)
        val bottom = canvas.height
        val top = frame(canvas, left, width, values, { "${(it / 1_000_000.0).roundToLong()} ms" }) { index, x ->
            val millis = values[index] / 1_000_000.0
            canvas.fill(x, bottom - HudSpec.fpsSampleHeight(millis), x + 1, bottom, HudSpec.fpsSampleColor(millis.toFloat()))
        }
        shaded(canvas, "30 fps", left + 1, top + 1)
        shaded(canvas, "60 fps", left + 1, bottom - 29)
        canvas.fill(left, bottom - 30, left + width, bottom - 29, HudCanvas.WHITE)
    }

    private fun tpsChart(canvas: HudCanvas, left: Int, width: Int, all: List<LongArray>, millisecondsPerTick: Double) {
        val ticks = all.drop(all.size - HudSpec.chartWindow(all.size, width))
        val bottom = canvas.height
        val busy = ticks.map { it[TOTAL] - it[IDLE] }
        val top = frame(canvas, left, width, busy, { "${(it / 1_000_000.0).roundToLong()} ms" }) { index, x ->
            val sample = ticks[index]
            val total = sample[TOTAL] / 1_000_000.0
            canvas.fill(x, bottom - HudSpec.tpsSampleHeight(total, millisecondsPerTick), x + 1, bottom, HudSpec.tpsSampleColor(total.toFloat(), millisecondsPerTick.toFloat()))
            var y = bottom
            for ((time, color) in listOf(sample[TICK] to TICK_COLOR, sample[TASKS] to TASKS_COLOR, (sample[TOTAL] - sample[IDLE] - sample[TICK] - sample[TASKS]) to OTHER_COLOR)) {
                val height = HudSpec.tpsSampleHeight(time / 1_000_000.0, millisecondsPerTick)
                canvas.fill(x, y - height, x + 1, y, color)
                y -= height
            }
        }
        shaded(canvas, String.format(Locale.ROOT, "%.1f tps", 1000.0 / millisecondsPerTick), left + 1, top + 1)
    }

    private fun pingChart(canvas: HudCanvas, left: Int, width: Int) {
        val values = window(samples.ping.toList(), width)
        val bottom = canvas.height
        val top = frame(canvas, left, width, values, { "$it ms" }) { index, x ->
            val millis = values[index].toDouble()
            canvas.fill(x, bottom - HudSpec.pingSampleHeight(millis), x + 1, bottom, HudSpec.pingSampleColor(millis.toFloat()))
        }
        shaded(canvas, "500 ms", left + 1, top + 1)
    }

    private fun bandwidthChart(canvas: HudCanvas, left: Int, width: Int) {
        val values = window(samples.bandwidth.toList(), width)
        val bottom = canvas.height
        frame(canvas, left, width, values, { HudSpec.bandwidthLabel(it * 20.0) }) { index, x ->
            canvas.fill(x, bottom - HudSpec.bandwidthSampleHeight(values[index]), x + 1, bottom, HudSpec.bandwidthSampleColor(values[index]))
        }
        for (rate in doubleArrayOf(64.0, 1024.0, 16384.0)) {
            val y = bottom - HudSpec.bandwidthRateHeight(rate)
            shaded(canvas, HudSpec.bandwidthLabel(rate), left + 1, y + 1)
            canvas.fill(left, y, left + width, y + 1, HudCanvas.WHITE)
        }
        shaded(canvas, HudSpec.bandwidthLabel(1048576.0), left + 1, bottom - 60 + 1)
    }

    private fun outline(canvas: HudCanvas, x: Int, y: Int, width: Int, height: Int) {
        canvas.fill(x, y, x + width, y + 1, HudCanvas.WHITE)
        canvas.fill(x, y + height - 1, x + width, y + height, HudCanvas.WHITE)
        canvas.fill(x, y + 1, x + 1, y + height - 1, HudCanvas.WHITE)
        canvas.fill(x + width - 1, y + 1, x + width, y + height - 1, HudCanvas.WHITE)
    }

    private fun shaded(canvas: HudCanvas, label: String, x: Int, y: Int) {
        val text = text(label)
        canvas.fill(x, y, x + canvas.width(text) + 1, y + 9, BACKGROUND)
        canvas.text(text, x + 1, y + 1, LABEL, false)
    }

    private fun text(text: String): ChatComponent = TextComponent(text)

    companion object : HUDBuilder<LayoutedGUIElement<DebugChartsElement>> {
        override val identifier = libreblock("debug_charts")
        private const val BACKGROUND = 0x90505050.toInt()
        private const val LABEL = 0xFFE0E0E0.toInt()
        private const val TICK_COLOR = 0xFF991111.toInt()
        private const val TASKS_COLOR = 0xFFBA995F.toInt()
        private const val OTHER_COLOR = 0xFF5F0E8C.toInt()
        private const val TOTAL = 0
        private const val TICK = 1
        private const val TASKS = 2
        private const val IDLE = 3
        private const val TICK_TIME_SUBSCRIPTION = 0

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<DebugChartsElement> {
            return LayoutedGUIElement(DebugChartsElement(guiRenderer))
        }
    }
}
