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

package org.libreblock.gui.rendering.gui.hud.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.data.debug.DebugSamples
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptions
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatLog
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.ChatTag
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.DebugSide
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.PitchDirection
import kotlin.math.PI
import kotlin.math.sign
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Test vectors of spec ui/hud not covered by [HudSpecTest]. */
class HudSpecVectorsTest {

    @Test
    fun `heart sprites and blinking after damage`() {
        val tracker = HudSpec.HealthTracker()
        tracker.tick(99, 20, false, 2000)
        tracker.tick(100, 16, true, 2050)
        assertEquals(120, tracker.blinkDeadline)
        assertEquals(20, tracker.displayed)
        assertTrue(HudSpec.blink(120, 103))
        assertFalse(HudSpec.blink(120, 101))
        assertEquals("hud/heart/container_blinking", HudSpec.containerSprite(false, true))
        assertEquals("hud/heart/full", HudSpec.heartSprite("", false, false, false))
        assertEquals("hud/heart/full_blinking", HudSpec.heartSprite("", false, false, true))
    }

    @Test
    fun `health timer syncs after more than one second`() {
        val tracker = HudSpec.HealthTracker()
        tracker.tick(0, 0, false, 0)
        tracker.tick(0, 20, true, 0)
        for (now in 50L..1000L step 50) tracker.tick(now / 50, 20, false, now)
        assertEquals(0, tracker.displayed)
        tracker.tick(21, 20, false, 1050)
        assertEquals(20, tracker.displayed)
        tracker.tick(22, 16, false, 1100)
        for (now in 1150L..2050L step 50) tracker.tick(now / 50, 16, false, now)
        assertEquals(20, tracker.displayed)
        tracker.tick(42, 16, false, 2100)
        assertEquals(16, tracker.displayed)
    }

    @Test
    fun `experience level and contextual bar`() {
        assertEquals(505, HudSpec.levelY(540))
        assertEquals(0xFF80FF20.toInt(), HudSpec.LEVEL_COLOR)
        assertEquals(HudSpec.ContextualBar.EXPERIENCE, HudSpec.contextualBar(false, false, true, false, false))
        assertEquals(HudSpec.ContextualBar.JUMP, HudSpec.contextualBar(false, true, true, false, false))
        assertEquals(HudSpec.ContextualBar.LOCATOR, HudSpec.contextualBar(true, false, true, false, false))
    }

    @Test
    fun `jump bar cooldown`() {
        assertEquals(HudSpec.ContextualBar.JUMP, HudSpec.contextualBar(true, true, true, HudSpec.jumpActive(0.0f, 3), false))
        assertEquals(HudSpec.ContextualBar.LOCATOR, HudSpec.contextualBar(true, true, true, HudSpec.jumpActive(0.0f, 0), false))
        assertEquals(HudSpec.ContextualBar.JUMP, HudSpec.contextualBar(true, true, true, HudSpec.jumpActive(0.5f, 0), false))
        assertEquals(91, HudSpec.jumpProgress(0.5f, 0))
        assertEquals(0, HudSpec.jumpProgress(0.0f, 0))
        assertEquals(null, HudSpec.jumpProgress(0.5f, 1))
    }

    @Test
    fun `azimuth locator dot and horizon arrows`() {
        val angle = HudSpec.azimuthAngle((PI / 2).toFloat())
        assertEquals(90.0f, angle, 0.001f)
        val yaw = HudSpec.yawAngle(angle, 60.0f)
        assertEquals(30.0f, yaw, 0.001f)
        assertEquals(519, HudSpec.locatorDotX(960, yaw))
        assertEquals("default_3", HudSpec.styleSprite(HudSpec.DEFAULT_STYLE, Float.POSITIVE_INFINITY))
        assertEquals(PitchDirection.UP, HudSpec.horizonDirection(40.0f, 70.0f))
        assertEquals(PitchDirection.NONE, HudSpec.horizonDirection(30.0f, 70.0f))
        assertEquals(PitchDirection.DOWN, HudSpec.horizonDirection(-40.0f, 70.0f))
    }

    @Test
    fun `position waypoint angles and distances`() {
        val angle = HudSpec.waypointAngle(-5.5, -5.5)
        assertEquals(-45.0f, angle, 0.01f)
        assertEquals(411, HudSpec.locatorDotX(960, HudSpec.yawAngle(angle, 0.0f)))
        assertEquals(540, HudSpec.locatorDotX(960, HudSpec.yawAngle(angle, -90.0f)))
        assertFalse(HudSpec.locatorVisible(HudSpec.yawAngle(angle, 90.0f)))
        val distance = HudSpec.waypointDistance(-5.5, 0.5, -5.5)
        assertEquals(7.79f, distance, 0.01f)
        assertEquals("default_0", HudSpec.styleSprite(HudSpec.DEFAULT_STYLE, distance))

        val eye = HudSpec.waypointAngle(-5.5, -7.5)
        assertEquals(-36.25f, eye, 0.01f)
        assertEquals(423, HudSpec.locatorDotX(960, eye))

        val chunk = HudSpec.waypointAngle(-40.5, -8.5)
        assertEquals(-78.15f, chunk, 0.01f)
        assertEquals(11.85f, HudSpec.yawAngle(chunk, -90.0f), 0.01f)
        assertEquals(493, HudSpec.locatorDotX(960, HudSpec.yawAngle(chunk, -90.0f)))
        assertEquals(41.38f, HudSpec.waypointDistance(-40.5, -0.2, -8.5), 0.01f)
    }

    @Test
    fun `empty waypoint and pitch directions`() {
        assertTrue(HudSpec.locatorVisible(Float.NaN))
        assertEquals(476, HudSpec.locatorDotX(960, Float.NaN))
        assertEquals(PitchDirection.DOWN, HudSpec.pitchDirection(-1.5, 0.9))
        assertEquals(PitchDirection.NONE, HudSpec.pitchDirection(0.5, 0.9))
        assertEquals(PitchDirection.UP, HudSpec.pitchDirection(0.5, 1.2))
        assertEquals(PitchDirection.DOWN, HudSpec.pitchDirection(1.5, 1.2))
        assertEquals(PitchDirection.NONE, HudSpec.pitchDirection(0.0, 1.2))
    }

    @Test
    fun `effect slots and order`() {
        assertEquals(listOf(HudSpec.EffectSlot(935, 1), HudSpec.EffectSlot(910, 1), HudSpec.EffectSlot(935, 27)), HudSpec.effectSlots(960, false, listOf(true, true, false)))
        val a = HudSpec.EffectKey(ambient = true, infinite = false, duration = 100, color = 10)
        val b = HudSpec.EffectKey(ambient = true, infinite = false, duration = 200, color = 5)
        assertEquals(listOf(a, b), listOf(b, a).sortedWith(HudSpec.EFFECT_ORDER).reversed())
        assertEquals(listOf(HudSpec.EffectSlot(935, 1), HudSpec.EffectSlot(910, 1)), HudSpec.effectSlots(960, false, listOf(true, true)))
    }

    @Test
    fun `nine boss bars fit`() {
        assertEquals(listOf(12, 31, 50, 69, 88, 107, 126, 145, 164), (0 until HudSpec.bossBarCount(540)).map { HudSpec.bossBarY(it) })
    }

    @Test
    fun `title state timers`() {
        val state = HudSpec.TitleState<String>()
        state.title("a")
        assertEquals(100, state.timer)
        state.subtitle("b")
        assertEquals("a", state.title)
        state.times(-1, 10, -1)
        assertEquals(40, state.timer)
        repeat(40) { state.tick() }
        assertNull(state.title)
        assertNull(state.subtitle)
        state.title("c")
        state.clear()
        assertEquals(0, state.timer)
        assertNull(state.title)
    }

    @Test
    fun `text backdrop of the action bar`() {
        assertEquals(0x7F000000, HudSpec.background(false, 0.5f, 0.0f))
        assertEquals(0, HudSpec.background(true, 0.5f, 0.0f))
        assertEquals(0x7F000000, HudSpec.textBackdrop(0x7F000000, 0xFFFFFFFF.toInt()))
        assertEquals(0x3F000000, HudSpec.textBackdrop(0x7F000000, HudSpec.actionBarAlpha(10.0f, 0.0f) shl 24 or 0xFFFFFF))
        assertEquals(0x80000000.toInt(), HudSpec.chatInputBackground(true, 0.5f))
        assertEquals(0x7F000000, HudSpec.chatInputBackground(false, 0.5f))
        assertEquals(0xCC000000.toInt(), HudSpec.background(true, 0.5f, 0.8f))
    }

    @Test
    fun `selected item name`() {
        assertEquals(481, HudSpec.selectedNameY(540, true))
        assertEquals(495, HudSpec.selectedNameY(540, false))
        val name = HudSpec.SelectedName<Pair<String, String>>()
        val same = { a: Pair<String, String>, b: Pair<String, String> -> a == b }
        name.tick("A" to "X", same, 1.0f)
        assertEquals(40, name.timer)
        name.tick("A" to "X", same, 1.0f)
        assertEquals(39, name.timer)
        name.tick("B" to "X", same, 1.0f)
        assertEquals(40, name.timer)
        name.tick(null, same, 1.0f)
        assertEquals(0, name.timer)
    }

    @Test
    fun `chat geometry at scale one and two`() {
        assertEquals(500, HudSpec.chatBottom(540, 1.0f))
        assertEquals(320, HudSpec.chatMaxWidth(320, 1.0f))
        assertEquals(8, HudSpec.chatTextOffset(0.0f))
        assertEquals(1.0f, HudSpec.chatTextOpacity(1.0f), 0.0001f)
        assertEquals(0x7F, HudSpec.chatChannel(HudSpec.chatFade(180) * 0.5f))
        assertEquals(10, 90 / HudSpec.chatLineHeight(0.0f))
        assertEquals(20, 180 / HudSpec.chatLineHeight(0.0f))

        assertEquals(160, HudSpec.chatMaxWidth(320, 2.0f))
        assertEquals(250, HudSpec.chatBottom(540, 2.0f))
        assertEquals(344.0f, (160 + 8 + 4) * 2.0f)
        assertEquals(484, (HudSpec.chatBottom(540, 2.0f) - HudSpec.chatTextOffset(0.0f)) * 2)
    }

    @Test
    fun `chat scrollbar colours`() {
        val colors = HudSpec.chatScrollbarColors(5, 180, 30, 500, false)
        assertEquals(96, colors.alpha)
        assertEquals((96 shl 24) or 3355562, colors.color)
        assertEquals((96 shl 24) or 13421772, colors.edge)
        assertEquals((96 shl 24) or 13382451, HudSpec.chatScrollbarColors(5, 180, 30, 500, true).color)
    }

    @Test
    fun `chat modified tag`() {
        assertEquals(0x606060, ChatTag.MODIFIED.indicator)
        assertEquals("icon/chat_modified", ChatTag.MODIFIED.icon)
        assertEquals(15, ChatTag.MODIFIED.splitReduction)
        assertEquals(0, ChatTag.SYSTEM.splitReduction)
        assertEquals(0xFF606060.toInt(), (HudSpec.chatChannel(1.0f) shl 24) or ChatTag.MODIFIED.indicator)
    }

    @Test
    fun `chat visibility filter`() {
        val log = ChatLog<String, String> { listOf(it.message) }
        log.rebuild(ChatLog.Visibility.SYSTEM)
        log.add("player", ChatLog.Source.PLAYER, null, 0)
        log.add("system", ChatLog.Source.SERVER_SYSTEM, ChatTag.SINGLE_PLAYER_SYSTEM, 0)
        assertEquals(listOf("system"), log.lines.map { it.content })
        assertEquals(0xD0D0D0, log.lines.first().entry.tag!!.indicator)
        log.rebuild(ChatLog.Visibility.FULL)
        assertEquals(listOf("system"), log.lines.map { it.content })
        log.rebuild(ChatLog.Visibility.HIDDEN)
        assertTrue(log.lines.isEmpty())
        log.rebuild(ChatLog.Visibility.FULL)
        assertEquals(listOf("system"), log.lines.map { it.content })
    }

    @Test
    fun `chat keeps scrolled lines in place and caps at one hundred`() {
        val log = ChatLog<String, String> { listOf(it.message + "1", it.message + "2") }
        repeat(20) { log.add("m$it", ChatLog.Source.SERVER_SYSTEM, null, 0) }
        log.focused = true
        log.scroll(5, 20)
        log.add("new", ChatLog.Source.SERVER_SYSTEM, null, 0)
        assertEquals(7, log.scroll)
        assertTrue(log.newMessages)
        log.scroll(-7, 20)
        assertFalse(log.newMessages)
        repeat(100) { log.add("x$it", ChatLog.Source.SERVER_SYSTEM, null, 0) }
        assertEquals(100, log.messages.size)
        assertEquals(100, log.lines.size)
        assertEquals("x992", log.lines.first().content)
        assertTrue(log.lines.first().last)
    }

    @Test
    fun `restricted prompt clipping`() {
        val text = "x".repeat(100)
        val width = { it: String -> it.length * 4 }
        val clipped = HudSpec.clipPrompt(text, 320, 9, width)!!
        assertEquals(77, clipped.length)
        assertTrue(width(clipped) <= 311)
        assertNull(HudSpec.clipPrompt("short", 320, 9, width))
    }

    @Test
    fun `debug chart placement and scale`() {
        assertEquals(242, HudSpec.chartWidth(960))
        assertEquals(718, 960 - HudSpec.chartWidth(960))
        assertEquals(1, HudSpec.debugScale(1920, 1080, 1, 2))
        assertEquals(1917, HudSpec.debugGroupX(DebugSide.RIGHT, 1920, 100) + 100)
    }

    @Test
    fun `chart sample heights and guides`() {
        assertEquals(29, HudSpec.fpsSampleHeight(16.0))
        assertEquals(511, 540 - HudSpec.fpsSampleHeight(16.0))
        assertEquals(509, 540 - HudSpec.fpsSampleHeight(1000.0 / 60.0) - 1)
        assertEquals(72, HudSpec.tpsSampleHeight(60.0, 50.0))
        assertEquals(36, HudSpec.tpsSampleHeight(30.0, 50.0))
        assertEquals(6, HudSpec.tpsSampleHeight(5.0, 50.0))
        assertEquals(6, HudSpec.tpsSampleHeight(60.0 - 20.0 - 30.0 - 5.0, 50.0))
        assertEquals(0xFFFF6600.toInt(), HudSpec.tpsSampleColor(60.0f, 50.0f))
        assertEquals(30, HudSpec.pingSampleHeight(250.0))
        assertEquals(listOf(522, 510, 498), listOf(64.0, 1024.0, 16384.0).map { 540 - HudSpec.bandwidthRateHeight(it) })
        assertEquals(30080.0 / 20.0, 1504.0)
        assertEquals(240, HudSpec.chartWindow(240, 242))
        assertEquals(100, HudSpec.chartWindow(100, 213))
        assertEquals(211, HudSpec.chartWindow(240, 213))
        assertEquals(0, HudSpec.chartWindow(0, 213))
    }

    @Test
    fun `chart toggles`() {
        val toggles = HudSpec.ChartToggles()
        toggles.press(HudSpec.Chart.NETWORK, false)
        assertTrue(toggles.press(HudSpec.Chart.FPS, false))
        assertTrue(toggles.fps)
        assertFalse(toggles.network)
        assertTrue(toggles.press(HudSpec.Chart.NETWORK, true))
        assertTrue(toggles.network)
        assertFalse(toggles.fps)
        assertTrue(toggles.press(HudSpec.Chart.FPS, true))
        assertFalse(toggles.press(HudSpec.Chart.FPS, true))
        assertFalse(toggles.fps)
    }

    @Test
    fun `debug groups facts accents and columns`() {
        assertEquals(21, HudSpec.debugGroupWidth(emptyList(), null, listOf(4, 10), listOf(6, 3)))
        assertEquals(6, HudSpec.debugFactNameX(0, 10, 4))
        assertEquals(15, HudSpec.debugFactValueX(0, 10))
        assertContentEquals(intArrayOf(0, 1, 1, 43), HudSpec.debugAccent(DebugSide.LEFT, 960, 2, 40))
        assertContentEquals(intArrayOf(959, 1, 960, 43), HudSpec.debugAccent(DebugSide.RIGHT, 960, 2, 40))
        assertEquals(36, HudSpec.debugGroupHeight(2, 1, true))
        assertEquals(listOf(DebugSide.LEFT, DebugSide.RIGHT, DebugSide.LEFT), HudSpec.debugColumns(listOf(100, 50, 10), listOf(DebugSide.LEFT, DebugSide.RIGHT, null), emptyList(), emptyList(), 540).let { listOf(it[0], it[1], DebugSide.LEFT) })
        assertEquals(DebugSide.RIGHT, HudSpec.debugColumns(listOf(100, 50, 10), listOf(DebugSide.LEFT, DebugSide.RIGHT, null), emptyList(), emptyList(), 540)[2])
        assertEquals(DebugSide.LEFT, HudSpec.debugColumns(listOf(50, 100, 10), listOf(DebugSide.LEFT, DebugSide.RIGHT, null), emptyList(), emptyList(), 540)[2])
        assertEquals(listOf(DebugSide.LEFT, DebugSide.RIGHT, null), HudSpec.debugColumns(listOf(600, 600, 10), listOf(DebugSide.LEFT, null, null), emptyList(), emptyList(), 540))
    }

    @Test
    fun `debug help lines`() {
        val toggles = HudSpec.ChartToggles()
        toggles.press(HudSpec.Chart.FPS, false)
        assertEquals(
            listOf("Debug charts: [F3+1] Profiler hidden; [F3+2] fps + tps visible;", "[F3+3] Ping hidden; [F3+4] Lightmap hidden", "To edit: press [F3+F6]"),
            HudSpec.debugHelpLines("F3", toggles, integratedServer = true, localServer = true, lightmap = false),
        )
        val remote = HudSpec.debugHelpLines("F3", toggles, integratedServer = false, localServer = false, lightmap = false)
        assertTrue(remote[0].contains("[F3+2] fps visible"))
        assertTrue(remote[1].startsWith("[F3+3] Bandwidth + Ping hidden"))
        assertEquals("To edit: press [F6]", HudSpec.debugHelpLines(null, toggles, false, false, false)[2])
    }

    @Test
    fun `tab list hearts`() {
        val hearts = HudSpec.TabHearts(20, 0)
        hearts.update(15, 1)
        assertTrue(hearts.blinking(4))
        assertEquals(20, hearts.displayed)
        assertEquals(8, HudSpec.tabHeartWidth(90, 10))
        assertEquals(3, HudSpec.tabHeartWidth(90, 22))
        assertEquals(0xFF4CB200.toInt(), HudSpec.tabHeartColor(14))
        assertEquals("7.0", HudSpec.tabHalfScore(14))
        assertEquals(0, HudSpec.tabHeartWidth(30, 15000000))
        assertEquals("1.5E7", HudSpec.tabHalfScore(30000000))
    }

    @Test
    fun `sleep timer ramps up and down`() {
        val timer = HudSpec.SleepTimer()
        repeat(150) { timer.tick(true) }
        assertEquals(100, timer.value)
        assertEquals(0xDC101020.toInt(), HudSpec.sleepColor(100.0f))
        timer.tick(false)
        assertEquals(101, timer.value)
        assertEquals((198 shl 24) or 0x101020, HudSpec.sleepColor(101.0f))
        repeat(9) { timer.tick(false) }
        assertEquals(0x101020, HudSpec.sleepColor(timer.value.toFloat()))
        timer.tick(false)
        assertEquals(0, timer.value)
        assertEquals((110 shl 24) or 0x101020, HudSpec.sleepColor(50.0f))
    }

    @Test
    fun `demo expires at game time 120500`() {
        assertEquals(0L, HudSpec.demoTicks(120500))
        assertEquals("01:40:00", HudSpec.demoTime(HudSpec.demoTicks(500), 20))
    }

    @Test
    fun `captions keep their first seen order`() {
        val captions = SoundCaptions<String>()
        val listener = Vec3d(0.0, 0.0, 0.0)
        captions.play("A", Vec3d(1.0, 0.0, 0.0), Double.POSITIVE_INFINITY, false, 0)
        assertTrue(captions.update(3500, 1.0f, listener).isEmpty())
        assertEquals(1, captions.captions.size)
        captions.play("B", Vec3d(2.0, 0.0, 0.0), Double.POSITIVE_INFINITY, false, 4000)
        assertEquals(listOf("B"), captions.update(4000, 1.0f, listener).map { it.first.text })
        captions.play("A", Vec3d(1.0, 0.0, 0.0), Double.POSITIVE_INFINITY, false, 4500)
        assertEquals(listOf("A", "B"), captions.update(4500, 1.0f, listener).map { it.first.text })
    }

    @Test
    fun `captions choose the newest location in range`() {
        val captions = SoundCaptions<String>()
        val listener = Vec3d(0.0, 0.0, 0.0)
        captions.play("A", Vec3d(20.0, 0.0, 0.0), 16.0, false, 0)
        assertTrue(captions.update(0, 1.0f, listener).isEmpty())
        captions.play("A", Vec3d(5.0, 0.0, 0.0), 16.0, false, 10)
        captions.play("A", Vec3d(8.0, 0.0, 0.0), 16.0, false, 10)
        assertEquals(Vec3d(8.0, 0.0, 0.0), captions.update(20, 1.0f, listener).single().second.location)
    }

    @Test
    fun `caption geometry`() {
        val half = (50 + 5 + 5 + 4 + 4) / 2
        assertEquals(34, half)
        assertEquals(924, 960 - half - 2)
        assertEquals(505, 540 - 35)
        assertEquals(953, 924 + half - 5)
        assertEquals(890, 924 - half)
    }

    @Test
    fun `sample logs keep 240 and empty on disconnect`() {
        val samples = DebugSamples()
        repeat(241) { samples.frames += it.toLong() }
        samples.ping += 45
        samples.received.addAndGet(700 + 2 + 800 + 2)
        samples.connectionTick()
        assertEquals(240, samples.frames.size)
        assertEquals(1L, samples.frames.toList().first())
        assertEquals(listOf(1504L), samples.bandwidth.toList())
        samples.disconnect()
        assertEquals(240, samples.frames.size)
        assertEquals(0, samples.ping.size)
        assertEquals(0, samples.bandwidth.size)
        assertEquals(0, samples.ticks.size)
    }

    @Test
    fun `frame log takes one sample per frame end`() {
        val samples = DebugSamples()
        samples.frameEnd(1_000L)
        assertEquals(0, samples.frames.size)
        samples.frameEnd(17_000L)
        samples.frameEnd(60_017_000L)
        assertEquals(listOf(16_000L, 60_000_000L), samples.frames.toList())
    }

    @Test
    fun `spyglass scope square`() {
        assertEquals(HudSpec.Square(345, 135, 615, 405), HudSpec.spyglassSquare(960, 540, HudSpec.SPYGLASS_IDLE))
        val scale = HudSpec.spyglassScale(HudSpec.SPYGLASS_IDLE, 1.0f)
        assertEquals(0.8125f, scale, 0.00001f)
        assertEquals(HudSpec.Square(261, 51, 699, 489), HudSpec.spyglassSquare(960, 540, scale))
    }

    @Test
    fun `fire quads are rotated and translated`() {
        val right = HudSpec.fireQuad(1.0f)
        val left = HudSpec.fireQuad(-1.0f)
        val cos = kotlin.math.cos(Math.toRadians(10.0)).toFloat()
        val sin = kotlin.math.sin(Math.toRadians(10.0)).toFloat()
        assertContentEquals(floatArrayOf(-0.5f * cos + 0.5f * sin + 0.24f, -0.8f, -0.5f * sin - 0.5f * cos), right[0], 0.00001f)
        assertContentEquals(floatArrayOf(0.5f * cos + 0.5f * sin + 0.24f, 0.2f, 0.5f * sin - 0.5f * cos), right[2], 0.00001f)
        assertContentEquals(floatArrayOf(0.5f * cos - 0.5f * sin - 0.24f, 0.2f, -0.5f * sin - 0.5f * cos), left[2], 0.00001f)
        assertEquals(0xE5FFFFFF.toInt(), HudSpec.FIRE_TINT)
    }

    @Test
    fun `fire quads keep the overlay winding so face culling keeps them`() {
        fun area(corners: List<FloatArray>) = corners.indices.sumOf { i ->
            val (x0, y0, z0) = corners[i]
            val (x1, y1, z1) = corners[(i + 1) % corners.size]
            (x0 / -z0 * (y1 / -z1) - x1 / -z1 * (y0 / -z0)).toDouble()
        }
        val overlay = area(listOf(floatArrayOf(-1.0f, -1.0f, -1.0f), floatArrayOf(-1.0f, 1.0f, -1.0f), floatArrayOf(1.0f, 1.0f, -1.0f), floatArrayOf(1.0f, -1.0f, -1.0f)))
        for (side in floatArrayOf(1.0f, -1.0f)) assertEquals(sign(overlay), sign(area(HudSpec.fireQuad(side))))
    }

    private fun assertContentEquals(expected: FloatArray, actual: FloatArray, delta: Float) {
        assertEquals(expected.size, actual.size)
        for (index in expected.indices) assertEquals(expected[index], actual[index], delta)
    }

    @Test
    fun `near plane box and block order`() {
        val box = HudSpec.nearPlaneBox(0.5, 64.5, 0.5, 0.0, 0.0, -1.0, 0.05, 0.1, 0.05)
        assertContentEquals(doubleArrayOf(0.4, 64.45, 0.45, 0.6, 64.55, 0.45), box)
        val blocks = HudSpec.nearPlaneBlocks(doubleArrayOf(15.5, 63.5, -0.5, 16.5, 64.5, 0.5))
        assertEquals(BlockPosition(15, 63, -1), blocks.first())
        assertEquals(listOf(15, 15, 15, 15, 16, 16, 16, 16), blocks.map { it.x })
        assertEquals(BlockPosition(15, 64, -1), blocks[1])
        assertEquals(BlockPosition(15, 63, 0), blocks[2])
        assertEquals(BlockPosition(16, 64, 0), blocks.last())
    }

    private fun assertContentEquals(expected: DoubleArray, actual: DoubleArray) {
        assertEquals(expected.size, actual.size)
        for (index in expected.indices) assertEquals(expected[index], actual[index], 0.000001)
    }

    @Test
    fun `block overlay samples the sprite with both axes reversed`() {
        val corners = listOf(-1.0f to -1.0f, 1.0f to -1.0f, 1.0f to 1.0f, -1.0f to 1.0f)
        val uv = { u: Float, v: Float -> Pair(0.1f + (0.3f - 0.1f) * u, 0.2f + (0.4f - 0.2f) * v) }
        val start = uv(1.0f, 0.0f)
        val end = uv(0.0f, 1.0f)
        val sampled = corners.map { (x, y) -> Pair(if (x < 0) start.first else end.first, if (y < 0) end.second else start.second) }
        assertEquals(listOf(0.3f to 0.4f, 0.1f to 0.4f, 0.1f to 0.2f, 0.3f to 0.2f), sampled)
        assertEquals(0xFF191919.toInt(), HudSpec.BLOCK_OVERLAY_TINT)
    }

    @Test
    fun `water overlay repeats its texture four times reversed`() {
        val cells = HudSpec.repeatCells(HudSpec.waterU(0.0f) + 4.0f, HudSpec.waterU(0.0f))
        assertEquals(4, cells.size)
        assertEquals(listOf(0.0f, 0.25f, 1.0f, 0.0f), cells[0].toList())
        assertEquals(listOf(0.75f, 1.0f, 1.0f, 0.0f), cells[3].toList())
        val shifted = HudSpec.repeatCells(4.5f, 0.5f)
        assertEquals(5, shifted.size)
        assertEquals(listOf(0.0f, 0.125f, 0.5f, 0.0f), shifted[0].toList())
        assertEquals(listOf(0.875f, 1.0f, 1.0f, 0.5f), shifted[4].toList())
        assertTrue(shifted.all { cell -> cell.drop(2).all { it in 0.0f..1.0f } })
    }

    @Test
    fun `water overlay quad lies half a block in front of the hud perspective`() {
        val projection = CameraUtil.perspective((PI / 2.0).toFloat(), 2.0f, 0.05f, 100.0f, false)
        val corner = HudSpec.waterCorner(projection, 1.0f, 1.0f)
        assertEquals(1.0f, corner.x, 1.0E-5f)
        assertEquals(2.0f, corner.y, 1.0E-5f)
        val opposite = HudSpec.waterCorner(projection, -1.0f, -1.0f)
        assertEquals(-1.0f, opposite.x, 1.0E-5f)
        assertEquals(-2.0f, opposite.y, 1.0E-5f)
    }

    @Test
    fun `item cooldown overlay and bar`() {
        assertNull(HudSpec.cooldownOverlay(10, 0.0f))
        assertEquals(Pair(18, 26), HudSpec.cooldownOverlay(10, 0.5f))
        assertEquals(Pair(10, 26), HudSpec.cooldownOverlay(10, 1.0f))
        val bar = HudSpec.itemBar(0, 0, 7, 0x0000FF00)
        assertContentEquals(intArrayOf(2, 13, 15, 15, 0xFF000000.toInt()), bar[0])
        assertContentEquals(intArrayOf(2, 13, 9, 14, 0xFF00FF00.toInt()), bar[1])
    }

    @Test
    fun `blend modes`() {
        assertEquals(0.4f, HudSpec.vignetteBlend(0.8f, 0.5f), 0.00001f)
        assertEquals(0.8f, HudSpec.vignetteBlend(0.8f, 0.0f), 0.00001f)
        assertEquals(0.0f, HudSpec.vignetteBlend(0.8f, 1.0f), 0.00001f)
        assertEquals(0.55f, HudSpec.additiveBlend(0.5f, 0.05f), 0.00001f)
        assertEquals(0.6f, HudSpec.additiveBlend(0.5f, 0.1f), 0.00001f)
        assertEquals(0.75f, HudSpec.invertBlend(0.25f, 1.0f), 0.00001f)
        assertEquals(0xFFFCFCFC.toInt(), HudSpec.vignetteTint(HudSpec.vignetteNext(1.0f, 1.0f)))
    }

    @Test
    fun `profiler pie at root and below`() {
        val separator = HudSpec.PROFILER_SEPARATOR
        val times = mapOf("root" to 100L, "root${separator}render" to 60L, "root${separator}tick" to 20L, "root${separator}render${separator}level" to 30L, "root${separator}render${separator}gui" to 10L)
        val root = HudSpec.profilerNode(times, "root")
        assertEquals(listOf("render", "unspecified", "tick"), root.children.map { it.name })
        assertEquals(listOf("60.00%", "20.00%", "20.00%"), root.children.map { HudSpec.profilerPercent(it.local) })
        assertEquals("100.00%", HudSpec.profilerPercent(root.header))
        assertEquals(listOf("[1] ", "[?] ", "[3] "), root.children.mapIndexed { index, child -> HudSpec.profilerPrefix(index, child.name) })
        assertEquals("root", HudSpec.profilerNavigate("root", 2, root.children))
        assertEquals("root", HudSpec.profilerNavigate("root", 4, root.children))
        assertEquals("root${separator}tick", HudSpec.profilerNavigate("root", 3, root.children))

        val path = HudSpec.profilerNavigate("root", 1, root.children)
        val render = HudSpec.profilerNode(times, path)
        assertEquals("60.00%", HudSpec.profilerPercent(render.header))
        assertEquals(listOf("root.render"), HudSpec.profilerNameLines(path, 1000) { it.length })
        assertEquals(listOf("level", "unspecified", "gui"), render.children.map { it.name })
        assertEquals(listOf("50.00%", "33.33%", "16.67%"), render.children.map { HudSpec.profilerPercent(it.local) })
        assertEquals(listOf("30.00%", "20.00%", "10.00%"), render.children.map { HudSpec.profilerPercent(it.global) })
        assertEquals("root", HudSpec.profilerNavigate(path, 0, render.children))
        assertEquals("root", HudSpec.profilerNavigate("root", 0, root.children))
    }

    @Test
    fun `profiler pie layout and slices`() {
        val separator = HudSpec.PROFILER_SEPARATOR
        val node = HudSpec.profilerNode(mapOf("root" to 100L, "root${separator}render" to 75L), "root")
        assertEquals(listOf("render", "unspecified"), node.children.map { it.name })
        assertEquals(listOf(75.0, 25.0), node.children.map { it.global })
        assertEquals(69, HudSpec.profilerOffset(fpsCharts = true, networkCharts = false))
        assertEquals(69, HudSpec.profilerOffset(fpsCharts = false, networkCharts = true))
        assertEquals(10, HudSpec.profilerOffset(fpsCharts = false, networkCharts = false))
        val layout = HudSpec.profilerLayout(960, 540, 69, 2, 1)
        assertEquals(HudSpec.ProfilerLayout(448, 820, 381, 690, 950, 319, 314, 471), layout)

        assertEquals(0xFF4E44C6.toInt(), HudSpec.profilerColor("render"))
        assertEquals(0xFF272263.toInt(), HudSpec.profilerSkirtColor(HudSpec.profilerColor("render")))
        val slice = HudSpec.profilerSlice(0.0, 50.0)
        assertEquals(14, slice.size)
        assertEquals(0.0, slice.first().first, 0.000001)
        assertEquals(52.5, slice.first().second, 0.000001)
        assertEquals(0.0, slice.last().first, 0.000001)
        assertEquals(-52.5, slice.last().second, 0.000001)
        assertEquals(105.0, slice.maxOf { it.first }, 1.0)
        assertTrue(slice.take(7).all { it.second >= 0.0 })

        assertEquals(listOf("root", ".a", ".b"), HudSpec.profilerNameLines("root${separator}a${separator}b", 5) { it.length })
    }
}

