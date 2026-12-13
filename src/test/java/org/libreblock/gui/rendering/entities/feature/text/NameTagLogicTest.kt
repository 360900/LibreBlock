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

package org.libreblock.gui.rendering.entities.feature.text

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityRenderLogic
import org.libreblock.gui.rendering.chunk.entities.model.CodeModelEmitter
import org.libreblock.gui.rendering.chunk.entities.renderer.spawner.SpawnerDisplayRenderer
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import kotlin.math.sqrt
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Test vectors of other/gaps-14. */
class NameTagLogicTest {

    private fun colors(chatOnly: Boolean, option: Float): Pair<Int, Int> {
        val opacity = NameTagLogic.opacity(chatOnly, option)
        return Pair(NameTagLogic.background(opacity), (NameTagLogic.textAlpha(opacity) shl 24) or 0xFFFFFF)
    }

    @Test
    fun `background for chat only by default`() {
        assertEquals(Pair(0x3F000000, 0x7FFFFFFF), colors(true, 0.5f))
    }

    @Test
    fun `opacity 0_5`() {
        assertEquals(Pair(0x7F000000, 0x9FFFFFFF.toInt()), colors(false, 0.5f))
    }

    @Test
    fun `opacity 0_75`() {
        assertEquals(Pair(0xBF000000.toInt(), 0xBFFFFFFF.toInt()), colors(false, 0.75f))
    }

    @Test
    fun `opacity 1`() {
        assertEquals(Pair(0xFF000000.toInt(), 0xDFFFFFFF.toInt()), colors(false, 1.0f))
    }

    @Test
    fun `opacity 0 has no background and the alpha floor`() {
        val (background, text) = colors(false, 0.0f)
        assertEquals(0, background ushr 24)
        assertEquals(0x7FFFFFFF, text)
    }

    @Test
    fun `pass 1 light minimum`() {
        assertEquals(LightLevel(2, 2), NameTagLogic.solidLight(LightLevel(0, 0)))
        assertEquals(LightLevel(7, 2), NameTagLogic.solidLight(LightLevel(7, 1)))
        assertEquals(LightLevel(15, 15), NameTagLogic.solidLight(LightLevel(15, 15)))
    }

    @Test
    fun `pass 1 light of a text display brightness override block 15 sky 0`() {
        assertEquals(LightLevel(15, 2), NameTagLogic.solidLight(LightLevel(15, 0)))
    }

    @Test
    fun `spawner cell light block 0 sky 11`() {
        assertEquals(11534368, NameTagLogic.solidLight(11534336))
        assertEquals(15728880, NameTagLogic.solidLight(15728880))
    }

    @Test
    fun `unobstructed default tag composites to about 223`() {
        val opacity = NameTagLogic.opacity(true, 0.5f)
        val box = 1.0f * (1.0f - (NameTagLogic.background(opacity) ushr 24) / 255.0f)
        assertEquals(0.753f, box, 0.001f)
        val alpha = NameTagLogic.textAlpha(opacity) / 255.0f
        val text = alpha + (1.0f - alpha) * box
        assertEquals(0.876f, text, 0.001f)
        assertEquals(223, (text * 255.0f).toInt())
    }

    @Test
    fun `pen x of text width 31`() {
        assertEquals(-15.5f, NameTagLogic.penX(31.0f))
        assertEquals(-0.3875f, NameTagLogic.penX(31.0f) * NameTagLogic.SCALE, 1.0E-6f)
        assertEquals(-16.0f, NameTagLogic.penX(31.5f))
    }

    private fun point(matrix: Mat4f, x: Float, y: Float) = CodeModelEmitter.transform(matrix, x, y, 0.0f)

    @Test
    fun `extra ears raise the text 0_25 blocks along the camera up`() {
        assertEquals(-10.0f, NameTagLogic.penY(true))
        assertEquals(0.0f, NameTagLogic.penY(false))
        for ((yaw, pitch) in listOf(0.0f to 0.0f, 90.0f to 0.0f, 30.0f to 45.0f)) {
            val matrix = NameTagLogic.matrix(MMat4f().unsafe, 0.0f, 0.0f, 0.0f, yaw, pitch, 0.0f, 0.0f).unsafe
            val raised = point(matrix, 0.0f, NameTagLogic.penY(true))
            val camera = MMat4f().apply { rotateYAssign(Math.toRadians(180.0 - yaw).toFloat()); rotateXAssign(Math.toRadians(180.0 - pitch).toFloat()) }.unsafe
            val up = point(camera, 0.0f, -1.0f)
            assertEquals(0.25f, raised.x * up.x + raised.y * up.y + raised.z * up.z, 1.0E-5f)
            assertEquals(0.25f, sqrt(raised.x * raised.x + raised.y * raised.y + raised.z * raised.z), 1.0E-5f)
        }
    }

    @Test
    fun `text faces the camera with x to its right and y downward`() {
        val matrix = NameTagLogic.matrix(MMat4f().unsafe, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f).unsafe
        val right = point(matrix, 1.0f, 0.0f)
        val down = point(matrix, 0.0f, 1.0f)
        assertEquals(-NameTagLogic.SCALE, right.x, 1.0E-6f)
        assertEquals(-NameTagLogic.SCALE, down.y, 1.0E-6f)
    }

    @Test
    fun `name origin is a step above the score origin`() {
        assertEquals(2.3f, NameTagLogic.height(1.8f, 0.0f), 1.0E-6f)
        assertEquals(2.55875f, NameTagLogic.height(1.8f, NameTagLogic.STEP), 1.0E-6f)
    }

    @Test
    fun `see-through sort keys`() {
        val base = MMat4f().apply { translateAssign(Vec3f(0.0f, 0.0f, 10.0f)) }.unsafe
        val score = NameTagLogic.origin2(base, 0.0f, NameTagLogic.height(1.8f, 0.0f), 0.0f, Vec3f.EMPTY)
        val name = NameTagLogic.origin2(base, 0.0f, NameTagLogic.height(1.8f, NameTagLogic.STEP), 0.0f, Vec3f.EMPTY)
        assertEquals(105.29, score, 1.0E-4)
        assertEquals(106.547, name, 1.0E-3)
        assertTrue(name > score)
    }

    private fun length(matrix: Mat4f, x: Float, y: Float, z: Float): Float {
        val origin = CodeModelEmitter.transform(matrix, 0.0f, 0.0f, 0.0f)
        val point = CodeModelEmitter.transform(matrix, x, y, z)
        return sqrt((point.x - origin.x) * (point.x - origin.x) + (point.y - origin.y) * (point.y - origin.y) + (point.z - origin.z) * (point.z - origin.z))
    }

    @Test
    fun `spawner cave spider lift and text unit`() {
        val frame = BlockEntityRenderLogic.spawnerTransform(37.0f, 0.7f, 0.5f)
        assertEquals(0.53125f, BlockEntityRenderLogic.spawnerScale(0.7f, 0.5f))
        assertEquals(0.265625f, length(frame, 0.0f, NameTagLogic.LIFT, 0.0f), 1.0E-4f)
        val text = NameTagLogic.matrix(frame, 0.0f, NameTagLogic.LIFT, 0.0f, 10.0f, 20.0f, 0.0f, 0.0f).unsafe
        assertEquals(0.01328125f, length(text, 1.0f, 0.0f, 0.0f), 1.0E-5f)
        val lift = CodeModelEmitter.transform(frame, 0.0f, NameTagLogic.LIFT, 0.0f) - CodeModelEmitter.transform(frame, 0.0f, 0.0f, 0.0f)
        assertTrue(lift.y < 0.265625f && lift.y > 0.0f, "the lift runs along the spun and tilted vertical")
    }

    @Test
    fun `spawner zombie lift`() {
        val scale = BlockEntityRenderLogic.spawnerScale(0.6f, 1.95f)
        assertEquals(0.53125f / 1.95f, scale)
        assertEquals(0.272436f, scale, 1.0E-6f)
        assertEquals(0.136218f, length(BlockEntityRenderLogic.spawnerTransform(0.0f, 0.6f, 1.95f), 0.0f, NameTagLogic.LIFT, 0.0f), 1.0E-4f)
    }

    @Test
    fun `spawn data without Pos gates from the world origin`() {
        val gate = SpawnerDisplayRenderer.gatePosition(mutableMapOf("id" to "minecraft:zombie", "CustomNameVisible" to 1.toByte()))
        assertEquals(Vec3d.EMPTY, gate)
        val distance2 = Vec3dUtil.distance2(gate, Vec3d(0.0, 63.0, 0.0))
        assertEquals(3969.0, distance2)
        assertTrue(NameTagLogic.within(distance2, 64.0))
        assertFalse(NameTagLogic.within(distance2, 10.0))
        assertFalse(NameTagLogic.within(Vec3dUtil.distance2(gate, Vec3d(0.0, 64.0, 0.0)), 64.0))
    }

    @Test
    fun `spawn data Pos is the gate position`() {
        val gate = SpawnerDisplayRenderer.gatePosition(mutableMapOf("Pos" to listOf(5.0, 64.0, 5.0)))
        assertEquals(Vec3d(5.0, 64.0, 5.0), gate)
        assertTrue(NameTagLogic.within(Vec3dUtil.distance2(gate, Vec3d(15.0, 64.0, 5.0)), 64.0))
    }

    @Test
    fun `spawn data Pos is clamped`() {
        assertEquals(Vec3d(30000512.0, 20000000.0, 0.0), SpawnerDisplayRenderer.gatePosition(mutableMapOf("Pos" to listOf(40000000.0, 30000000.0, 0.0))))
        assertEquals(Vec3d(-30000512.0, -20000000.0, -30000512.0), SpawnerDisplayRenderer.gatePosition(mutableMapOf("Pos" to listOf(-40000000.0, -30000000.0, -40000000.0))))
    }

    @Test
    fun `discrete gate`() {
        assertFalse(NameTagLogic.discreteGate(living = true, armorStand = false, discrete = true, distance2 = 1600.0))
        assertTrue(NameTagLogic.discreteGate(living = true, armorStand = false, discrete = true, distance2 = 1023.0))
        assertFalse(NameTagLogic.discreteGate(living = true, armorStand = false, discrete = true, distance2 = 1024.0))
        assertTrue(NameTagLogic.discreteGate(living = true, armorStand = true, discrete = true, distance2 = 1600.0))
        assertTrue(NameTagLogic.discreteGate(living = false, armorStand = false, discrete = true, distance2 = 1600.0))
        assertTrue(NameTagLogic.discreteGate(living = true, armorStand = false, discrete = false, distance2 = 1600.0))
    }
}
