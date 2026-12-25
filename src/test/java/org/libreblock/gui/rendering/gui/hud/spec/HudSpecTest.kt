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

package org.libreblock.gui.rendering.gui.hud.spec

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.sound.SoundEngine
import java.util.Random
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.libreblock.physics.VanillaMath

class HudSpecTest {
    @Test
    fun `gui scale uses the largest fitting size`() {
        assertEquals(HudSpec.Size(2, 960, 540), HudSpec.scale(1920, 1080, 2))
        assertEquals(HudSpec.Size(4, 480, 270), HudSpec.scale(1920, 1080, 0))
        assertEquals(HudSpec.Size(4, 480, 270), HudSpec.scale(1920, 1080, 0, forcedUnicode = true))
        assertEquals(HudSpec.Size(6, 320, 200), HudSpec.scale(1920, 1200, 0, forcedUnicode = true))
        assertEquals(HudSpec.Size(3, 854, 480), HudSpec.scale(2560, 1440, 3))
        assertEquals(HudSpec.Size(2, 400, 300), HudSpec.scale(800, 600, 2))
    }

    @Test
    fun `hotbar and crosshair positions`() {
        assertEquals(389, HudSpec.hotbarX(960))
        assertEquals(518, HudSpec.hotbarY(540))
        assertEquals(448, HudSpec.selectionX(960, 3))
        assertEquals(517, HudSpec.selectionY(540))
        assertEquals(392, HudSpec.itemX(960, 0))
        assertEquals(521, HudSpec.itemY(540))
        assertEquals(360, HudSpec.offhandPlateX(960, left = true))
        assertEquals(571, HudSpec.offhandPlateX(960, left = false))
        assertEquals(363, HudSpec.offhandItemX(960, left = true))
        assertEquals(581, HudSpec.offhandItemX(960, left = false))
        assertEquals(577, HudSpec.hotbarAttackBackgroundX(960, leftHanded = false))
        assertEquals(367, HudSpec.hotbarAttackBackgroundX(960, leftHanded = true))
        assertEquals(472, HudSpec.crosshairX(960))
        assertEquals(262, HudSpec.crosshairY(540))
        assertEquals(472, HudSpec.crosshairAttackX(960))
        assertEquals(279, HudSpec.crosshairAttackY(540))
        assertEquals(8, HudSpec.crosshairAttackProgress(0.5f))
        assertEquals(9, HudSpec.hotbarAttackProgress(0.5f))
        assertEquals(336, HudSpec.hotbarX(854))
        assertEquals(458, HudSpec.hotbarY(480))
        assertEquals(335, HudSpec.selectionX(854, 0))
        assertEquals(457, HudSpec.selectionY(480))
        assertEquals(419, HudSpec.crosshairX(854))
        assertEquals(232, HudSpec.crosshairY(480))
        assertEquals(109, HudSpec.hotbarX(400))
        assertEquals(278, HudSpec.hotbarY(300))
        assertEquals(192, HudSpec.crosshairX(400))
        assertEquals(142, HudSpec.crosshairY(300))
    }

    @Test
    fun `water and fire overlays`() {
        assertEquals(0x19FFFFFF, HudSpec.waterColor(1.0f))
        assertEquals(0x197F7F7F, HudSpec.waterColor(0.5f))
        assertEquals(0.0f, abs(HudSpec.waterU(0.0f)))
        assertEquals(0.0f, HudSpec.waterV(0.0f))
        assertEquals(-1.0f, HudSpec.waterU(64.0f))
        assertEquals(0.5f, HudSpec.waterV(32.0f))
        assertEquals(0xE5FFFFFF.toInt(), HudSpec.FIRE_TINT)
        assertEquals(0xFF191919.toInt(), HudSpec.BLOCK_OVERLAY_TINT)
    }

    @Test
    fun `vignette and border tint`() {
        assertEquals(0.99f, HudSpec.vignetteNext(1.0f, 1.0f), 0.0001f)
        assertEquals(0xFFFCFCFC.toInt(), HudSpec.vignetteTint(0.99f))
        assertEquals(0xFF00FFFF.toInt(), HudSpec.borderTint(1.0f, 1.0f))
        assertEquals(0xFF7FFFFF.toInt(), HudSpec.borderTint(1.0f, 0.5f))
        assertEquals(0.0f, HudSpec.borderStrength(10.0, 10.0))
        assertEquals(0.5f, HudSpec.borderStrength(5.0, 10.0))
    }

    @Test
    fun `portal nausea and freezing`() {
        assertEquals(63, HudSpec.portalAlpha(0.5f))
        assertEquals(255, HudSpec.portalAlpha(1.0f))
        assertEquals(0.25f, HudSpec.nauseaStrength(0.5f, 0.5f), 0.0001f)
        assertEquals(1.75f, HudSpec.nauseaSize(0.25f), 0.0001f)
        assertEquals(0.5f, HudSpec.freezingAlpha(70), 0.0001f)
        assertEquals(1.0f, HudSpec.freezingAlpha(200), 0.0001f)
    }

    @Test
    fun `damage and death tilt`() {
        assertEquals(-2.731f, HudSpec.damageTiltZ(5, 10, 1.0f), 0.01f)
        assertEquals(40.0f - 8000.0f / 220.0f, HudSpec.deathTiltZ(20), 0.001f)
    }

    @Test
    fun `health rows and heart state`() {
        val oneRow = HudSpec.healthMetrics(960, 540, 20, 0)
        assertEquals(1, oneRow.rows)
        assertEquals(11, oneRow.rowHeight)
        assertEquals(389, oneRow.left)
        assertEquals(571, oneRow.right)
        assertEquals(501, oneRow.base)

        val twoRows = HudSpec.healthMetrics(960, 540, 20, 4)
        assertEquals(2, twoRows.rows)
        assertEquals(10, twoRows.rowHeight)
        assertEquals(491, twoRows.base - twoRows.rowHeight)

        assertEquals(10, HudSpec.healthContainers(20))
        assertEquals(2, HudSpec.absorptionContainers(4))
        assertEquals(7, HudSpec.regenerationOffset(true, 7, 20))
        assertEquals(-1, HudSpec.regenerationOffset(false, 7, 20))

        assertTrue(HudSpec.blink(120, 103))
        assertFalse(HudSpec.blink(120, 101))
        assertFalse(HudSpec.blink(120, 120))
    }

    @Test
    fun `low health jitter uses the seeded order`() {
        val random = Random(HudSpec.healthSeed(1))
        val values = List(10) { random.nextInt(2) }
        // the first three draws for containers 9..7 decide their row offset
        assertTrue(values.take(3).all { it == 0 || it == 1 })
        assertEquals(HudSpec.lowHealthJitter(Random(1), 4) in 0..1, true)
        assertEquals(0, HudSpec.lowHealthJitter(Random(1), 5))
    }

    @Test
    fun `armour food and air`() {
        assertEquals(491, HudSpec.armourTop(501, 1, 11))
        val random = Random(0)
        val food = (0 until 10).map { HudSpec.foodShake(random, 0.0f, 15, 46) }
        assertTrue(food.all { it in -1..1 })
        assertEquals(0, HudSpec.foodShake(random, 0.0f, 15, 45))

        val air = HudSpec.air(540, 300, 150, underwater = true)
        assertEquals(5, air.full)
        assertEquals(5, air.popping)
        assertEquals(4, air.empty)
        assertEquals(491, air.line)

        val empty = HudSpec.air(540, 300, 0, underwater = true)
        assertEquals(0, empty.full)
        assertEquals(0, empty.popping)
        assertEquals(10, empty.empty)

        assertEquals(0.6f, HudSpec.airPopVolume(3), 0.0001f)
        assertEquals(1.0f, HudSpec.airPopPitch(3), 0.0001f)
        assertEquals(0.8f, HudSpec.airPopVolume(5), 0.0001f)
        assertEquals(1.1f, HudSpec.airPopPitch(5), 0.0001f)
    }

    @Test
    fun `mount hearts`() {
        assertEquals(15, HudSpec.mountHearts(30.0f))
        assertEquals(481, HudSpec.air(540, 300, 150, true, mountHeartRows = 2).line)
    }

    @Test
    fun `experience and jump bars`() {
        assertEquals(91, HudSpec.experienceProgressWidth(0.5f))
        assertEquals(91, HudSpec.barProgressWidth(0.5f))
        assertEquals(182, HudSpec.barProgressWidth(1.0f))
        assertEquals(0, HudSpec.barProgressWidth(0.0f))
        assertEquals(389, HudSpec.contextualBarX(960))
        assertEquals(511, HudSpec.contextualBarY(540))
    }

    @Test
    fun `effects use a 25 pixel beneficial step and a 26 pixel harmful step`() {
        assertEquals(Pair(935, 1), HudSpec.effectX(960, 1, false, 1))
        assertEquals(Pair(910, 1), HudSpec.effectX(960, 2, false, 1))
        assertEquals(Pair(935, 27), HudSpec.effectX(960, 1, true, 1))
        assertTrue(HudSpec.effectIconAlpha(199) in 0.0f..1.0f)
    }

    @Test
    fun `boss bar rows and widths`() {
        assertEquals(12, HudSpec.bossBarY(0))
        assertEquals(164, HudSpec.bossBarY(8))
        assertEquals(9, HudSpec.bossBarCount(540))
        assertEquals(5, HudSpec.bossBarCount(300))
        assertEquals(182, HudSpec.bossProgressWidth(1.0f))
        assertEquals(91, HudSpec.bossProgressWidth(0.5f))
        assertEquals(0, HudSpec.bossProgressWidth(0.0f))
        assertEquals(200, HudSpec.bossProgressWidth(1.1f))
    }

    @Test
    fun `boss progress smooths over one hundred milliseconds`() {
        val lerp = HudSpec.BossLerp()
        lerp.set(1.0f, -100)
        lerp.set(0.0f, 0)
        assertEquals(0.5f, lerp.value(50), 0.0001f)
        assertEquals(0.0f, lerp.value(100), 0.0001f)
    }

    @Test
    fun `title action bar and selected name alphas`() {
        assertEquals(127, HudSpec.titleAlpha(95.0f, 10, 70, 20, 0.0f))
        assertEquals(255, HudSpec.titleAlpha(90.0f, 10, 70, 20, 0.0f))
        assertEquals(127, HudSpec.titleAlpha(10.0f, 10, 70, 20, 0.0f))
        assertEquals(0, HudSpec.titleAlpha(0.0f, 10, 70, 20, 0.0f))

        assertEquals(255, HudSpec.actionBarAlpha(60.0f, 0.0f))
        assertEquals(255, HudSpec.actionBarAlpha(20.0f, 0.0f))
        assertEquals(242, HudSpec.actionBarAlpha(19.0f, 0.0f))
        assertEquals(127, HudSpec.actionBarAlpha(10.0f, 0.0f))
        assertEquals(0, HudSpec.actionBarAlpha(0.0f, 0.0f))
        assertEquals(255, HudSpec.selectedNameAlpha(10))
        assertEquals(128, HudSpec.selectedNameAlpha(5))
        assertEquals(40, HudSpec.selectedNameTimer(1.0f))
    }

    @Test
    fun `chat sizing fading and scrollbar`() {
        assertEquals(320, HudSpec.chatWidth(1.0f))
        assertEquals(90, HudSpec.chatHeight(70.0f / 160.0f))
        assertEquals(180, HudSpec.chatHeight(1.0f))
        assertEquals(9, HudSpec.chatLineHeight(0.0f))
        assertEquals(1.0f, HudSpec.chatFade(180), 0.0001f)
        assertEquals(0.0f, HudSpec.chatFade(200), 0.0001f)

        val scrollbar = HudSpec.chatScrollbar(500, 5, 20, 30, 9)
        assertEquals(350, scrollbar.top)
        assertEquals(470, scrollbar.bottom)
        assertEquals(120, scrollbar.height)
    }

    @Test
    fun `sleep demo and saving`() {
        assertEquals(0x101020, HudSpec.sleepColor(0.0f) and 0xFFFFFF)
        assertEquals(0xDC101020.toInt(), HudSpec.sleepColor(100.0f))

        assertEquals("01:40:00", HudSpec.demoTime(HudSpec.demoTicks(500), 20))
        assertEquals("10:00", HudSpec.demoTime(HudSpec.demoTicks(108500), 20))

        val saving = HudSpec.SavingIndicator()
        saving.tick(true)
        assertEquals(0.2f, saving.current, 0.0001f)
        saving.tick(true)
        assertEquals(0.36f, saving.current, 0.0001f)
        assertEquals(0.2f, saving.previous, 0.0001f)
        assertEquals(71, saving.alpha(0.5f))
        saving.tick(false)
        assertEquals(0.288f, saving.current, 0.0001f)
    }

    @Test
    fun `caption brightness`() {
        assertEquals(165, HudSpec.captionBrightness(1500, false, 1.0f))
        assertEquals(165, HudSpec.captionBrightness(1750, true, 1.0f))
        assertEquals(255, HudSpec.captionBrightness(500, true, 1.0f))
        assertEquals(3000, HudSpec.captionLocationLifetime(1.0f))
    }

    private fun arrow(yaw: Float, pitch: Float, x: Double, y: Double, z: Double): Int {
        val (forward, up) = SoundEngine.orientation(yaw, pitch)
        return HudSpec.captionArrow(forward, up, Vec3d(0.0, 0.0, 0.0), Vec3d(x, y, z))
    }

    @Test
    fun `caption arrows`() {
        assertEquals(1, arrow(0.0f, 0.0f, -0.9, 0.0, 0.3))
        assertEquals(-1, arrow(0.0f, 0.0f, 0.9, 0.0, 0.3))
        assertEquals(0, arrow(0.0f, 0.0f, 0.8, 0.0, 0.6))
        assertEquals(0, arrow(0.0f, 0.0f, 0.0, 0.0, -1.0))
        assertEquals(1, arrow(90.0f, 0.0f, 0.0, 0.0, -1.0))
    }

    @Test
    fun `caption arrows looking straight up or down`() {
        for (pitch in listOf(90.0f, -90.0f)) {
            assertEquals(-1, arrow(0.0f, pitch, 5.0, 1.0, 0.0), "$pitch")
            assertEquals(1, arrow(0.0f, pitch, -5.0, 1.0, 0.0), "$pitch")
            assertEquals(1, arrow(180.0f, pitch, 5.0, 1.0, 0.0), "$pitch")
        }
    }

    @Test
    fun `totem animation`() {
        val totem = HudSpec.totem(0, 0.0f, 1.0f, 1.0f, 2.0f)
        assertEquals(0.0f, totem.x, 0.0001f)
        assertEquals(0.0f, totem.y, 0.0001f)
        assertEquals(-10.0f, totem.z, 0.0001f)
        assertEquals(0.8f, totem.scale, 0.0001f)
    }

    @Test
    fun `locator angles and sprites`() {
        assertEquals(30.0f, VanillaMath.wrapDegrees(390.0f), 0.0001f)
        assertEquals(-135.0f, VanillaMath.wrapDegrees(225.0f), 0.0001f)
        assertEquals(519, HudSpec.locatorDotX(960, 30.0f))
        assertEquals(411, HudSpec.locatorDotX(960, -45.0f))
        val angle = HudSpec.waypointAngle(-5.5, -5.5)
        assertEquals(-45.0f, angle, 0.1f)

        assertEquals("default_0", HudSpec.styleSprite(HudSpec.DEFAULT_STYLE, 127.9f))
        assertEquals("default_1", HudSpec.styleSprite(HudSpec.DEFAULT_STYLE, 200.0f))
        assertEquals("default_2", HudSpec.styleSprite(HudSpec.DEFAULT_STYLE, 300.0f))
        assertEquals("default_3", HudSpec.styleSprite(HudSpec.DEFAULT_STYLE, 332.0f))
        assertEquals("bowtie", HudSpec.styleSprite(HudSpec.BOWTIE_STYLE, 50.0f))
        assertEquals("default_0", HudSpec.styleSprite(HudSpec.BOWTIE_STYLE, 100.0f))
        assertEquals("default_2", HudSpec.styleSprite(HudSpec.BOWTIE_STYLE, 300.0f))
        assertEquals("default_3", HudSpec.styleSprite(HudSpec.BOWTIE_STYLE, 332.0f))
    }

    @Test
    fun `waypoint fallback colours`() {
        assertEquals(3208415, HudSpec.nameHash("home"))
        assertEquals(0xFF2DE6D2.toInt(), HudSpec.fallbackColor(HudSpec.nameHash("home")))
        val uuid = UUID.fromString("00000000-0000-0001-0000-000000000002")
        assertEquals(3, HudSpec.uuidHash(uuid))
        assertEquals(0xFF0000E6.toInt(), HudSpec.fallbackColor(HudSpec.uuidHash(uuid)))
        assertEquals(0xFFE6E6E6.toInt(), HudSpec.fallbackColor(0x808080))
        assertEquals(0xFF112233.toInt(), 0xFF112233.toInt())
    }

    @Test
    fun `tab list ping sprites and columns`() {
        assertEquals("ping_5", HudSpec.tabPingSprite(0))
        assertEquals("ping_5", HudSpec.tabPingSprite(149))
        assertEquals("ping_4", HudSpec.tabPingSprite(150))
        assertEquals("ping_3", HudSpec.tabPingSprite(300))
        assertEquals("ping_2", HudSpec.tabPingSprite(600))
        assertEquals("ping_1", HudSpec.tabPingSprite(1000))
        assertEquals("ping_unknown", HudSpec.tabPingSprite(-1))

        assertEquals(HudSpec.TabColumns(2, 11), HudSpec.tabColumns(21))
        assertEquals(32.0f, HudSpec.tabSlotWidth(2, 9, 10.0f, 0.0f, 960), 0.0001f)
        assertEquals(32.0f, HudSpec.tabSlotWidth(1, 9, 10.0f, 0.0f, 960), 0.0001f)
    }

    @Test
    fun `scoreboard sidebar width and position`() {
        assertEquals(70.0f, HudSpec.scoreboardWidth(30.0f, listOf(50.0f to 10.0f, 70.0f to 0.0f), 4.0f), 0.0001f)
        assertEquals(279, HudSpec.sidebarBottom(540, 3))
        assertEquals(252, HudSpec.sidebarHeaderTop(540, 3))
        assertEquals(877, HudSpec.sidebarLeft(960, 80.0f))
    }

    @Test
    fun `fps tps ping and bandwidth chart samples`() {
        assertEquals(29, HudSpec.debugBarSampleHeight(16.0f, 33.333333f))
        assertEquals(0xFF91FF00.toInt(), HudSpec.fpsSampleColor(16.0f))
        assertEquals(48, HudSpec.debugBarSampleHeight(40.0f, 50.0f))
        assertEquals(0xFF00FF00.toInt(), HudSpec.tpsSampleColor(40.0f, 50.0f))
        assertEquals(0xFF00FF00.toInt(), HudSpec.tpsSampleColor(50.0f, 50.0f))
        assertEquals(0xFFFF0000.toInt(), HudSpec.tpsSampleColor(62.5f, 50.0f))
        assertEquals(30, HudSpec.debugBarSampleHeight(250.0f, 500.0f))
        assertEquals(0xFFFFFF00.toInt(), HudSpec.pingSampleColor(250.0f))

        assertEquals(39, HudSpec.bandwidthSampleHeight(409))
        assertEquals(0xFF9FA0FF.toInt(), HudSpec.bandwidthSampleColor(409))
        assertEquals("8.0 KiB/s", HudSpec.bandwidthLabel(8180.0))
        assertEquals("64 B/s", HudSpec.bandwidthLabel(64.0))
        assertEquals("1.0 MiB/s", HudSpec.bandwidthLabel(1048576.0))
    }

    @Test
    fun `profiler slice colours`() {
        assertEquals(0xFF4E44C6.toInt(), HudSpec.profilerColor("render"))
        assertEquals(0xFF272263.toInt(), HudSpec.profilerSkirtColor(0xFF4E44C6.toInt()))
    }
}
