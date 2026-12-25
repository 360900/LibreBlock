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
import org.libreblock.data.debug.DebugSamples
import org.libreblock.data.debug.DebugSubscriber
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.ResourceLocation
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
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.renderer.drawable.AsyncDrawable
import org.libreblock.protocol.packets.c2s.play.PingC2SP
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.util.Initializable
import java.util.Locale
import kotlin.math.roundToLong

/** Frame, tick, ping, bandwidth and profiler pie charts of the debug overlay (spec ui/hud statements 78a and 79, spec ui/debug-overlay Behavior 5). */
class DebugChartsElement(guiRenderer: GUIRenderer) : Element(guiRenderer), LayoutedElement, AsyncDrawable, Initializable {
    private val session = context.requireSession()
    private val samples = session.debugSamples
    val toggles = HudSpec.ChartToggles()
    var profilerPath = "root"
        private set
    private var drawnSnapshot: Map<String, Long> = emptyMap()

    override val layoutOffset: Vec2f get() = Vec2f.EMPTY

    override fun postInit() {
        register(BindingsManager.DEBUG_CHART_PROFILER, KeyCodes.KEY_1) { toggles.press(HudSpec.Chart.PROFILER, overlayShown) }
        register(BindingsManager.DEBUG_CHART_FPS, KeyCodes.KEY_2) { toggles.press(HudSpec.Chart.FPS, overlayShown) }
        register(BindingsManager.DEBUG_CHART_NETWORK, KeyCodes.KEY_3) { toggles.press(HudSpec.Chart.NETWORK, overlayShown) }
        register(BindingsManager.DEBUG_LIGHTMAP, KeyCodes.KEY_4) { context.debug.toggleLightmap(); false }
    }

    internal fun navigate(code: KeyCodes) {
        val digit = digit(code) ?: return
        if (drawnSnapshot.isEmpty() || !pieShown) return
        val children = HudSpec.profilerNode(drawnSnapshot, profilerPath).children
        profilerPath = HudSpec.profilerNavigate(profilerPath, digit, children)
        cacheUpToDate = false
    }

    private fun register(name: ResourceLocation, key: KeyCodes, press: () -> Boolean) {
        context.input.bindings.register(name, KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(key))) {
            if (context.input.debugCrash.suppressing()) return@register
            if (press()) context.debug.overlayVisible = true
            cacheUpToDate = false
        }
    }

    private val overlayShown get() = context.debug.overlayVisible

    private var drawn = false

    override fun drawAsync() {
        val shown = overlayShown && (toggles.fps || toggles.network || toggles.profiler)
        if (shown || drawn) cacheUpToDate = false // also once after turning them off, to clear them
        drawn = shown
    }

    /** The pie is part of this element's output: the overlay shows, at least one entry is enabled and the profiler chart is on. */
    private val pieShown get() = overlayShown && toggles.profiler && context.debug.enabled().isNotEmpty()

    /**
     * Called by the HUD every frame with whether one of its stages draws this element.
     * Frame profiling for the pie runs only while the pie is really drawn; otherwise the snapshot is dropped and digit keys have no children to pick.
     */
    fun updateProfiler(drawn: Boolean) {
        val active = drawn && pieShown && !context.heavyThrottled
        if (!active) drawnSnapshot = emptyMap()
        context.profilerPieActive = active
    }

    /** Whether the tick chart or the tick time of a hosted world's server entry shows; an always on entry shows without the overlay. */
    private val tickTimeShown get() = (overlayShown && toggles.fps) || (SingleplayerSessions.manager(session) != null && context.debug.isEnabled(DebugEntries.TPS))

    override fun tick() {
        session.requestDebugSubscription(DebugSubscriber.TICK_TIME, tickTimeShown)
        if (overlayShown && toggles.network) session.connection.send(PingC2SP(DebugSamples.millis()))
    }

    override fun forceSilentApply() {
        _size = guiRenderer.scaledSize
        cacheUpToDate = false
    }

    override fun forceRender(offset: Vec2f, consumer: GuiVertexConsumer, options: GUIVertexOptions?) {
        if (!overlayShown || context.debug.enabled().isEmpty()) return
        val canvas = DebugHUDElement.canvas(guiRenderer, offset, consumer, options)
        val width = HudSpec.chartWidth(canvas.width)
        val millisecondsPerTick = session.world.ticks.millisPerTick.toDouble()
        if (toggles.fps) {
            fpsChart(canvas, 0, width)
            val ticks = samples.ticks.toList()
            if (ticks.isNotEmpty()) tpsChart(canvas, canvas.width - width, width, ticks, millisecondsPerTick)
        }
        if (toggles.network) {
            if (SingleplayerSessions.manager(session) == null) bandwidthChart(canvas, 0, width)
            pingChart(canvas, canvas.width - width, width)
        }
        if (toggles.profiler) {
            profilerPie(canvas)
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
        val limit = context.framerateLimit
        if (limit in 1..250) {
            val y = bottom - HudSpec.fpsSampleHeight(1000.0 / limit) - 1
            canvas.fill(left, y, left + width, y + 1, LIMIT_COLOR)
        }
    }

    private fun tpsChart(canvas: HudCanvas, left: Int, width: Int, all: List<LongArray>, millisecondsPerTick: Double) {
        val ticks = all.drop(all.size - HudSpec.chartWindow(all.size, width))
        val bottom = canvas.height
        val busy = ticks.map { it.value(TOTAL) - it.value(IDLE) }
        val top = frame(canvas, left, width, busy, { "${(it / 1_000_000.0).roundToLong()} ms" }) { index, x ->
            val sample = ticks[index]
            val total = sample.value(TOTAL) / 1_000_000.0
            canvas.fill(x, bottom - HudSpec.tpsSampleHeight(total, millisecondsPerTick), x + 1, bottom, HudSpec.tpsSampleColor(total.toFloat(), millisecondsPerTick.toFloat()))
            var y = bottom
            for ((time, color) in listOf(sample.value(TICK) to TICK_COLOR, sample.value(TASKS) to TASKS_COLOR, (sample.value(TOTAL) - sample.value(IDLE) - sample.value(TICK) - sample.value(TASKS)) to OTHER_COLOR)) {
                val height = HudSpec.tpsSampleHeight(time / 1_000_000.0, millisecondsPerTick)
                if (height > 0) {
                    canvas.fill(x, y - height, x + 1, y, color)
                    y -= height
                }
            }
        }
        shaded(canvas, String.format(Locale.ROOT, "%.1f tps", 1000.0 / millisecondsPerTick), left + 1, top + 1)
    }

    private fun profilerPie(canvas: HudCanvas) {
        val snapshot = context.profilerSnapshot
        drawnSnapshot = snapshot
        if (snapshot.isEmpty()) return
        val node = HudSpec.profilerNode(snapshot, profilerPath)
        val globalText = HudSpec.profilerPercent(node.header)
        val globalComponent = text(globalText)
        val prefixWidth = canvas.width(text("[0] "))
        val firstLineMax = (260 - canvas.width(globalComponent) - 5 - prefixWidth).coerceAtLeast(20)
        val nameLines = HudSpec.profilerNameLines(profilerPath, firstLineMax) { canvas.width(text(it)) }
        val offset = HudSpec.profilerOffset(toggles.fps, toggles.network)
        val layout = HudSpec.profilerLayout(canvas.width, canvas.height, offset, node.children.size, nameLines.size)

        canvas.fill(layout.left - 5, layout.panelTop, layout.right + 5, layout.panelBottom, BACKGROUND)

        val cx = layout.centreX.toFloat()
        val cy = layout.centreY.toFloat()
        var start = 0.0
        for (child in node.children) {
            val points = HudSpec.profilerSlice(start, child.local)
            val skirt = HudSpec.profilerSkirtColor(HudSpec.profilerColor(child.name))
            for (i in 0 until points.size - 1) {
                val (x0, y0) = points[i]
                val (x1, y1) = points[i + 1]
                if (!HudSpec.profilerSkirt(y0, y1)) continue
                canvas.quad(
                    cx + x0.toFloat(), cy + y0.toFloat(),
                    cx + x1.toFloat(), cy + y1.toFloat(),
                    cx + x1.toFloat(), cy + y1.toFloat() + 10.0f,
                    cx + x0.toFloat(), cy + y0.toFloat() + 10.0f,
                    skirt,
                )
            }
            start += child.local
        }
        start = 0.0
        for (child in node.children) {
            val points = HudSpec.profilerSlice(start, child.local)
            val color = HudSpec.profilerColor(child.name)
            for (i in 0 until points.size - 1) {
                val (x0, y0) = points[i]
                val (x1, y1) = points[i + 1]
                canvas.triangle(cx, cy, cx + x0.toFloat(), cy + y0.toFloat(), cx + x1.toFloat(), cy + y1.toFloat(), color)
            }
            start += child.local
        }

        val prefix = if (profilerPath == "root" || profilerPath == HudSpec.UNSPECIFIED) "" else "[0] "
        for ((index, line) in nameLines.withIndex()) {
            val x = if (index == 0) layout.left else layout.left + prefixWidth + 10
            val content = if (index == 0) prefix + line else line
            canvas.text(text(content), x, layout.nameTop + index * 9, HudCanvas.WHITE)
        }
        canvas.text(globalComponent, layout.right - canvas.width(globalComponent), layout.nameTop, HudCanvas.WHITE)

        for ((index, child) in node.children.withIndex()) {
            val y = layout.childTop + index * 9
            val color = HudSpec.profilerColor(child.name)
            val name = text(HudSpec.profilerPrefix(index, child.name) + child.name)
            val local = text(HudSpec.profilerPercent(child.local))
            val global = text(HudSpec.profilerPercent(child.global))
            canvas.text(name, layout.left, y, color)
            canvas.text(local, layout.right - 50 - canvas.width(local), y, color)
            canvas.text(global, layout.right - canvas.width(global), y, color)
        }
    }

    private fun LongArray.value(index: Int) = getOrElse(index) { 0L }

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
        private const val LIMIT_COLOR = 0xFF00FFFF.toInt()
        private const val TICK_COLOR = 0xFF991111.toInt()
        private const val TASKS_COLOR = 0xFFBA995F.toInt()
        private const val OTHER_COLOR = 0xFF5F0E8C.toInt()
        private const val TOTAL = 0
        private const val TICK = 1
        private const val TASKS = 2
        private const val IDLE = 3
        fun digit(code: KeyCodes): Int? = when (code) {
            KeyCodes.KEY_0, KeyCodes.KEY_KP_0 -> 0
            KeyCodes.KEY_1, KeyCodes.KEY_KP_1 -> 1
            KeyCodes.KEY_2, KeyCodes.KEY_KP_2 -> 2
            KeyCodes.KEY_3, KeyCodes.KEY_KP_3 -> 3
            KeyCodes.KEY_4, KeyCodes.KEY_KP_4 -> 4
            KeyCodes.KEY_5, KeyCodes.KEY_KP_5 -> 5
            KeyCodes.KEY_6, KeyCodes.KEY_KP_6 -> 6
            KeyCodes.KEY_7, KeyCodes.KEY_KP_7 -> 7
            KeyCodes.KEY_8, KeyCodes.KEY_KP_8 -> 8
            KeyCodes.KEY_9, KeyCodes.KEY_KP_9 -> 9
            else -> null
        }

        override fun build(guiRenderer: GUIRenderer): LayoutedGUIElement<DebugChartsElement> {
            return LayoutedGUIElement(DebugChartsElement(guiRenderer))
        }
    }
}
