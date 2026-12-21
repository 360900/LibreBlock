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


package org.libreblock.gui.rendering.gui.hud

import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.hud.elements.captions.SoundCaptionsElement
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.hud.elements.other.CrosshairHUDElement
import org.libreblock.gui.rendering.gui.hud.elements.other.SavingIndicatorElement
import org.libreblock.gui.rendering.gui.hud.elements.other.SleepOverlayElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugChartsElement
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugGroups
import org.libreblock.gui.rendering.gui.hud.elements.other.debug.DebugHUDElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.system.base.BlendingFunctions
import org.libreblock.gui.rendering.system.base.RenderSystem
import java.lang.reflect.Proxy
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Spec ui/hud: draw stages, crosshair inversion alpha, debug group accents, pie skirts and the local-server player list. */
class HudStagesTest {
    private val ids = listOf(CrosshairHUDElement, SleepOverlayElement, ChatElement, SoundCaptionsElement, SavingIndicatorElement, DebugHUDElement, DebugChartsElement).map { it.identifier }
    private val captions = SoundCaptionsElement.identifier
    private val debug = listOf(DebugHUDElement.identifier, DebugChartsElement.identifier)
    private val saving = listOf(SavingIndicatorElement.identifier)

    @Test
    fun `saving and debug draw after the screen, captions deferred after debug without a screen`() {
        val (block, late, last) = HUDManager.stages(ids, hidden = false, screen = false, debugOptions = false, levelLoading = false)
        assertEquals(listOf(CrosshairHUDElement, SleepOverlayElement, ChatElement).map { it.identifier }, block)
        assertEquals(saving, late)
        assertEquals(debug + captions, last)
    }

    @Test
    fun `with a screen captions draw in the hud block`() {
        val (block, _, last) = HUDManager.stages(ids, hidden = false, screen = true, debugOptions = false, levelLoading = false)
        assertTrue(captions in block)
        assertEquals(debug, last)
    }

    @Test
    fun `hidden hud without a screen keeps only sleep and saving`() {
        val (block, late, last) = HUDManager.stages(ids, hidden = true, screen = false, debugOptions = false, levelLoading = false)
        assertEquals(listOf(SleepOverlayElement.identifier), block)
        assertEquals(saving, late)
        assertEquals(emptyList(), last)
    }

    @Test
    fun `the debug-options screen skips the debug overlay, which the screen previews itself`() {
        val (block, late, last) = HUDManager.stages(ids, hidden = false, screen = true, debugOptions = true, levelLoading = false)
        assertTrue(debug.none { it in block || it in late || it in last })
        assertEquals(debug, HUDManager.preview(ids, debugOptions = true))
        assertEquals(emptyList(), HUDManager.preview(ids, debugOptions = false))
        val hidden = HUDManager.stages(ids, hidden = true, screen = true, debugOptions = true, levelLoading = false)
        assertTrue(debug.none { it in hidden.flatten() })
    }

    @Test
    fun `the loading-level screen skips only the hud block after game load`() {
        for (hidden in listOf(false, true)) {
            val (block, late, last) = HUDManager.stages(ids, hidden, screen = true, debugOptions = false, levelLoading = true, gameLoaded = true)
            assertEquals(emptyList(), block)
            assertEquals(saving, late)
            assertEquals(debug, last)
        }
    }

    @Test
    fun `the crosshair inversion shows the inverse of the scene and keeps the crosshair alpha`() {
        val factors = mutableMapOf<String, Any?>()
        val system = Proxy.newProxyInstance(RenderSystem::class.java.classLoader, arrayOf(RenderSystem::class.java)) { _, method, args ->
            if (!method.name.startsWith("reset") || args == null) throw UnsupportedOperationException(method.name)
            // RenderSystem.reset parameters, in declaration order.
            listOf("depthTest", "blending", "faceCulling", "polygonOffset", "depthMask", "sourceRGB", "destinationRGB", "sourceAlpha", "destinationAlpha").zip(args).forEach { (name, value) -> factors[name] = value }
            Unit
        } as RenderSystem
        CrosshairHUDElement.invertBlending(system)
        assertEquals(false, factors["depthTest"])
        assertEquals(true, factors["blending"])

        // GL blend equation: result = source * f(source factor) + destination * f(destination factor).
        fun factor(function: Any?, source: Float, destination: Float) = when (function) {
            BlendingFunctions.ZERO -> 0.0f
            BlendingFunctions.ONE -> 1.0f
            BlendingFunctions.ONE_MINUS_DESTINATION_COLOR -> 1.0f - destination
            BlendingFunctions.ONE_MINUS_SOURCE_COLOR -> 1.0f - source
            else -> throw AssertionError("unexpected $function")
        }
        fun blend(source: Float, destination: Float, sourceFactor: String, destinationFactor: String) = source * factor(factors[sourceFactor], source, destination) + destination * factor(factors[destinationFactor], source, destination)
        for (scene in listOf(0.0f, 0.25f, 0.8f, 1.0f)) {
            assertEquals(1.0f - scene, blend(1.0f, scene, "sourceRGB", "destinationRGB"), 1.0e-6f)
            assertEquals(0.6f, blend(0.6f, scene, "sourceAlpha", "destinationAlpha"), 1.0e-6f)
        }
    }

    @Test
    fun `chunk generation and entity spawn count accents`() {
        assertEquals(0x99FFAA, DebugGroups.CHUNK_GENERATION.accent)
        assertEquals(0xFF4444, DebugGroups.ENTITY_SPAWN_COUNTS.accent)
    }

    @Test
    fun `only the lower half of the pie gets a skirt`() {
        val points = HudSpec.profilerSlice(0.0, 44.0)
        assertEquals(13, points.size)
        val skirted = (0 until points.size - 1).filter { HudSpec.profilerSkirt(points[it].second, points[it + 1].second) }
        assertEquals((0..6).toList(), skirted)
    }

    @Test
    fun `a local server hides the list for one player without an objective`() {
        assertTrue(HudSpec.tabListHidden(local = true, listed = 1, objective = false))
        assertFalse(HudSpec.tabListHidden(local = true, listed = 1, objective = true))
        assertFalse(HudSpec.tabListHidden(local = true, listed = 2, objective = false))
        assertFalse(HudSpec.tabListHidden(local = false, listed = 1, objective = false))
    }
    @Test
    fun `in-game screen defers captions to its background stage even when hidden`() {
        val visible = HUDManager.stages(ids, hidden = false, screen = true, debugOptions = false, levelLoading = false, inGame = true, gameLoaded = true)
        assertTrue(captions !in visible[0])
        assertEquals(listOf(captions), visible[3])
        assertEquals(debug, visible[2])
        val hidden = HUDManager.stages(ids, hidden = true, screen = true, debugOptions = false, levelLoading = false, inGame = true, gameLoaded = true)
        assertEquals(listOf(SleepOverlayElement.identifier), hidden[0])
        assertEquals(debug, hidden[2])
        assertEquals(listOf(captions), hidden[3])
        assertTrue(captions !in hidden[2])
    }

    @Test
    fun `hidden other screen drops captions but keeps the debug overlay`() {
        val stages = HUDManager.stages(ids, hidden = true, screen = true, debugOptions = false, levelLoading = false, inGame = false, gameLoaded = true)
        assertEquals(listOf(SleepOverlayElement.identifier), stages[0])
        assertEquals(debug, stages[2])
        assertEquals(emptyList(), stages[3])
        assertTrue(captions !in stages.flatten())
    }

    @Test
    fun `debug waits for game load and game load failure keeps background captions`() {
        val loading = HUDManager.stages(ids, hidden = false, screen = true, debugOptions = false, levelLoading = false, inGame = false, gameLoaded = false)
        assertTrue(debug.none { it in loading[2] })
        assertTrue(captions in loading[0])
        val hidden = HUDManager.stages(ids, hidden = true, screen = true, debugOptions = false, levelLoading = false, inGame = false, gameLoaded = false)
        assertEquals(emptyList(), hidden[2])
    }

    @Test
    fun `while paused the charts do not tick, so no ping request is sent`() {
        assertEquals(listOf(ChatElement, SavingIndicatorElement, DebugHUDElement).map { it.identifier }, ids.filter { HUDManager.ticks(it, paused = true) })
        assertEquals(ids, ids.filter { HUDManager.ticks(it, paused = false) })
    }
}
