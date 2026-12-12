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

import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.data.world.positions.BlockPosition
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** rendering/entity-light-shadows part B test vectors on a block-free model of the world: [floors] are the Y levels of full cubes. */
class EntityShadowPiecesTest {

    private fun pieces(x: Double, y: Double, z: Double, distance2: Double = 0.0, radius: Float = 0.5f, strength: Float = 1.0f, ambient: Float = 0.0f, floors: Set<Int> = setOf(63), light: (BlockPosition) -> Int = { if (it.y in floors) 0 else 15 }) =
        EntityShadowPieces.pieces(x, y, z, distance2, radius, strength, ambient, { if (it.y in floors) AABB.BLOCK else null }, light)

    private fun cells(pieces: List<EntityShadowPieces.Piece>) = pieces.map { BlockPosition(it.x, it.y, it.z) }

    private fun assertCorners(expected: FloatArray, actual: FloatArray, delta: Float = 1.0E-5f) {
        for (index in expected.indices) assertEquals(expected[index], actual[index], delta, "value $index of ${actual.contentToString()}")
    }

    @Test
    fun `entity on a stone floor`() {
        assertEquals(0.9375f, EntityRenderLogic.shadowStrengthFactor(16.0, 1.0f))
        assertEquals(0.5f, EntityRenderLogic.shadowSearchDepth(0.9375f, 0.5f))
        val pieces = pieces(0.5, 64.0, 0.5, 16.0)
        assertEquals(listOf(BlockPosition(0, 64, 0), BlockPosition(1, 64, 0), BlockPosition(0, 64, 1), BlockPosition(1, 64, 1)), cells(pieces))
        for (piece in pieces) {
            assertEquals(0.46875f, piece.alpha)
            assertEquals(119, piece.alphaByte)
        }
    }

    @Test
    fun `quads of the stone floor`() {
        val pieces = pieces(0.5, 64.0, 0.5, 16.0)
        assertContentEquals(floatArrayOf(-0.5f, 0.0f, -0.5f, 1.0f, 1.0f, -0.5f, 0.0f, 0.5f, 1.0f, 0.0f, 0.5f, 0.0f, 0.5f, 0.0f, 0.0f, 0.5f, 0.0f, -0.5f, 0.0f, 1.0f), EntityShadowPieces.quad(pieces[0], 0.5, 64.0, 0.5, 0.5f))
        assertContentEquals(floatArrayOf(0.5f, 0.0f, -0.5f, 0.0f, 1.0f, 0.5f, 0.0f, 0.5f, 0.0f, 0.0f, 1.5f, 0.0f, 0.5f, -1.0f, 0.0f, 1.5f, 0.0f, -0.5f, -1.0f, 1.0f), EntityShadowPieces.quad(pieces[1], 0.5, 64.0, 0.5, 0.5f))
    }

    @Test
    fun `quads off the block grid`() {
        val pieces = pieces(10.3, 64.0, -5.8).associateBy { BlockPosition(it.x, it.y, it.z) }
        assertCorners(floatArrayOf(-1.3f, 0.0f, -1.2f, 1.8f, 1.7f, -1.3f, 0.0f, -0.2f, 1.8f, 0.7f, -0.3f, 0.0f, -0.2f, 0.8f, 0.7f, -0.3f, 0.0f, -1.2f, 0.8f, 1.7f), EntityShadowPieces.quad(pieces[BlockPosition(9, 64, -7)]!!, 10.3, 64.0, -5.8, 0.5f))
        assertCorners(floatArrayOf(-0.3f, 0.0f, -0.2f, 0.8f, 0.7f, -0.3f, 0.0f, 0.8f, 0.8f, -0.3f, 0.7f, 0.0f, 0.8f, -0.2f, -0.3f, 0.7f, 0.0f, -0.2f, -0.2f, 0.7f), EntityShadowPieces.quad(pieces[BlockPosition(10, 64, -6)]!!, 10.3, 64.0, -5.8, 0.5f))
    }

    @Test
    fun `entity above the floor`() {
        val pieces = pieces(0.5, 65.25, 0.5).filter { it.x == 0 && it.z == 0 }
        assertEquals(listOf(BlockPosition(0, 64, 0)), cells(pieces))
        assertEquals(0.1875f, pieces[0].alpha)
        assertEquals(47, pieces[0].alphaByte)
        assertEquals(-1.25f, EntityShadowPieces.quad(pieces[0], 0.5, 65.25, 0.5, 0.5f)[1])
    }

    @Test
    fun `stacked pieces on glass`() {
        val pieces = pieces(0.5, 64.0, 0.5, floors = setOf(62, 63), light = { 15 }).filter { it.x == 0 && it.z == 0 }
        assertEquals(listOf(BlockPosition(0, 63, 0), BlockPosition(0, 64, 0)), cells(pieces))
        assertEquals(63, pieces[0].alphaByte)
        assertEquals(0.25f, pieces[0].alpha)
        assertEquals(127, pieces[1].alphaByte)
    }

    @Test
    fun `night sky darkening`() {
        val light = EntityShadowPieces.cellLight(0, 0, LightLevel(0, 15), 11, true)
        assertEquals(4, light)
        val brightness = EntityShadowPieces.brightness(light, 0.0f)
        assertEquals(0.08333334f, brightness, 1.0E-7f)
        val alpha = EntityRenderLogic.shadowPieceAlpha(1.0f, 64.0, 64, brightness)
        assertEquals(0.04166667f, alpha, 1.0E-7f)
        assertEquals(10, EntityShadowPieces.Piece(0, 64, 0, alpha, AABB.BLOCK).alphaByte)
    }

    @Test
    fun `cell light 3 gives no piece`() {
        assertEquals(3, EntityShadowPieces.cellLight(0, 0, LightLevel(2, 14), 11, true))
        assertTrue(pieces(0.5, 64.0, 0.5, light = { 3 }).isEmpty())
        assertEquals(2, EntityShadowPieces.cellLight(0, 0, LightLevel(2, 14), 11, false))
    }

    @Test
    fun `nether brightness`() {
        val brightness = EntityShadowPieces.brightness(7, 0.1f)
        assertEquals(0.26153846f, brightness, 1.0E-7f)
        val alpha = EntityRenderLogic.shadowPieceAlpha(1.0f, 64.0, 64, brightness)
        assertEquals(0.13076923f, alpha, 1.0E-7f)
        assertEquals(33, EntityShadowPieces.Piece(0, 64, 0, alpha, AABB.BLOCK).alphaByte)
    }

    @Test
    fun `outside the world limit`() {
        assertEquals(15, EntityShadowPieces.cellLight(30000000, 0, LightLevel.EMPTY, 11, true))
        assertEquals(15, EntityShadowPieces.cellLight(0, -30000001, LightLevel.EMPTY, 11, true))
        assertEquals(0, EntityShadowPieces.cellLight(29999999, -30000000, LightLevel.EMPTY, 11, true))
        assertEquals(1.0f, EntityShadowPieces.brightness(15, 0.0f))
    }

    @Test
    fun `distance limits`() {
        assertEquals(0.0f, EntityRenderLogic.shadowStrengthFactor(256.0, 1.0f))
        assertTrue(pieces(0.5, 64.0, 0.5, 256.0).isEmpty())

        val s = EntityRenderLogic.shadowStrengthFactor(255.0, 1.0f)
        assertEquals(0.00390625f, s)
        assertEquals(-0.9921875f, EntityRenderLogic.shadowSearchDepth(s, 0.5f))
        val far = pieces(0.5, 64.0, 0.5, 255.0)
        assertEquals(setOf(64), far.map { it.y }.toSet())
        assertEquals(0.001953125f, far[0].alpha)
        assertEquals(0, far[0].alphaByte)

        assertTrue(pieces(0.5, 64.7, 0.5, 179.2).isEmpty())
        assertTrue(pieces(0.5, 64.0, 0.5, 0.0, strength = Float.NaN).isEmpty())
    }

    @Test
    fun `negative display strength`() {
        val s = EntityRenderLogic.shadowStrengthFactor(400.0, -1.0f)
        assertEquals(0.5625f, s)
        assertEquals(0.125f, EntityRenderLogic.shadowSearchDepth(s, 1.0f))
        assertTrue(EntityRenderLogic.shadowDrawn(400.0, -1.0f))
        assertEquals(setOf(63, 64), pieces(0.5, 64.0, 0.5, 400.0, radius = 1.0f, strength = -1.0f, floors = setOf(62, 63), light = { 15 }).map { it.y }.toSet())
    }

    @Test
    fun `radius clamped to 32`() {
        val pieces = pieces(0.5, 64.0, 0.5, radius = 40.0f)
        assertEquals(65, pieces.map { it.x }.toSet().size)
        assertContentEquals(EntityShadowPieces.quad(pieces[0], 0.5, 64.0, 0.5, 32.0f), EntityShadowPieces.quad(pieces[0], 0.5, 64.0, 0.5, 40.0f))
    }

    @Test
    fun `no radius no shadow`() {
        assertTrue(pieces(0.5, 64.0, 0.5, radius = 0.0f).isEmpty())
        assertTrue(pieces(0.5, 64.0, 0.5, radius = Float.NaN).isEmpty())
    }

    @Test
    fun `picked up item`() {
        val s = EntityRenderLogic.shadowStrengthFactor(4.0, 0.75f)
        assertEquals(0.73828125f, s)
        assertEquals(0.15f, EntityRenderLogic.shadowSearchDepth(s, 0.15f))
        val pieces = pieces(0.5, 64.3, 0.5, 4.0, radius = 0.15f, strength = 0.75f)
        assertEquals(listOf(BlockPosition(0, 64, 0)), cells(pieces))
        assertEquals(0.29414062f, pieces[0].alpha, 1.0E-7f)
        assertEquals(75, pieces[0].alphaByte)
    }

    @Test
    fun `alpha byte 0 piece is still emitted`() {
        val pieces = pieces(0.5, 64.0, 0.5, light = { if (it.y == 63) 0 else 4 }, strength = 0.01f)
        assertEquals(4, pieces.size)
        assertTrue(pieces.all { it.alphaByte == 0 })
    }
}
