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
import de.bixilon.kmath.vec.vec3.i.Vec3i
import org.junit.jupiter.api.Test
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec.PitchDirection
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.libreblock.physics.VanillaMath

/** Test vectors of spec world/waypoints. */
class WaypointSpecTest {

    @Test
    fun `dot x at the yaw range edges`() {
        assertFalse(HudSpec.locatorVisible(-60.0f))
        assertTrue(HudSpec.locatorVisible(-59.99f))
        assertEquals(389, HudSpec.locatorDotX(960, -59.99f))
        assertEquals(476, HudSpec.locatorDotX(960, 0.0f))
        assertTrue(HudSpec.locatorVisible(60.0f))
        assertEquals(562, HudSpec.locatorDotX(960, 60.0f))
        assertFalse(HudSpec.locatorVisible(60.01f))
    }

    @Test
    fun `third person front view yaw`() {
        val yaw = VanillaMath.wrapDegrees(0.0f - 180.0f)
        assertEquals(-180.0f, yaw)
        val camera = Vec3d(0.5, 64.5, 0.5)
        val south = HudSpec.positionTarget(Vec3i(0, 64, 10), null, null, 0.0f, 0.0f)
        val north = HudSpec.positionTarget(Vec3i(0, 64, -10), null, null, 0.0f, 0.0f)
        assertEquals(Vec3d(0.5, 64.5, 10.5), south)
        assertEquals(0.0f, HudSpec.waypointAngle(camera.x - south.x, camera.z - south.z))
        assertFalse(HudSpec.locatorVisible(HudSpec.yawAngle(HudSpec.waypointAngle(camera.x - south.x, camera.z - south.z), yaw)))
        val northAngle = HudSpec.waypointAngle(camera.x - north.x, camera.z - north.z)
        assertEquals(180.0f, northAngle, 0.001f)
        val relative = HudSpec.yawAngle(northAngle, yaw)
        assertEquals(0.0f, relative, 0.001f)
        assertEquals(476, HudSpec.locatorDotX(960, relative))
    }

    @Test
    fun `entity eye snapping`() {
        val block = Vec3i(10, 64, 10)
        val previous = Vec3d(10.0, 64.0, 11.0)
        val current = Vec3d(12.0, 64.0, 11.0)
        assertEquals(Vec3d(11.0, 65.62, 11.0), round(HudSpec.positionTarget(block, current, previous, 0.5f, 1.62f)))
        assertEquals(Vec3d(12.0, 65.62, 11.0), round(HudSpec.positionTarget(block, current, previous, 1.0f, 1.62f)))
        assertEquals(Vec3d(10.5, 64.5, 10.5), HudSpec.positionTarget(block, Vec3d(13.0, 64.0, 11.0), previous, 0.5f, 1.62f))
        assertEquals(HudSpec.waypointDistance(1.5, -0.5, 0.5), HudSpec.positionDistance(block, current))
    }

    private fun round(vec: Vec3d) = Vec3d(Math.round(vec.x * 1000) / 1000.0, Math.round(vec.y * 1000) / 1000.0, Math.round(vec.z * 1000) / 1000.0)

    @Test
    fun `chunk distance uses floored feet y`() {
        val feet = Vec3d(24.5, -0.3, 8.5)
        assertEquals(0.2f, HudSpec.chunkDistance(1, 0, feet), 0.0001f)
    }

    @Test
    fun `style sprites`() {
        val two = HudSpec.Style(100.0f, 300.0f, listOf("s0", "s1"))
        assertEquals("s0", HudSpec.styleSprite(two, 99.9f))
        assertEquals("s1", HudSpec.styleSprite(two, 100.0f))
        assertEquals("s1", HudSpec.styleSprite(two, 300.0f))

        val three = HudSpec.Style(100.0f, 300.0f, listOf("s0", "s1", "s2"))
        assertEquals("s0", HudSpec.styleSprite(three, 99.9f))
        assertEquals("s1", HudSpec.styleSprite(three, 100.0f))
        assertEquals("s1", HudSpec.styleSprite(three, 299.9f))
        assertEquals("s2", HudSpec.styleSprite(three, 300.0f))

        val five = HudSpec.Style(100.0f, 300.0f, listOf("s0", "s1", "s2", "s3", "s4"))
        assertEquals("s0", HudSpec.styleSprite(five, 99.9f))
        assertEquals("s1", HudSpec.styleSprite(five, 100.0f))
        assertEquals("s1", HudSpec.styleSprite(five, 166.0f))
        assertEquals("s2", HudSpec.styleSprite(five, 167.0f))
        assertEquals("s3", HudSpec.styleSprite(five, 234.0f))
        assertEquals("s4", HudSpec.styleSprite(five, 300.0f))
    }

    @Test
    fun `style files`() {
        assertEquals(HudSpec.Style(128.0f, 332.0f, listOf("a", "other:b")), HudSpec.parseStyle(mapOf("sprites" to listOf("minecraft:a", "other:b"))))
        assertEquals(HudSpec.Style(1.0f, 60000000.0f, listOf("a")), HudSpec.parseStyle(mapOf("near_distance" to 1, "far_distance" to 60000000, "sprites" to listOf("a"))))
        assertNull(HudSpec.parseStyle(mapOf("near_distance" to 0, "sprites" to listOf("a"))))
        assertNull(HudSpec.parseStyle(mapOf("near_distance" to 400, "sprites" to listOf("a"))))
        assertNull(HudSpec.parseStyle(mapOf("near_distance" to 100, "far_distance" to 100, "sprites" to listOf("a"))))
        assertNull(HudSpec.parseStyle(mapOf("far_distance" to 60000001, "sprites" to listOf("a"))))
        assertNull(HudSpec.parseStyle(mapOf("sprites" to emptyList<String>())))
        assertNull(HudSpec.parseStyle(mapOf("near_distance" to 100)))
        assertNull(HudSpec.parseStyle(mapOf("sprites" to listOf("Bad"))))
        assertEquals("hud/locator_bar_dot/a", HudSpec.dotSprite("a"))
        assertEquals("other:hud/locator_bar_dot/b", HudSpec.dotSprite("other:b"))
        assertEquals("missingno", HudSpec.styleSprite(HudSpec.style("minecraft:unknown"), 50.0f))
    }

    private fun project(x: Float, y: Float, z: Float, pitch: Float) = HudSpec.projectWaypoint(x, y, z, 0.0f, pitch, 70.0f, 512.0f)

    @Test
    fun `reversed z pitch arrows`() {
        val (behindY, behindZ) = project(0.0f, 1.0f, 3.0f, 75.0f)
        assertEquals(-23.79f, behindY, 0.01f)
        assertEquals(-0.264f, behindZ, 0.001f)
        assertEquals(PitchDirection.DOWN, HudSpec.pitchDirection(behindY.toDouble(), behindZ.toDouble()))

        val (closeY, closeZ) = project(0.0f, 0.02f, 0.02f, 0.0f)
        assertEquals(1.428f, closeY, 0.001f)
        assertEquals(2.5f, closeZ, 0.001f)
        assertEquals(PitchDirection.DOWN, HudSpec.pitchDirection(closeY.toDouble(), closeZ.toDouble()))

        val (spuriousY, spuriousZ) = project(0.0f, 0.01f, 0.02f, 0.0f)
        assertEquals(0.714f, spuriousY, 0.001f)
        assertEquals(2.5f, spuriousZ, 0.001f)
        assertEquals(PitchDirection.UP, HudSpec.pitchDirection(spuriousY.toDouble(), spuriousZ.toDouble()))

        val (aboveY, aboveZ) = project(0.0f, 2.0f, 2.0f, 0.0f)
        assertEquals(1.428f, aboveY, 0.001f)
        assertEquals(0.0249f, aboveZ, 0.0001f)
        assertEquals(PitchDirection.UP, HudSpec.pitchDirection(aboveY.toDouble(), aboveZ.toDouble()))
    }

    private fun bar(start: Int, tick: Int, experience: Boolean = true) = HudSpec.contextualBar(true, false, experience, false, HudSpec.experienceRecent(start, tick))

    @Test
    fun `two step experience priming`() {
        var start = HudSpec.EXPERIENCE_UNSET
        start = HudSpec.experienceStart(start, 0.0f, 0.0f, 5)
        assertEquals(Int.MIN_VALUE, start)
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(start, 5))
        start = HudSpec.experienceStart(start, 0.0f, 0.25f, 10)
        assertEquals(Int.MIN_VALUE + 1, start)
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(start, 10))
        start = HudSpec.experienceStart(start, 0.25f, 0.5f, 20)
        assertEquals(20, start)
        assertEquals(HudSpec.ContextualBar.EXPERIENCE, bar(start, 20))
        assertEquals(HudSpec.ContextualBar.EXPERIENCE, bar(start, 119))
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(start, 120))
        assertEquals(20, HudSpec.experienceStart(start, 0.5f, 0.5f, 30))
    }

    @Test
    fun `non zero login progress arms the timer`() {
        var start = HudSpec.experienceStart(HudSpec.EXPERIENCE_UNSET, 0.0f, 0.4f, 1)
        assertEquals(Int.MIN_VALUE + 1, start)
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(start, 1))
        start = HudSpec.experienceStart(start, 0.4f, 0.6f, 50)
        assertEquals(HudSpec.ContextualBar.EXPERIENCE, bar(start, 149))
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(start, 150))
    }

    @Test
    fun `container tick disarms the sentinel`() {
        var start = 50
        assertEquals(HudSpec.ContextualBar.EXPERIENCE, bar(start, 149))
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(start, 150))
        start = HudSpec.experienceStart(start, 0.0f, 0.25f, 200)
        assertEquals(200, start)
        assertEquals(HudSpec.ContextualBar.EXPERIENCE, bar(start, 299))
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(start, 300))
    }

    @Test
    fun `timer overflow and bar choice`() {
        assertFalse(HudSpec.experienceRecent(Int.MIN_VALUE, 0))
        assertFalse(HudSpec.experienceRecent(Int.MIN_VALUE + 1, 0))
        assertFalse(HudSpec.experienceRecent(Int.MAX_VALUE - 50, Int.MAX_VALUE - 50))
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(Int.MIN_VALUE, 1000))
        assertEquals(HudSpec.ContextualBar.LOCATOR, bar(1000, 1000, experience = false))
    }

    @Test
    fun `horizon arrows`() {
        assertEquals(PitchDirection.DOWN, HudSpec.horizonDirection(-90.0f, 70.0f))
        assertEquals(PitchDirection.DOWN, HudSpec.horizonDirection(-35.1f, 70.0f))
        assertEquals(PitchDirection.NONE, HudSpec.horizonDirection(0.0f, 70.0f))
        assertEquals(PitchDirection.UP, HudSpec.horizonDirection(35.1f, 70.0f))
        assertEquals(PitchDirection.UP, HudSpec.horizonDirection(90.0f, 70.0f))
    }
}
