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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kutil.os.OSTypes
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.world.environment.AttributeMap
import org.libreblock.data.world.environment.AttributeModifier
import org.libreblock.data.world.environment.DimensionEnvironment
import org.libreblock.data.world.environment.EnvColor
import org.libreblock.data.world.environment.Environment
import org.libreblock.data.world.environment.EnvironmentAttributes
import org.libreblock.data.world.environment.EnvironmentInput
import org.libreblock.data.world.environment.EnvironmentLayer
import org.libreblock.data.world.environment.EnvironmentTrace
import org.libreblock.data.world.environment.Timeline
import org.libreblock.data.world.environment.Timelines
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.ChunkPosition
import org.libreblock.data.world.positions.SectionPosition
import org.libreblock.data.world.time.ClockManager
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.hud.HUDManager
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.DebugSide
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.libreblock.physics.VanillaMath

/** Behavior and test vectors of spec ui/debug-overlay. */
class DebugOverlayTest {

    @Test
    fun `overlay draws after the toasts unless the debug options screen is open`() {
        val ids = listOf(ChatElement.identifier, DebugHUDElement.identifier, DebugChartsElement.identifier)
        val overlay = listOf(DebugHUDElement.identifier, DebugChartsElement.identifier)
        val (block, _, last) = HUDManager.stages(ids, hidden = false, screen = false, debugOptions = false, levelLoading = false)
        assertEquals(listOf(ChatElement.identifier), block)
        assertEquals(overlay, last)
        assertTrue(HUDManager.stages(ids, hidden = false, screen = true, debugOptions = true, levelLoading = false).none { stage -> overlay.any { it in stage } })
        assertEquals(overlay, HUDManager.preview(ids, debugOptions = true))
        assertEquals(listOf(DebugHUDElement.identifier) to listOf(DebugChartsElement.identifier), HUDManager.previewStages(ids, debugOptions = true))
        assertEquals(emptyList<Any>() to emptyList<Any>(), HUDManager.previewStages(ids, debugOptions = false))
    }

    @Test
    fun `day count, post effects and filtering`() {
        val clocks = ClockManager().apply { this[minecraft("overworld")].set(72000L + 23999L, 0.0f, 1.0f) }
        assertEquals(3, DebugFormat.day(Timelines.DAY, clocks))
        clocks[minecraft("overworld")].set(-1L, 0.0f, 1.0f)
        assertEquals(0, DebugFormat.day(Timelines.DAY, clocks))
        clocks[minecraft("overworld")].set(-24000L, 0.0f, 1.0f)
        assertEquals(-1, DebugFormat.day(Timelines.DAY, clocks))
        clocks[minecraft("the_end")].set(48000L, 0.0f, 1.0f)
        assertEquals(4, DebugFormat.day(Timeline(minecraft("day"), 12000, emptyList(), minecraft("the_end")), clocks))
        assertEquals(0, DebugFormat.day(Timeline(minecraft("day"), null, emptyList()), clocks))
        assertEquals(0, DebugFormat.day(null, clocks))
        clocks[minecraft("overworld")].set(72000L, 0.0f, 1.0f)
        assertEquals(Timelines.DAY, DebugFormat.dayTimeline(null))
        assertEquals(3, DebugFormat.day(DebugFormat.dayTimeline(null), clocks))
        val custom = Timeline(minecraft("day"), 12000, emptyList())
        assertEquals(6, DebugFormat.day(DebugFormat.dayTimeline(mapOf(minecraft("day") to custom)), clocks))
        assertNull(DebugFormat.dayTimeline(emptyMap()))
        assertEquals(0, DebugFormat.day(DebugFormat.dayTimeline(emptyMap()), clocks))
        assertNull(DebugFormat.postEffects(emptyList()))
        assertEquals("minecraft:creeper, minecraft:invert", DebugFormat.postEffects(listOf(minecraft("creeper"), minecraft("invert"))))
        assertEquals("None", DebugFormat.filtering(TextureFiltering.NONE, 2))
        assertEquals("RGSS", DebugFormat.filtering(TextureFiltering.RGSS, 2))
        assertEquals("Anisotropic 4x", DebugFormat.filtering(TextureFiltering.ANISOTROPIC, 2))
    }

    @Test
    fun `chunk render stats show culling off only without smart culling`() {
        for (smart in listOf(true, false)) {
            val builder = DebugGroupBuilder()
            DebugHUDElement.chunkRenderStats(builder, 12, 40, smart, 8, 3, 2)
            val facts = builder[DebugGroups.CHUNK_RENDERING].facts.map { it.name to it.value.message }
            val culling = if (smart) emptyList() else listOf("Culling" to "off")
            assertEquals(listOf("Chunk Sections" to "12 / 40") + culling + listOf("View Distance" to "8", "Queued" to "3", "Avail Buffers" to "2"), facts)
        }
    }

    @Test
    fun `52 entries, 14 allowed under reduced debug info`() {
        assertEquals(52, DebugEntries.ALL.size)
        assertEquals(52, DebugEntries.ALL.toSet().size)
        assertEquals(14, DebugEntries.REDUCED.size)
        assertEquals(17, DebugEntries.RENDERERS.size)
        assertEquals(DebugEntries.ALL.sortedBy { it.toString() }, DebugEntries.ALL)
    }

    @Test
    fun `default preset and enabled order`() {
        val options = DebugEntryOptions()
        assertEquals("default", options.profile)
        assertTrue(options.enabled().isEmpty())
        options.overlayVisible = true
        assertEquals(listOf("3d_crosshair", "fps", "game_version", "memory", "player_position", "player_section_position", "simple_performance_impactors", "system_specs", "tps").map { minecraft(it) }, options.enabled())
        options.load("performance")
        options.overlayVisible = false
        assertEquals(listOf(DebugEntries.FPS), options.enabled())
        options.overlayVisible = true
        assertEquals(listOf("fps", "gpu_utilization", "memory", "simple_performance_impactors", "tps").map { minecraft(it) }, options.enabled())
    }

    @Test
    fun `toggle in overlay while hidden and visible`() {
        val hidden = DebugEntryOptions()
        hidden[DebugEntries.CHUNK_BORDERS] = DebugEntryStatus.IN_OVERLAY
        hidden.load("default")
        assertEquals("default", hidden.profile)
        hidden[DebugEntries.CHUNK_BORDERS] = DebugEntryStatus.IN_OVERLAY
        assertNull(hidden.profile)
        hidden.load("default")
        hidden.statuses().let { assertNull(it[DebugEntries.CHUNK_BORDERS]) }
        hidden[DebugEntries.CHUNK_BORDERS] = DebugEntryStatus.IN_OVERLAY
        assertTrue(hidden.toggle(DebugEntries.CHUNK_BORDERS))
        assertEquals(DebugEntryStatus.ALWAYS_ON, hidden[DebugEntries.CHUNK_BORDERS])
        assertNull(hidden.profile)

        val visible = DebugEntryOptions()
        visible.overlayVisible = true
        visible[DebugEntries.CHUNK_BORDERS] = DebugEntryStatus.IN_OVERLAY
        assertFalse(visible.toggle(DebugEntries.CHUNK_BORDERS))
        assertEquals(DebugEntryStatus.NEVER, visible[DebugEntries.CHUNK_BORDERS])
        assertNull(visible.profile)
    }

    @Test
    fun `toggle always on, never and absent`() {
        val options = DebugEntryOptions()
        assertNull(options[DebugEntries.ENTITY_HITBOXES])
        assertTrue(options.toggle(DebugEntries.ENTITY_HITBOXES))
        assertEquals(DebugEntryStatus.ALWAYS_ON, options[DebugEntries.ENTITY_HITBOXES])
        assertFalse(options.toggle(DebugEntries.ENTITY_HITBOXES))
        assertEquals(DebugEntryStatus.NEVER, options[DebugEntries.ENTITY_HITBOXES])
        assertTrue(options.toggle(DebugEntries.ENTITY_HITBOXES))
        assertEquals(DebugEntryStatus.ALWAYS_ON, options[DebugEntries.ENTITY_HITBOXES])
        options[DebugEntries.ENTITY_HITBOXES] = DebugEntryStatus.NEVER
        options.overlayVisible = true
        assertTrue(options.toggle(DebugEntries.ENTITY_HITBOXES))
        assertEquals(DebugEntryStatus.IN_OVERLAY, options[DebugEntries.ENTITY_HITBOXES])
    }

    @Test
    fun `lightmap shortcut`() {
        val always = DebugEntryOptions()
        always[DebugEntries.LIGHTMAP_TEXTURE] = DebugEntryStatus.ALWAYS_ON
        always.toggleLightmap()
        assertEquals(DebugEntryStatus.NEVER, always[DebugEntries.LIGHTMAP_TEXTURE])
        assertNull(always.profile)
        assertFalse(always.overlayVisible)

        val never = DebugEntryOptions()
        never[DebugEntries.LIGHTMAP_TEXTURE] = DebugEntryStatus.NEVER
        never.toggleLightmap()
        assertEquals(DebugEntryStatus.IN_OVERLAY, never[DebugEntries.LIGHTMAP_TEXTURE])
        assertNull(never.profile)
        assertTrue(never.overlayVisible)
    }

    @Test
    fun `debug entries are reachable by default and reduced debug info keeps only the 14 allowed entries`() {
        val options = DebugEntryOptions()
        for (entry in DebugEntries.ALL) options[entry] = DebugEntryStatus.ALWAYS_ON
        assertEquals(52, options.enabled().size)
        assertTrue(DebugEntries.STRUCTURES in options.enabled())
        assertTrue(DebugEntries.ENVIRONMENT_ATTRIBUTE in options.enabled())
        assertTrue(DebugEntries.VISUALIZE_ENVIRONMENT_ATTRIBUTE in options.enabled())
        options.reduced = { true }
        assertEquals(DebugEntries.REDUCED, options.enabled().toSet())
        options.reduced = { false }
        assertEquals(52, options.enabled().size)
    }

    @Test
    fun `debug profile json`(@TempDir directory: File) {
        val file = File(directory, "debug-profile.json")
        val options = DebugEntryOptions(file)
        options.load("performance")
        assertEquals(mapOf("DataVersion" to 5136, "profile" to "performance"), options.json())
        assertEquals("performance", DebugEntryOptions(file).profile)

        options[DebugEntries.FPS] = DebugEntryStatus.NEVER
        val json = options.json()
        assertNull(json["profile"])
        assertEquals("never", (json["custom"] as Map<*, *>)["minecraft:fps"])
        val loaded = DebugEntryOptions(file)
        assertNull(loaded.profile)
        assertEquals(DebugEntryStatus.NEVER, loaded[DebugEntries.FPS])
        assertEquals(DebugEntryStatus.IN_OVERLAY, loaded[DebugEntries.TPS])

        val both = DebugEntryOptions()
        both.read(mapOf("profile" to "default", "custom" to mapOf("minecraft:fps" to "never")))
        assertEquals("default", both.profile)
        assertEquals(DebugEntryStatus.IN_OVERLAY, both[DebugEntries.FPS])

        both.read(mapOf("profile" to "unknown", "custom" to mapOf("minecraft:fps" to "never")))
        assertNull(both[DebugEntries.FPS])
    }

    @Test
    fun `debug scale`() {
        assertEquals(2, HudSpec.debugScale(1920, 1080, 0, 4))
        assertEquals(Triple(0.5f, 960, 540), DebugHUDElement.viewport(1920, 1080, 0, 4))
        assertEquals(0, HudSpec.debugScale(1920, 1080, 0, 2))
        assertNull(DebugHUDElement.viewport(1920, 1080, 0, 2))
        assertNull(DebugHUDElement.viewport(1920, 1080, -1, 4))
        assertEquals(Triple(0.25f, 1920, 1080), DebugHUDElement.viewport(1920, 1080, 1, 4))
        assertEquals(Triple(0.75f, 640, 360), DebugHUDElement.viewport(1920, 1080, 3, 4))
        assertNull(DebugHUDElement.viewport(1920, 1080, 9, 4))
    }

    @Test
    fun `priority lines balance, miscellaneous last, help appended`() {
        val builder = DebugGroupBuilder()
        builder.priority("a")
        builder.priority("b")
        builder.priority("c")
        assertEquals(listOf("a", "c"), builder.left.lines.map { it.message })
        assertEquals(listOf("b"), builder.right.lines.map { it.message })
        builder.line("misc")
        builder.fact(DebugGroups.POSITION, "XYZ", "1")
        builder.fact(DebugGroups.MEMORY, "Used", "2")
        val groups = builder.build(listOf("help"))
        assertEquals(listOf(DebugGroups.POSITION, DebugGroups.MEMORY, DebugGroups.MISCELLANEOUS, DebugGroups.HELP), groups.map { it.type })
        assertEquals(18, groups[0].height)
        assertEquals(9, groups[2].height)
        assertEquals(listOf(DebugGroups.POSITION, DebugGroups.MEMORY, DebugGroups.MISCELLANEOUS), builder.build(null).map { it.type })
    }

    @Test
    fun `group height excludes the facts to lines gap and adds custom renderers`() {
        val group = DebugGroup(DebugGroups.LIGHT)
        group.facts += DebugFact("a", org.libreblock.data.text.TextComponent("b"))
        group.lines += org.libreblock.data.text.TextComponent("c")
        group.custom += object : DebugCustomRenderer {
            override val height = 64
            override fun width(width: Int) = 64
            override fun render(canvas: org.libreblock.gui.rendering.gui.hud.HudCanvas, x: Int, y: Int) = Unit
        }
        assertEquals(9 + 18 + 64, group.height)
    }

    @Test
    fun `column placement keeps groups in their previous column`() {
        val heights = listOf(100, 50, 10)
        val preferences = listOf(DebugSide.LEFT, DebugSide.RIGHT, null)
        assertEquals(listOf(0 to DebugSide.LEFT, 1 to DebugSide.RIGHT, 2 to DebugSide.RIGHT), HudSpec.debugPlacement(heights, preferences, emptyList(), emptyList(), 540))
        assertEquals(listOf(2 to DebugSide.LEFT, 1 to DebugSide.LEFT, 0 to DebugSide.RIGHT), HudSpec.debugPlacement(heights, preferences, listOf(2, 1), listOf(0), 540))
        assertEquals(listOf(0 to DebugSide.LEFT, 1 to DebugSide.RIGHT), HudSpec.debugPlacement(listOf(600, 600, 10), listOf(DebugSide.LEFT, null, null), emptyList(), emptyList(), 540))
        assertEquals(listOf(0 to DebugSide.RIGHT, 1 to DebugSide.RIGHT, 2 to DebugSide.RIGHT, 3 to DebugSide.LEFT), HudSpec.debugPlacement(listOf(10, 10, 10, 10), listOf(null, null, null, null), emptyList(), emptyList(), 540, leftStart = 50))
    }

    @Test
    fun `position and section relative`() {
        val block = listOf(-0.25, -1.0, 32.5).map { kotlin.math.floor(it).toInt() }
        assertEquals("-0.250 / -1.00000 / 32.500", DebugFormat.position(-0.25, -1.0, 32.5))
        assertEquals("-1 -1 32", DebugFormat.block(block[0], block[1], block[2]))
        assertEquals("-1 -1 2 [31 2 in r.-1.0.mca]", DebugFormat.chunk(-1, -1, 32))
        assertEquals("15 15 00", DebugFormat.sectionRelative(-1, -1, 32))
    }

    @Test
    fun facing() {
        assertEquals("east (Towards positive X) (-135.0 / -30.0)", DebugFormat.facing(225.0f, -30.0f))
        assertEquals("north (Towards negative Z) (-180.0 / 0.0)", DebugFormat.facing(180.0f, 0.0f))
        assertEquals("south (Towards positive Z) (0.0 / 90.0)", DebugFormat.facing(0.0f, 90.0f))
        assertEquals("west (Towards negative X) (90.0 / 0.0)", DebugFormat.facing(90.0f, 0.0f))
        assertEquals(-180.0f, VanillaMath.wrapDegrees(-540.0f))
    }

    @Test
    fun memory() {
        assertEquals(" 7% 150/2048MiB", DebugFormat.memoryUsed(157286400, 2147483648))
        assertEquals("25% 512MiB", DebugFormat.memoryAllocated(536870912, 2147483648))
        assertEquals("i=000MiB u=001MiB c=002MiB m=000MiB", DebugFormat.detailedMemory(-1, 1048576, 2097152, -1))
    }

    @Test
    fun `allocation rate`() {
        val rate = AllocationRate()
        rate.sample(1000, 100, 3)
        rate.sample(1499, 52428900, 3)
        assertEquals(0, rate.bytesPerSecond)
        rate.sample(1500, 52428900, 3)
        assertEquals(104857600, rate.bytesPerSecond)
        assertEquals("100MiB/s", DebugFormat.allocationRate(rate.bytesPerSecond))
        rate.sample(2000, 100, 4)
        assertEquals(104857600, rate.bytesPerSecond)
    }

    @Test
    fun `sound cache, light and packets`() {
        assertEquals("1 buffers, 1 MiB", DebugFormat.soundCache(1, 1))
        assertEquals("12 (12 sky, 3 block)", DebugFormat.light(12, 3))
        assertEquals(2.5f, DebugFormat.average(10, 0.0f))
        assertEquals("3 tx, 2 rx", DebugFormat.packets(2.5f, 1.875f))
        assertEquals("60 fps T: inf (fifo) @0Hz", DebugFormat.fps(60, 260, " (fifo)", 0))
        assertEquals("60 fps T: 120 @144Hz", DebugFormat.fps(60, 120, "", 144))
        assertEquals("100%", DebugFormat.gpuUtilization(100.5))
        assertEquals("43%", DebugFormat.gpuUtilization(42.5))
        assertEquals("64 (client), 70 (server)", DebugFormat.heightmap(64, 70))
        assertEquals("64", DebugFormat.heightmap(64, 64))
    }

    @Test
    fun `server run status, client entities and visible columns`() {
        assertEquals("\"vanilla\"", DebugFormat.server("vanilla", frozen = false, stepping = false))
        assertEquals("\"vanilla\" (frozen)", DebugFormat.server("vanilla", frozen = true, stepping = false))
        assertEquals("\"vanilla\" (frozen - stepping)", DebugFormat.server("vanilla", frozen = true, stepping = true))
        assertEquals("Integrated @ 3.3/50.0 ms", DebugFormat.integratedServer(3.25f, 50.0f, frozen = false, stepping = false))
        assertEquals("Integrated @ -/25.0 ms (frozen)", DebugFormat.integratedServer(null, 25.0f, frozen = true, stepping = false))
        assertEquals("Integrated @ 1.0/50.0 ms (frozen - stepping)", DebugFormat.integratedServer(1.0f, 50.0f, frozen = true, stepping = true))
        val positions = listOf(BlockPosition(1, 64, 1), BlockPosition(15, 79, 15), BlockPosition(16, 64, 0), BlockPosition(0, 80, 0))
        assertEquals("4 in 3 sections (25 ticking chunks)", DebugHUDElement.clientEntities(positions, 25))
        assertEquals(setOf(ChunkPosition(1, 2), ChunkPosition(-1, 0)), DebugHUDElement.visibleColumns(listOf(SectionPosition(1, 0, 2), SectionPosition(1, 5, 2), SectionPosition(-1, -4, 0))))
    }

    @Test
    fun `local difficulty`() {
        assertEquals("4.00 // 1.00", DebugFormat.localDifficulty(DebugFormat.localDifficulty(2, 1512000, 3600000, 1.0f)))
        assertEquals("3.00 // 0.50", DebugFormat.localDifficulty(DebugFormat.localDifficulty(3, 0, 900000, 1.0f)))
        assertEquals("0.00 // 0.00", DebugFormat.localDifficulty(DebugFormat.localDifficulty(0, 1512000, 3600000, 1.0f)))
    }

    @Test
    fun charts() {
        assertEquals(30, HudSpec.fpsSampleHeight(16666667 / 1_000_000.0))
        assertEquals(50, HudSpec.fpsSampleHeight(28.0))
        assertEquals(0xFFFFFF00.toInt(), HudSpec.fpsSampleColor(28.0f))
        assertEquals(48, HudSpec.tpsSampleHeight(40.0, 50.0))
        assertEquals(0xFF00FF00.toInt(), HudSpec.tpsSampleColor(40.0f, 50.0f))
        assertEquals(30, HudSpec.tpsSampleHeight(25.0, 50.0))
        assertEquals(6, HudSpec.tpsSampleHeight(5.0, 50.0))
        assertEquals(0, HudSpec.tpsSampleHeight(40.0 - 10.0 - 25.0 - 5.0, 50.0))
        assertEquals(40, HudSpec.bandwidthSampleHeight(512))
        assertEquals("10.0 KiB/s", HudSpec.bandwidthLabel(512 * 20.0))
        assertEquals(30, HudSpec.pingSampleHeight(250.0))
        assertEquals(0xFFFFFF00.toInt(), HudSpec.pingSampleColor(250.0f))
        assertEquals(0x0036519D, "tick".hashCode())
        assertEquals(0xFF6644CC.toInt(), HudSpec.profilerColor("tick"))
    }

    @Test
    fun gizmos() {
        assertEquals(listOf(0x7F, 0x3F, 0x26), listOf(0.5f, 0.25f, 0.15f).map { DebugFormat.channel(it) })
        assertEquals(listOf(0.1f, 0.2f, 1.0f), listOf(0.5f, 2.0f, 15.0f).map { DebugFormat.arrowTip(it) })
    }

    @Test
    fun `copy location`() {
        assertEquals("/execute in minecraft:overworld run tp @s 1.00 -2.50 3.13 450.00 -12.35", DebugFormat.copyLocation("minecraft:overworld", 1.0, -2.5, 3.125, 450.0f, -12.345f))
        assertEquals("/execute in minecraft:overworld run tp @s 10.01 1.00 2.67 0.13 0.00", DebugFormat.copyLocation("minecraft:overworld", 10.005, 1.005, 2.675, 0.125f, 0.0f))
    }

    @Test
    fun `crash hold`() {
        val hold = DebugCrashHold()
        hold.press(1000)
        assertFalse(hold.suppressing(1100))
        assertTrue(hold.suppressing(1101))
        assertNull(hold.tick(1999))
        assertEquals(DebugCrashHold.Action.Warning, hold.tick(2000))
        assertNull(hold.tick(2500))
        assertEquals(DebugCrashHold.Action.Countdown(8), hold.tick(3000))
        assertEquals(DebugCrashHold.Action.Countdown(7), hold.tick(4050))
        assertEquals(DebugCrashHold.Action.Countdown(0), hold.tick(11000))
        assertEquals(DebugCrashHold.Action.Crash, hold.tick(11001))
        assertNull(hold.tick(11002))
        hold.press(1000)
        hold.release()
        assertNull(hold.tick(21000))
    }

    @Test
    fun `chunk borders`() {
        val lines = org.libreblock.gui.rendering.chunk.border.ChunkBorderRenderer.lines(16, 64, 32, -64, 320)
        val posts = lines.filter { it.width == 4.0f && it.from.y == -64 && it.to.y == 320 }
        fun corners(color: Int) = posts.filter { it.color == color }.map { it.from.x to it.from.z }
        assertEquals(20, posts.size)
        assertEquals(listOf(0, 16, 32, 48).flatMap { x -> listOf(16, 32, 48, 64).map { x to it } }, corners(0x7FFF0000))
        assertEquals(listOf(16 to 32, 16 to 48, 32 to 32, 32 to 48), corners(0xFF3F3FFF.toInt()))
        val faces = lines.filter { it.width == 1.0f && it.from.y == -64 && it.to.y == 320 }
        assertEquals(28, faces.size)
        assertEquals(0xFF009B9B.toInt(), faces.first { it.from.x == 16 + 4 }.color)
        assertEquals(0xFFFFFF00.toInt(), faces.first { it.from.x == 16 + 2 }.color)
        val loops = lines.filter { it.width == 1.0f && it.from.y == it.to.y }
        assertEquals(193 * 4, loops.size)
        assertEquals(0xFF009B9B.toInt(), loops.first { it.from.y == 0 }.color)
        assertEquals(0xFFFFFF00.toInt(), loops.first { it.from.y == 2 }.color)
        assertEquals(25 * 4, lines.count { it.width == 4.0f && it.from.y == it.to.y })
        assertEquals(12, lines.count { it.width < 0.0f })
        for (y in listOf(-80, 320)) {
            val section = org.libreblock.gui.rendering.chunk.border.ChunkBorderRenderer.lines(16, y, 32, -64, 320).filter { it.width < 0.0f }
            assertEquals(12, section.size)
            assertTrue(section.all { it.width == -1.0f && it.color == 0xFF3F3FFF.toInt() })
            assertEquals(setOf(y, y + 16), section.flatMap { listOf(it.from.y, it.to.y) }.toSet())
        }
    }

    @Test
    fun `debug subscriber expiry and lifecycle`() {
        val subscriber = org.libreblock.data.debug.DebugSubscriber()
        val position = org.libreblock.data.world.positions.BlockPosition(17, 0, 1)
        val chunk = position.chunkPosition
        val data = org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData.EntityBlockIntersection(1)
        subscriber.block(6, position, data)
        subscriber.block(10, position, org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData.Empty)
        subscriber.entity(6, 5, data)
        subscriber.event(15, org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData.GameEvent(1, 0.0, 0.0, 0.0))
        repeat(59) { subscriber.tick() }
        assertEquals(1, subscriber.events(15).size)
        subscriber.tick()
        assertTrue(subscriber.events(15).isEmpty())
        repeat(39) { subscriber.tick() }
        assertEquals(data, subscriber[6, position])
        subscriber.tick()
        assertNull(subscriber[6, position])
        assertNull(subscriber[6, 5])
        repeat(1000) { subscriber.tick() }
        assertEquals(org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData.Empty, subscriber[10, position])
        subscriber.unload(chunk)
        assertNull(subscriber[10, position])
        subscriber.chunk(10, chunk, org.libreblock.protocol.protocol.buffers.play.DebugSubscriptionData.Empty)
        subscriber.chunk(10, chunk, null)
        assertNull(subscriber[10, chunk])
        subscriber.entity(1, 7, data)
        subscriber.remove(7)
        assertNull(subscriber[1, 7])
        subscriber.entity(1, 7, data)
        subscriber.clear()
        assertNull(subscriber[1, 7])
    }

    @Test
    fun `debug scale forced unicode and help lines include the environment attribute key`() {
        assertEquals(2, HudSpec.debugScale(1920, 1080, 0, 4, forcedUnicode = true))
        val toggles = HudSpec.ChartToggles()
        val lines = HudSpec.debugHelpLines("F3", toggles, integratedServer = false, localServer = false, lightmap = false)
        assertEquals(4, lines.size)
        assertEquals("[F3+5] Environment attributes", lines[2])
        assertEquals("To edit: press [F3+F6]", lines[3])
        assertTrue(HudSpec.debugHelpLines("F3", toggles, integratedServer = false, localServer = false, lightmap = false, environmentAttributes = false).none { "Environment attributes" in it })
        val unbound = HudSpec.debugHelpLines(null, toggles, integratedServer = false, localServer = true, lightmap = true)
        assertEquals("[5] Environment attributes", unbound[2])
        assertEquals("To edit: press [F6]", unbound[3])
        assertTrue(unbound[1].contains("[3] Ping hidden; [4] Lightmap visible"))
    }

    @Test
    fun `environment attribute traces layers and formats HUD facts, swatch and multiplayer warning`() {
        val sky = EnvironmentAttributes.SKY_COLOR
        val biome: AttributeMap = mapOf(sky to AttributeModifier.Override(EnvColor.rgb(0x78a7ff)))
        val dimension = DimensionEnvironment(
            DimensionEnvironment.OVERWORLD,
            attributes = mapOf(sky to AttributeModifier.Override(EnvColor.rgb(0x336699))),
            timelines = Timelines.IN_OVERWORLD,
        )
        val input = EnvironmentInput(dimension, DimensionEnvironment.OVERWORLD, true, { _, _, _ -> biome }, biome.keys, clock = 6000L, rain = 0.5f, thunder = 0.25f, flash = true)
        val position = de.bixilon.kmath.vec.vec3.d.Vec3d(0.5, 64.0, 0.5)
        val trace = Environment.trace(sky, input, position)
        assertEquals(Environment.evaluate(sky, input, position), trace.result)
        assertEquals(listOf("Default", "Dimension", "Biome", "Timeline (minecraft:day)", "Weather (rain)", "Weather (thunder)", "Flash"), trace.layers.map { it.name })
        assertEquals(EnvColor.BLACK, trace.layers[0].value)
        assertEquals(EnvColor.rgb(0x336699), trace.layers[1].value)
        assertEquals(EnvColor.rgb(0x78a7ff), trace.layers[2].value)
        assertEquals(1.0, trace.layers[2].sources!!.single().second, 1e-6)
        assertEquals(AttributeModifier.Multiply(EnvColor.rgb(0xffffff)), trace.layers[3].modifier)
        assertEquals(AttributeModifier.BlendToGray(0.6f, 0.75f), trace.layers[4].modifier)
        assertEquals(AttributeModifier.BlendToGray(0.24f, 0.94f), trace.layers[5].modifier)
        assertTrue(trace.layers[6].detail!!.contains("flash"))
        assertTrue(DebugFormat.environmentLayer(sky, trace.layers[1]).startsWith("override #336699 -> #336699"))

        val builder = DebugGroupBuilder()
        DebugHUDElement.environmentAttribute(builder, trace, singleplayer = false)
        val group = builder[DebugGroups.ENVIRONMENT_ATTRIBUTE]
        assertEquals("minecraft:visual/sky_color", group.facts.first().value.message)
        assertEquals("Result", group.facts.last().name)
        assertEquals(DebugFormat.environmentColor(trace.result), group.facts.last().value.message)
        assertEquals(0xFF000000.toInt() or trace.result.rgb(), group.facts.last().swatch)
        assertTrue(group.lines.isEmpty(), "sky color is server-synced")

        // RGB and ARGB swatches, unsynced multiplayer warning and code point truncation
        assertEquals(0xFF78A7FF.toInt(), DebugFormat.environmentSwatch(sky, EnvColor.rgb(0x78a7ff)))
        assertEquals(0x80112233.toInt(), DebugFormat.environmentSwatch(EnvironmentAttributes.CLOUD_COLOR, EnvColor.argb(0x80112233.toInt())))
        assertNull(DebugFormat.environmentSwatch(EnvironmentAttributes.FOG_START, 12.0f))
        val unsynced = EnvironmentAttributes.VILLAGER_ACTIVITY
        val unsyncedTrace = Environment.trace(unsynced, input, position)
        val multiplayer = DebugGroupBuilder()
        DebugHUDElement.environmentAttribute(multiplayer, unsyncedTrace, singleplayer = false)
        assertTrue(multiplayer[DebugGroups.ENVIRONMENT_ATTRIBUTE].lines.single().message.contains("not server-synced"))
        val singleplayer = DebugGroupBuilder()
        DebugHUDElement.environmentAttribute(singleplayer, unsyncedTrace, singleplayer = true)
        assertTrue(singleplayer[DebugGroups.ENVIRONMENT_ATTRIBUTE].lines.isEmpty())

        val long = "\uD83D\uDE00".repeat(101)
        val truncated = EnvironmentTrace(unsynced, listOf(EnvironmentLayer("Layer", value = long)), long)
        val builderLong = DebugGroupBuilder()
        DebugHUDElement.environmentAttribute(builderLong, truncated, singleplayer = true)
        val facts = builderLong[DebugGroups.ENVIRONMENT_ATTRIBUTE].facts
        assertEquals("\uD83D\uDE00".repeat(100) + "...", facts[1].value.message)
        assertEquals("\uD83D\uDE00".repeat(100) + "...", facts.last().value.message)
    }

    @Test
    fun `F3 and I tag text keeps the NBT types`() {
        val nbt = mapOf("Count" to 1.toByte(), "Age" to 2.toShort(), "Time" to 3L, "Speed" to 1.5f, "Weight" to 2.5, "Level" to 7, "Name" to "x", "Items" to listOf(mapOf("Slot" to 0.toByte())), "Colors" to intArrayOf(1, 2), "Flag" to true, "None" to null)
        assertEquals("{Age:2s,Colors:[I;1,2],Count:1b,Flag:1b,Items:[{Slot:0b}],Level:7,Name:\"x\",Speed:1.5f,Time:3L,Weight:2.5d}", DebugFormat.tagText(nbt))
        assertEquals("/setblock 1 2 3 minecraft:chest[facing=north]{Lock:\"k\"}", DebugFormat.setblockCommand(1, 2, 3, "minecraft:chest", mapOf("facing" to "north"), DebugFormat.tagText(mapOf("Lock" to "k"))))
        assertEquals("/summon minecraft:pig 1.00 2.00 3.00 {Air: 300s}", DebugFormat.summonCommand("minecraft:pig", 1.0, 2.0, 3.0, DebugFormat.entityTagText(DebugFormat.stripEntityNbt(mapOf("UUID" to intArrayOf(1, 2, 3, 4), "Pos" to listOf(1.0, 2.0, 3.0), "Air" to 300.toShort())))))
    }

    @Test
    fun `F3 and I entity text rounds to two decimals`() {
        assertEquals("/summon minecraft:pig 1.50 64.00 -2.25", DebugFormat.summonCommand("minecraft:pig", 1.5, 64.0, -2.25))
        assertEquals("/summon minecraft:pig 0.13 -0.13 -0.00", DebugFormat.summonCommand("minecraft:pig", 0.125, -0.125, -0.001))
    }

    @Test
    fun `F3 and I entity tag text`() {
        fun text(value: Any) = DebugFormat.entityTagText(mapOf("v" to value)).removePrefix("{v: ").removeSuffix("}")
        assertEquals("'say \"hi\"'", text("say \"hi\""))
        assertEquals("\"it's \\\"x\\\"\"", text("it's \"x\""))
        assertEquals("\"\\\\\\n\\x1B\"", text("\\\n\u001B"))
        assertEquals("{a: 1b, b: [1.0f, 2.0f]}", DebugFormat.entityTagText(linkedMapOf("a" to 1.toByte(), "b" to listOf(1.0f, 2.0f))))
        assertEquals("{b: [B; 1b, -2b], 1a: 5, a: 1b, True: \"x\"}", DebugFormat.entityTagText(linkedMapOf("b" to byteArrayOf(1, -2), "1a" to 5, "a" to 1.toByte(), "True" to "x")))
        assertEquals("{\"minecraft:foo\": 1s, \"\": 2L}", DebugFormat.entityTagText(linkedMapOf("minecraft:foo" to 1.toShort(), "" to 2L)))
        assertEquals("[I;]", text(intArrayOf()))
        assertEquals("[]", text(emptyList<Any>()))
        assertEquals("{}", DebugFormat.entityTagText(emptyMap<String, Any>()))
        assertEquals((0 until 128).joinToString(",", "[L;", "]") { " ${it}L" }, text(LongArray(128) { it.toLong() }))
        assertEquals((0 until 128).joinToString("", "[L;", "<...>]") { " ${it}L," }, text(LongArray(129) { it.toLong() }))
    }

    @Test
    fun `F3 and I entity tag text is cut at depth 64`() {
        fun nested(depth: Int, inner: Any): Any = (0 until depth).fold(inner) { value, _ -> listOf(value) }
        fun text(value: Any) = DebugFormat.entityTagText(mapOf("v" to value))
        assertEquals("{v: ${"[".repeat(63)}[]${"]".repeat(63)}}", text(nested(63, emptyList<Any>())))
        assertEquals("{v: ${"[".repeat(63)}[<...>]${"]".repeat(63)}}", text(nested(63, listOf(1))))
        assertEquals("{v: ${"[".repeat(63)}{<...>}${"]".repeat(63)}}", text(nested(63, mapOf("a" to 1))))
    }

    @Test
    fun `F3 and I block text sorts and quotes its keys`() {
        val tag = DebugFormat.tagText(linkedMapOf("b" to byteArrayOf(1, -2), "1a" to 5, "a" to 1.toByte(), "True" to "x"))
        assertEquals("/setblock 1 64 -2 minecraft:chest{\"1a\":5,\"True\":\"x\",a:1b,b:[B;1B,-2B]}", DebugFormat.setblockCommand(1, 64, -2, "minecraft:chest", nbt = tag))
    }

    @Test
    fun `help lines name the bound keys`() {
        val lines = HudSpec.debugHelpLines("F3", HudSpec.ChartToggles(), integratedServer = false, localServer = false, lightmap = false, keys = listOf("Q", "W", "E", "R", "T", "Y"))
        assertEquals(listOf("Debug charts: [F3+Q] Profiler hidden; [F3+W] fps hidden;", "[F3+E] Bandwidth + Ping hidden; [F3+R] Lightmap hidden", "[F3+T] Environment attributes", "To edit: press [F3+Y]"), lines)
    }

    @Test
    fun `system specs show the DXGI state on Windows only`() {
        assertEquals("Off", DebugFormat.dxgi(OSTypes.WINDOWS))
        for (os in OSTypes.entries - OSTypes.WINDOWS) assertNull(DebugFormat.dxgi(os))
    }

    @Test
    fun `system specs display and window sizes`() {
        assertEquals(Pair("2880x1800 (Vendor)", "1440x900 (2.00x pixel density)"), DebugFormat.displaySizes(Vec2i(2880, 1800), Vec2i(1440, 900), 2.0f, "Vendor"))
        assertEquals(Pair("2560x1440 (Vendor)", "1707x960 (1.50x pixel density)"), DebugFormat.displaySizes(Vec2i(2560, 1440), Vec2i(1707, 960), 1.5f, "Vendor"))
        assertEquals(Pair("1920x1080 (Vendor)", "1920x1080 (1.00x pixel density)"), DebugFormat.displaySizes(Vec2i(1920, 1080), Vec2i(1920, 1080), 1.0f, "Vendor"))
    }

    @Test
    fun `chunk section status, gpu utilization, mood, filtering and truncation`() {
        assertEquals(53, DebugFormat.chunkSectionGridSide(5))
        assertEquals(0xFF00FF00.toInt(), DebugFormat.chunkSectionCellColor(compiled = true, queued = true, missingOrEmpty = true, lightingEnabled = false))
        assertEquals(0xFFFFFF00.toInt(), DebugFormat.chunkSectionCellColor(compiled = false, queued = true, missingOrEmpty = true, lightingEnabled = false))
        assertEquals(0xFFFF0000.toInt(), DebugFormat.chunkSectionCellColor(compiled = false, queued = false, missingOrEmpty = true, lightingEnabled = false))
        assertEquals(0xFFFFCCCC.toInt(), DebugFormat.chunkSectionCellColor(compiled = false, queued = false, missingOrEmpty = false, lightingEnabled = false))
        assertEquals(0xFF000000.toInt(), DebugFormat.chunkSectionCellColor(compiled = false, queued = false, missingOrEmpty = false, lightingEnabled = true))

        val gpu = DebugFormat.GpuUtilization()
        gpu.startFrame(true)
        gpu.sample(50)
        gpu.endFrame(100, ranQuery = true)
        assertEquals(16.0, gpu.value)
        gpu.startFrame(true)
        gpu.sample(80)
        gpu.endFrame(100, ranQuery = true)
        assertEquals(43.0, gpu.value)
        gpu.startFrame(true)
        gpu.sample(110)
        gpu.endFrame(100, ranQuery = true)
        assertEquals(80.0, gpu.value)
        gpu.startFrame(true)
        gpu.sample(110)
        gpu.endFrame(100, ranQuery = true)
        assertEquals(100.0, gpu.value)
        gpu.startFrame(false)
        gpu.endFrame(100, ranQuery = false)
        assertEquals(100.0, gpu.value)
        gpu.reset()
        gpu.startFrame(true)
        gpu.endFrame(0L, ranQuery = false)
        assertEquals(Double.NaN, gpu.value)

        assertEquals("42.50%", DebugFormat.mood(0.425f))
        assertEquals("None", DebugFormat.filtering("None", 1))
        assertEquals("Anisotropic 16x", DebugFormat.filtering("Anisotropic", 16))
        val exact = "a".repeat(100)
        assertEquals(exact, DebugFormat.truncateCodePoints(exact))
        assertEquals(exact + "...", DebugFormat.truncateCodePoints(exact + "b"))
        val emoji = "\uD83D\uDE00".repeat(101)
        assertEquals("\uD83D\uDE00".repeat(100) + "...", DebugFormat.truncateCodePoints(emoji))
    }

    @Test
    fun `overlay toggle, inspect formatting, gamemode switcher and debug options`() {
        val sameKey = DebugOverlayToggle(org.libreblock.config.key.KeyCodes.KEY_F3, org.libreblock.config.key.KeyCodes.KEY_F3)
        assertFalse(sameKey.onKey(org.libreblock.config.key.KeyCodes.KEY_F3, true))
        assertTrue(sameKey.onKey(org.libreblock.config.key.KeyCodes.KEY_F3, false))
        assertFalse(sameKey.onKey(org.libreblock.config.key.KeyCodes.KEY_F3, true))
        sameKey.markChord()
        assertFalse(sameKey.onKey(org.libreblock.config.key.KeyCodes.KEY_F3, false))

        val splitKey = DebugOverlayToggle(org.libreblock.config.key.KeyCodes.KEY_F4, org.libreblock.config.key.KeyCodes.KEY_F3)
        assertTrue(splitKey.onKey(org.libreblock.config.key.KeyCodes.KEY_F3, true))
        assertFalse(splitKey.onKey(org.libreblock.config.key.KeyCodes.KEY_F3, false))

        assertEquals("/setblock 1 2 3 minecraft:oak_stairs[facing=north,half=top]", DebugFormat.setblockCommand(1, 2, 3, "minecraft:oak_stairs", linkedMapOf("facing" to "north", "half" to "top")))
        assertEquals("/summon minecraft:pig 1.50 64.00 -3.25 {\"Health\":10}", DebugFormat.summonCommand("minecraft:pig", 1.5, 64.0, -3.25, "{\"Health\":10}"))
        assertEquals(mapOf("Health" to 10), DebugFormat.stripEntityNbt(mapOf("UUID" to intArrayOf(1, 2, 3, 4), "Pos" to listOf(0.0, 0.0, 0.0), "Health" to 10)))

        assertEquals(org.libreblock.data.abilities.Gamemodes.SURVIVAL, org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.defaultSelection(org.libreblock.data.abilities.Gamemodes.CREATIVE, null))
        assertEquals(org.libreblock.data.abilities.Gamemodes.CREATIVE, org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.defaultSelection(org.libreblock.data.abilities.Gamemodes.SURVIVAL, null))
        assertEquals(org.libreblock.data.abilities.Gamemodes.ADVENTURE, org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.defaultSelection(org.libreblock.data.abilities.Gamemodes.CREATIVE, org.libreblock.data.abilities.Gamemodes.ADVENTURE))
        assertEquals(org.libreblock.data.abilities.Gamemodes.SURVIVAL, org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.nextMode(org.libreblock.data.abilities.Gamemodes.CREATIVE))
        assertEquals(org.libreblock.data.abilities.Gamemodes.CREATIVE, org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen.nextMode(org.libreblock.data.abilities.Gamemodes.SPECTATOR))

        assertEquals(52, DebugOptionsScreen.visibleEntries("").size)
        assertEquals(listOf(DebugEntries.STRUCTURES), DebugOptionsScreen.visibleEntries("structures"))
        assertEquals(listOf(DebugEntries.ENVIRONMENT_ATTRIBUTE, DebugEntries.VISUALIZE_ENVIRONMENT_ATTRIBUTE), DebugOptionsScreen.visibleEntries("environment_attribute"))
        assertTrue(DebugOptionsScreen.visibleEntries("fps").contains(DebugEntries.FPS))
        assertTrue(DebugOptionsScreen.isDimmed(DebugEntries.STRUCTURES, reduced = true))
        assertFalse(DebugOptionsScreen.isDimmed(DebugEntries.FPS, reduced = true))
        assertTrue(DebugOptionsScreen.isDimmed(DebugEntries.PLAYER_POSITION, reduced = true))
    }

    @Test
    fun `profiler digits, hitboxes, world visualizers and game test highlights`() {
        assertEquals(0, DebugChartsElement.digit(org.libreblock.config.key.KeyCodes.KEY_0))
        assertEquals(0, DebugChartsElement.digit(org.libreblock.config.key.KeyCodes.KEY_KP_0))
        assertEquals(9, DebugChartsElement.digit(org.libreblock.config.key.KeyCodes.KEY_KP_9))
        assertNull(DebugChartsElement.digit(org.libreblock.config.key.KeyCodes.KEY_A))

        assertTrue(org.libreblock.gui.rendering.entities.feature.hitbox.HitboxFeature.shouldSkip(invisible = true, isCameraEntity = false, firstPerson = false))
        assertTrue(org.libreblock.gui.rendering.entities.feature.hitbox.HitboxFeature.shouldSkip(invisible = false, isCameraEntity = true, firstPerson = true))
        assertFalse(org.libreblock.gui.rendering.entities.feature.hitbox.HitboxFeature.shouldSkip(invisible = false, isCameraEntity = true, firstPerson = false))
        val pBox = org.libreblock.gui.rendering.entities.feature.hitbox.HitboxFeature.passengerBox(1.0, 2.0, 3.0, vehicleWidth = 1.4, riderWidth = 0.6)
        assertEquals(0.7, pBox.min.x, 1e-6)
        assertEquals(1.3, pBox.max.x, 1e-6)
        assertEquals(2.0625, pBox.max.y, 1e-6)

        val water = org.libreblock.gui.rendering.debug.WorldDebugRenderer.waterLevelBox(4, 60, -2, 0.875)
        assertEquals(4.01, water.min.x, 1e-6)
        assertEquals(60.875, water.max.y, 1e-6)
        val hm = org.libreblock.gui.rendering.debug.WorldDebugRenderer.heightmapBox(0, 64, 0, 2)
        assertEquals(64.0 + 2 * 0.09375, hm.min.y, 1e-6)
        assertEquals(0xFFFF00FF.toInt(), org.libreblock.gui.rendering.debug.WorldDebugRenderer.HEIGHTMAP_COLORS[2])
        assertEquals(0x6000FF00, org.libreblock.gui.rendering.debug.WorldDebugRenderer.intersectionColor(0))
        assertEquals(0x600000FF, org.libreblock.gui.rendering.debug.WorldDebugRenderer.intersectionColor(1))
        assertEquals(0x60333333, org.libreblock.gui.rendering.debug.WorldDebugRenderer.intersectionColor(2))

        val subscriber = org.libreblock.data.debug.DebugSubscriber()
        val abs = org.libreblock.data.world.positions.BlockPosition(10, 64, 20)
        val rel = org.libreblock.data.world.positions.BlockPosition(1, 2, 3)
        subscriber.highlight(abs, rel, now = 1000L)
        assertEquals(1, subscriber.highlights(now = 11000L).size)
        assertTrue(subscriber.highlights(now = 11001L).isEmpty())
    }
}
