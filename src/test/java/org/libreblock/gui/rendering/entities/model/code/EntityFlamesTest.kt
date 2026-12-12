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

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerMeshes
import org.libreblock.gui.rendering.light.CardinalLights
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** rendering/entity-flames: size rule, quads, vertices, turn, light and the batch limit, with the spec's test vectors. */
class EntityFlamesTest {

    private data class Size(val scale: Float, val height: Float, val truncated: Int, val depth: Float, val count: Int)

    private fun size(width: Float, height: Float): Size {
        val h = EntityFlames.height(width, height)
        return Size(EntityFlames.scale(width), h, h.toInt(), EntityFlames.depth(h), EntityFlames.count(h))
    }

    private fun assertSize(size: Size, scale: Float, height: Float, truncated: Int, depth: Float, count: Int) {
        assertEquals(scale, size.scale, 1.0E-6f)
        assertEquals(height, size.height, 1.0E-6f)
        assertEquals(truncated, size.truncated)
        assertEquals(depth, size.depth, 1.0E-6f)
        assertEquals(count, size.count)
    }

    private fun matrix(width: Float, height: Float, yaw: Float): Mat4f {
        val h = EntityFlames.height(width, height)
        return EntityFlames.matrix(Mat4f(1.0f), EntityFlames.theta(yaw), EntityFlames.scale(width), EntityFlames.depth(h))
    }

    /** Positions of quad [k] in order, with the sprite (0 or 1) and the U and V side of each vertex. */
    private fun quad(width: Float, height: Float, yaw: Float, k: Int): List<Pair<Vec3f, String>> {
        val h = EntityFlames.height(width, height)
        val quad = EntityFlames.quads(EntityFlames.count(h))[k]
        val names = if (quad.sprite == 0) Pair("a", "b") else Pair("c", "e")
        return EntityFlames.vertices(quad).map { EntityFlames.transform(matrix(width, height, yaw), it) to "${names.first}${if (it.highU) 1 else 0}${names.second}${if (it.highV) 1 else 0}" }
    }

    private fun assertQuad(actual: List<Pair<Vec3f, String>>, vararg expected: Pair<Vec3f, String>) {
        assertEquals(expected.map { it.second }, actual.map { it.second })
        for ((index, vertex) in expected.withIndex()) {
            val position = actual[index].first
            assertEquals(vertex.first.x, position.x, 1.0E-5f)
            assertEquals(vertex.first.y, position.y, 1.0E-5f)
            assertEquals(vertex.first.z, position.z, 1.0E-5f)
        }
    }

    @Test
    fun zombieSizeRule() = assertSize(size(0.6f, 1.95f), 0.84f, 2.321429f, 2, 0.26f, 6)

    @Test
    fun zombieQuadsInTheCameraFrame() {
        val s = EntityFlames.scale(0.6f)
        val d = EntityFlames.depth(EntityFlames.height(0.6f, 1.95f))
        val expected = listOf(
            floatArrayOf(0.42f, 0.0f, 1.176f, 0.2184f), floatArrayOf(0.378f, 0.378f, 1.554f, 0.1932f), floatArrayOf(0.3402f, 0.756f, 1.932f, 0.168f),
            floatArrayOf(0.30618f, 1.134f, 2.31f, 0.1428f), floatArrayOf(0.275562f, 1.512f, 2.688f, 0.1176f), floatArrayOf(0.248006f, 1.89f, 3.066f, 0.0924f),
        )
        val quads = EntityFlames.quads(6)
        for ((k, quad) in quads.withIndex()) {
            val (radius, bottom, top, toward) = expected[k].toList()
            assertEquals(radius, s * quad.radius, 1.0E-6f)
            assertEquals(bottom, s * quad.bottom, 1.0E-6f)
            assertEquals(top, s * (quad.bottom + EntityFlames.HEIGHT), 1.0E-6f)
            assertEquals(toward, s * (quad.depth + d), 1.0E-6f)
        }
    }

    @Test
    fun zombieSpritesAndMirroring() {
        val quads = EntityFlames.quads(6)
        assertEquals(listOf(0, 1, 0, 1, 0, 1), quads.map { it.sprite })
        assertEquals(listOf(false, false, true, true, false, false), quads.map { it.mirrored })
    }

    @Test
    fun zombieQuad0AtYaw0AnyPitch() = assertQuad(
        quad(0.6f, 1.95f, 0.0f, 0),
        Vec3f(0.42f, 0.0f, -0.2184f) to "a0b1", Vec3f(-0.42f, 0.0f, -0.2184f) to "a1b1", Vec3f(-0.42f, 1.176f, -0.2184f) to "a1b0", Vec3f(0.42f, 1.176f, -0.2184f) to "a0b0",
    )

    @Test
    fun zombieQuad2AtYaw90() {
        assertEquals((PI / 2.0).toFloat(), EntityFlames.theta(90.0f), 1.0E-6f)
        assertQuad(
            quad(0.6f, 1.95f, 90.0f, 2),
            Vec3f(0.168f, 0.756f, 0.3402f) to "a1b1", Vec3f(0.168f, 0.756f, -0.3402f) to "a0b1", Vec3f(0.168f, 1.932f, -0.3402f) to "a0b0", Vec3f(0.168f, 1.932f, 0.3402f) to "a1b0",
        )
    }

    @Test
    fun zombieQuad3AtYaw0() = assertQuad(
        quad(0.6f, 1.95f, 0.0f, 3),
        Vec3f(0.30618f, 1.134f, -0.1428f) to "c1e1", Vec3f(-0.30618f, 1.134f, -0.1428f) to "c0e1", Vec3f(-0.30618f, 2.31f, -0.1428f) to "c0e0", Vec3f(0.30618f, 2.31f, -0.1428f) to "c1e0",
    )

    @Test
    fun pig() {
        assertSize(size(0.9f, 0.9f), 1.26f, 0.714286f, 0, 0.3f, 2)
        assertQuad(
            quad(0.9f, 0.9f, 0.0f, 0),
            Vec3f(0.63f, 0.0f, -0.378f) to "a0b1", Vec3f(-0.63f, 0.0f, -0.378f) to "a1b1", Vec3f(-0.63f, 1.764f, -0.378f) to "a1b0", Vec3f(0.63f, 1.764f, -0.378f) to "a0b0",
        )
        assertQuad(
            quad(0.9f, 0.9f, 0.0f, 1),
            Vec3f(0.567f, 0.567f, -0.3402f) to "c0e1", Vec3f(-0.567f, 0.567f, -0.3402f) to "c1e1", Vec3f(-0.567f, 2.331f, -0.3402f) to "c1e0", Vec3f(0.567f, 2.331f, -0.3402f) to "c0e0",
        )
    }

    @Test
    fun itemEntity() {
        val size = size(0.25f, 0.25f)
        assertEquals(0.35f, size.scale, 1.0E-6f)
        assertEquals(0.714286f, size.height, 1.0E-6f)
        assertEquals(2, size.count)
        assertEquals(0.175f, size.scale * EntityFlames.RADIUS, 1.0E-6f)
        assertEquals(0.49f, size.scale * EntityFlames.HEIGHT, 1.0E-6f)
        assertEquals(0.105f, size.scale * size.depth, 1.0E-6f)
    }

    @Test
    fun players() {
        assertSize(size(0.6f, 1.8f), 0.84f, 2.142857f, 2, 0.26f, 5)
        assertSize(size(0.6f, 1.5f), 0.84f, 1.785714f, 1, 0.28f, 4)
        assertEquals(-0.125f, PlayerMeshes.crouchOffset(1.0f))
    }

    @Test
    fun heightOfOneStep() {
        assertEquals(1, EntityFlames.count(0.45f))
        assertEquals(2, EntityFlames.count(1.0f / 1.4f))
        assertEquals(0, EntityFlames.count(0.0f))
        assertEquals(0, EntityFlames.count(-1.0f))
        assertEquals(0, EntityFlames.count(Float.NaN))
    }

    @Test
    fun thetaIgnoresPitch() {
        assertEquals(PI.toFloat(), EntityFlames.theta(0.0f))
        val matrix = matrix(0.6f, 1.95f, 0.0f)
        assertEquals(1.0f, EntityFlames.normal(matrix).y, 1.0E-6f)
    }

    @Test
    fun light() {
        assertEquals(12583152, EntityFlames.light(12583152))
        assertEquals(15728880, EntityFlames.light(15728880))
        assertEquals(11534576, EntityFlames.light(11534336))
        assertEquals(EntityLight.pack(EntityLight.flameLight(LightLevel(0, 11))), 11534576)
        assertEquals(EntityLight.pack(EntityLight.flameLight(LightLevel(15, 12))), 12583152)
    }

    @Test
    fun zeroBoxHasNoQuads() {
        assertEquals(0, size(0.0f, 0.0f).count)
        assertEquals(0, size(-1.0f, 1.0f).count)
        assertEquals(0, size(1.0f, -1.0f).count)
        assertEquals(0, size(Float.NaN, 1.0f).count)
    }

    @Test
    fun bothSizesNegativeIsPointReflected() {
        val size = size(-1.0f, -1.0f)
        assertEquals(2, size.count)
        val matrix = matrix(-1.0f, -1.0f, 0.0f)
        val bottom = EntityFlames.transform(matrix, EntityFlames.vertices(EntityFlames.quads(2)[0])[0])
        assertEquals(-0.7f, bottom.x, 1.0E-5f)
        assertEquals(0.42f, bottom.z, 1.0E-5f)
        val top = EntityFlames.transform(matrix, EntityFlames.vertices(EntityFlames.quads(2)[0])[2])
        assertEquals(-1.96f, top.y, 1.0E-5f)
        assertEquals(-1.0f, EntityFlames.normal(matrix).y, 1.0E-6f)
        assertEquals(0.4f, EntityFlames.shade(matrix, CardinalLights.LEVEL), 1.0E-6f)
        assertEquals(1.0f, EntityFlames.shade(matrix(0.6f, 1.95f, 0.0f), CardinalLights.LEVEL), 1.0E-6f)
    }

    @Test
    fun infiniteHeightStopsAtTheFlameCap() {
        assertEquals(Float.POSITIVE_INFINITY, EntityFlames.height(0.0f, 1.0f))
        assertEquals(4096, EntityFlames.FLAME_QUADS)
        assertEquals(EntityFlames.FLAME_QUADS, EntityFlames.count(Float.POSITIVE_INFINITY))
    }

    @Test
    fun hugeHeightNeverDecreases() {
        assertEquals(8388609.0f, 8388609.0f - EntityFlames.STEP)
        assertEquals(EntityFlames.FLAME_QUADS, EntityFlames.count(8388609.0f))
        assertEquals(8388607.5f, 8388608.0f - EntityFlames.STEP)
        assertEquals(8388607.0f, 8388607.5f - EntityFlames.STEP)
        assertEquals(EntityFlames.FLAME_QUADS, EntityFlames.count(8388608.0f))
        assertTrue(EntityFlames.count(8388608.0f, Int.MAX_VALUE) > 4194303)
    }

    @Test
    fun flameCapKeepsShorterFlames() {
        val below = 4095 * EntityFlames.STEP
        assertEquals(EntityFlames.count(below, Int.MAX_VALUE), EntityFlames.count(below))
        assertEquals(4095, EntityFlames.count(4094.5f * EntityFlames.STEP))
        assertEquals(4096, EntityFlames.count(4095.5f * EntityFlames.STEP))
        assertEquals(4096, EntityFlames.count(5000.0f * EntityFlames.STEP))
        assertEquals(5000, EntityFlames.count(4999.5f * EntityFlames.STEP, Int.MAX_VALUE))
        assertEquals(EntityFlames.quads(4096), EntityFlames.quads(5000).take(4096))
    }

    @Test
    fun capAndBatchLimitTogether() {
        val batch = EntityFlames.Batch()
        val count = EntityFlames.count(Float.POSITIVE_INFINITY)
        repeat(1023) { assertEquals(4096, batch.reserve(count)) }
        assertEquals(4095, batch.reserve(count))
        assertEquals(0, batch.reserve(EntityFlames.count(1.0f)))
    }

    @Test
    fun batchLimit() {
        assertEquals(4194303, EntityFlames.MAX_QUADS)
        val batch = EntityFlames.Batch()
        assertEquals(4194000, batch.reserve(4194000))
        assertEquals(303, batch.reserve(304))
        assertEquals(16777212, batch.used)
        assertEquals(0, batch.reserve(1))
        batch.clear()
        assertEquals(6, batch.reserve(6))
    }

    @Test
    fun zombieFlameTop() {
        val size = size(0.6f, 1.95f)
        assertEquals(3.066f, size.scale * (EntityFlames.STEP * (size.count - 1) + EntityFlames.HEIGHT), 1.0E-5f)
        assertEquals(0.26f, size.depth, 1.0E-6f)
    }

    private companion object {
        const val PI = Math.PI
    }
}
