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


package org.libreblock.gui.rendering.entities.renderer.item

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** The item entity of rendering/entity-models behavior 90 and the ominous item spawner of behavior 85. */
class ItemEntityTest {
    private val delta = 1e-5f

    private fun assertVec(expected: Vec3f, actual: Vec3f) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    @Test
    fun renderedAmounts() {
        assertEquals(listOf(1, 2, 3, 4, 5), listOf(1, 16, 32, 48, 49).map { ItemCluster.amount(it) })
        assertEquals(1, ItemCluster.amount(0))
        assertEquals(2, ItemCluster.amount(2))
        assertEquals(3, ItemCluster.amount(17))
        assertEquals(4, ItemCluster.amount(33))
    }

    @Test
    fun stackOf17() {
        assertEquals(3, ItemCluster.amount(17))
        assertEquals(0.190930f, ItemCluster.bob(20.0f, 0.0f), delta)
        assertEquals(sin(2.0f) * 0.1f + 0.1f, ItemCluster.bob(20.0f, 0.0f), delta)
        assertEquals(1.0f, ItemCluster.spin(20.0f, 0.0f), delta)
        assertEquals(0.0625f, ItemCluster.modelLift(0.0f))
        assertEquals(0.5625f, ItemCluster.modelLift(-0.5f))
    }

    @Test
    fun shadow() {
        assertEquals(0.15f, ItemCluster.SHADOW)
        assertEquals(0.75f, ItemCluster.SHADOW_STRENGTH)
    }

    @Test
    fun flatCluster() {
        // a flat model of depth 0.05: spacing 0.075
        assertEquals(0.075f, ItemCluster.spacing(0.05f), delta)
        // three rendered copies (a count of 17 to 32) start at Z −0.075
        val three = ItemCluster.offsets(ItemCluster.amount(17), 0.05f, 42L)
        assertEquals(listOf(-0.075f, 0.0f, 0.075f), three.map { it.z }.map { Math.round(it * 1e5f) / 1e5f })
        // a count of 3 renders 2 copies, starting at −0.075 × (2 − 1) / 2
        val two = ItemCluster.offsets(ItemCluster.amount(3), 0.05f, 42L)
        assertEquals(-0.0375f, two[0].z, delta)
        assertEquals(0.0375f, two[1].z, delta)
        assertVec(Vec3f(0.0f, 0.0f, -0.075f), three[0])
        for (offset in three.drop(1)) assertTrue(abs(offset.x) <= 0.075f && abs(offset.y) <= 0.075f, "offset $offset")
        assertEquals(three, ItemCluster.offsets(3, 0.05f, 42L))
    }

    @Test
    fun thickCluster() {
        val offsets = ItemCluster.offsets(5, 0.5f, 7L)
        assertVec(Vec3f(0.0f), offsets[0])
        for (offset in offsets.drop(1)) assertTrue(abs(offset.x) <= 0.15f && abs(offset.y) <= 0.15f && abs(offset.z) <= 0.15f, "offset $offset")
        assertEquals(1, ItemCluster.offsets(1, 0.5f, 7L).size)
    }

    @Test
    fun clusterSeed() {
        assertEquals(812L, ItemCluster.seed(800, 12))
    }

    @Test
    fun ominousItemSpawnerAge25() {
        assertEquals(-80.0f, OminousItemSpawnerRenderer.spin(25.0f), delta)
        val matrix = MMat4f().apply { OminousItemSpawnerRenderer.transform(this, 25.0f) }.unsafe
        val expected = MMat4f().apply { scaleAssign(Vec3f(0.5f)); rotateYAssign(rad(280.0f)) }.unsafe
        assertVec(expected * Vec3f(1.0f, 0.0f, 0.0f), matrix * Vec3f(1.0f, 0.0f, 0.0f))
        assertVec(expected * Vec3f(0.0f, 1.0f, 0.0f), matrix * Vec3f(0.0f, 1.0f, 0.0f))
        assertEquals(LightLevel(15, 15), OminousItemSpawnerRenderer.LIGHT)
        // after 50 ticks the scale stays 1
        val grown = MMat4f().apply { OminousItemSpawnerRenderer.transform(this, 60.0f) }.unsafe
        assertEquals(1.0f, (grown * Vec3f(0.0f, 1.0f, 0.0f)).y, delta)
    }
}
