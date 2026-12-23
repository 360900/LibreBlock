/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */


package org.libreblock.gui.rendering.entities.model.code

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs.isUpsideDown
import kotlin.math.PI
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of rendering/entity-models, common renderer pipeline (behaviors 4, 7, 9 to 12). */
class EntityRenderLogicTest {

    private fun assertMatrix(expected: MMat4f, actual: MMat4f) {
        for (row in 0 until 4) for (column in 0 until 4) {
            assertTrue(abs(expected[row, column] - actual[row, column]) < 1.0E-5f, "[$row,$column] expected ${expected[row, column]} but was ${actual[row, column]}")
        }
    }

    private fun MMat4f.flipAndDrop() = apply {
        scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
        translateAssign(Vec3f(0.0f, -1.501f, 0.0f))
    }

    @Test
    fun `body rotation 0 turns 180 around Y and drops 1_501`() {
        val expected = MMat4f().apply { rotateYAssign(PI.toFloat()) }.flipAndDrop()
        assertMatrix(expected, EntityRenderLogic.placement(EntityRenderLogic.Placement(bodyRotation = 0.0f)))
    }

    @Test
    fun `upside down raises by height plus 0_1 and turns around Z`() {
        val expected = MMat4f().apply {
            rotateYAssign(PI.toFloat())
            translateAssign(Vec3f(0.0f, 1.9f, 0.0f))
            rotateZAssign(PI.toFloat())
        }.flipAndDrop()
        assertMatrix(expected, EntityRenderLogic.placement(EntityRenderLogic.Placement(bodyRotation = 0.0f, height = 1.8f, upsideDown = true)))
    }

    @Test
    fun `sleeping in a south bed steps back by the standing eye height and turns by the bed angle`() {
        assertEquals(90.0f, EntityRenderLogic.bedAngle(Directions.SOUTH))
        assertEquals(0.0f, EntityRenderLogic.bedAngle(Directions.WEST))
        assertEquals(270.0f, EntityRenderLogic.bedAngle(Directions.NORTH))
        assertEquals(180.0f, EntityRenderLogic.bedAngle(Directions.EAST))
        val expected = MMat4f().apply {
            translateAssign(Vec3f(0.0f, 0.0f, -1.52f))
            rotateYAssign(EntityRenderLogic.rad(90.0f))
            rotateZAssign(EntityRenderLogic.rad(90.0f))
            rotateYAssign(EntityRenderLogic.rad(270.0f))
        }.flipAndDrop()
        val placement = EntityRenderLogic.Placement(bodyRotation = 33.0f, sleeping = true, bedStep = Directions.SOUTH.vectorf, bedAngle = 90.0f, sleepingEyeHeight = 1.62f)
        assertMatrix(expected, EntityRenderLogic.placement(placement))
    }

    @Test
    fun `death replaces the upside down branch`() {
        val fall = EntityRenderLogic.deathFall(10.0f)
        val expected = MMat4f().apply {
            rotateYAssign(PI.toFloat())
            rotateZAssign(EntityRenderLogic.rad(fall))
        }.flipAndDrop()
        assertMatrix(expected, EntityRenderLogic.placement(EntityRenderLogic.Placement(bodyRotation = 0.0f, upsideDown = true, deathTime = 10.0f)))
    }

    @Test
    fun `death fall is capped at the flip angle`() {
        assertEquals(0.0f, EntityRenderLogic.deathFall(0.0f))
        assertEquals(90.0f, EntityRenderLogic.deathFall(20.0f))
        assertEquals(180.0f, EntityRenderLogic.deathFall(40.0f, 180.0f))
        assertEquals(kotlin.math.sqrt(9.0f / 20.0f * 1.6f) * 90.0f, EntityRenderLogic.deathFall(10.0f), 1.0E-4f)
    }

    @Test
    fun `upside down names`() {
        assertTrue(isUpsideDown(false, "Dinnerbone", avatar = true, cape = true))
        assertFalse(isUpsideDown(false, "Dinnerbone", avatar = true, cape = false))
        assertFalse(isUpsideDown(true, "Grumm", avatar = true, cape = false))
        assertFalse(isUpsideDown(true, "Alex", avatar = true, cape = true))
        assertTrue(isUpsideDown(true, "Grumm", avatar = true, cape = true))
        assertTrue(isUpsideDown(false, "Grumm", avatar = false, cape = false))
        assertFalse(isUpsideDown(false, "Dinnerbone!", avatar = false, cape = false))
        assertTrue(isUpsideDown(false, "Grumm", avatar = false, cape = false))
        assertFalse(isUpsideDown(false, null, avatar = false, cape = false))
        assertTrue(isUpsideDown(false, "Grumm", avatar = true, cape = true), "a mannequin uses its custom name")
        assertFalse(isUpsideDown(false, "Grumm", avatar = true, cape = false))
    }

    @Test
    fun `shadow distance and strength factors`() {
        assertTrue(EntityRenderLogic.shadowStrengthFactor(16.0 * 16.0, 1.0f) <= 0.0f)
        assertEquals(0.75f, EntityRenderLogic.shadowStrengthFactor(8.0 * 8.0, 1.0f))
        assertEquals(0.5f, EntityRenderLogic.shadowRadius(0.5f, 2.0f, 0.5f))
        assertEquals(32.0f, EntityRenderLogic.shadowRadius(20.0f, 4.0f))
    }

    @Test
    fun `score text then name 0_25875 lower`() {
        assertEquals(0.25875f, EntityRenderLogic.NAME_TAG_STEP, 1.0E-6f)
    }

    @Test
    fun `riding body rotation clamps the head difference`() {
        assertEquals(0.0f, EntityRenderLogic.ridingBodyRotation(0.0f, 10.0f), 1.0E-4f)
        assertEquals(100.0f - 85.0f + 85.0f * 0.2f, EntityRenderLogic.ridingBodyRotation(0.0f, 100.0f), 1.0E-4f)
    }

    @Test
    fun `a dead sleeper keeps the bed offset and gets the death roll instead of the bed rotation`() {
        val placement = EntityRenderLogic.Placement(bodyRotation = 30.0f, deathTime = 10.0f, sleeping = true, bedStep = Vec3f(0.0f, 0.0f, -1.0f), bedAngle = 270.0f, sleepingEyeHeight = 1.62f)
        assertMatrix(MMat4f().apply { rotateZAssign(EntityRenderLogic.rad(EntityRenderLogic.deathFall(10.0f))) }, MMat4f().also { EntityRenderLogic.rotations(it, placement) })
        val none: (MMat4f) -> Unit = {}
        assertMatrix(EntityRenderLogic.placement(placement.copy(deathTime = 0.0f), none), EntityRenderLogic.placement(placement, none))
    }
}
