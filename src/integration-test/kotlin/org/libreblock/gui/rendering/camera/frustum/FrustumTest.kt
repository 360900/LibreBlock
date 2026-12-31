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

package org.libreblock.gui.rendering.camera.frustum

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.benchmark.BenchmarkUtil
import de.bixilon.kutil.reflection.ReflectionUtil.getFieldOrNull
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.MatrixHandler
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertEquals
import org.testng.Assert.assertFalse
import org.testng.Assert.assertNotSame
import org.testng.Assert.assertSame
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.math.BigDecimal
import kotlin.random.Random

@Test(groups = ["frustum", "rendering"])
class FrustumTest {
    private val FRUSTUM by lazy { FrustumCulling::class.java.getFieldOrNull("frustum")!! }
    private val MATRIX_HANDLER by lazy { FrustumCulling::class.java.getFieldOrNull("matrixHandler")!! }
    private val CULLING_MATRIX by lazy { MatrixHandler::class.java.getFieldOrNull("cullingMatrix")!! }
    private val EYE_POSITION by lazy { MatrixHandler::class.java.getFieldOrNull("eyePosition")!! }

    private fun create(matrix: Mat4f, offset: BlockPosition = BlockPosition.EMPTY): FrustumCulling {
        val frustum = FrustumCulling::class.java.allocate()
        FRUSTUM[frustum] = ViewFrustum.calculate(matrix)
        val handler = MatrixHandler::class.java.allocate()
        EYE_POSITION[handler] = Vec3d(offset.x.toDouble(), offset.y.toDouble(), offset.z.toDouble())._0
        CULLING_MATRIX[handler] = matrix._0
        MATRIX_HANDLER[frustum] = handler

        return frustum
    }

    fun `cull boxes subtract the camera eye position`() {
        val matrix = MatrixHandler.cullingProjection(70.0f, Vec2f(1920.0f, 1080.0f), 768.0f) * CameraUtil.lookAt(Vec3f.EMPTY, Vec3f(0.0f, 0.0f, 1.0f), Vec3f(0.0f, 1.0f, 0.0f))
        val frustum = create(matrix)
        EYE_POSITION[MATRIX_HANDLER[frustum]] = Vec3d(0.0, 64.0, 0.0)._0
        assertTrue(frustum.containsBox(-1.0, 65.0, 10.0, 1.0, 67.0, 12.0))
        assertFalse(frustum.containsBox(-1.0, -10.0, 10.0, 1.0, -8.0, 12.0))
    }

    /** The cube from -1/3 to 1/3 around [eye]. A third is neither a float nor a double. */
    private fun third(eye: Vec3d = Vec3d.EMPTY): FrustumCulling {
        val frustum = create(Mat4f(3.0f, 3.0f, 3.0f, 1.0f))
        EYE_POSITION[MATRIX_HANDLER[frustum]] = eye._0
        return frustum
    }

    /** From [near] to [far] on one axis, [swapped] exchanges bounds by bits. */
    private fun FrustumCulling.contains(eye: Vec3d, axis: Int, near: Double, far: Double, swapped: Int): Boolean {
        val position = doubleArrayOf(eye.x, eye.y, eye.z)
        val from = DoubleArray(3) { position[it] + if (it == axis) near else -0.25 }
        val to = DoubleArray(3) { position[it] + if (it == axis) far else 0.25 }
        for (index in 0 until 3) if ((swapped shr index) and 1 != 0) from[index] = to[index].also { to[index] = from[index] }
        return containsBox(from[0], from[1], from[2], to[0], to[1], to[2])
    }

    fun `boxes that touch a plane between two floats`() {
        // the nearest float of the first is beyond the plane
        val frustum = third()
        for (axis in 0 until 3) for (sign in doubleArrayOf(-1.0, 1.0)) for (swapped in 0 until 8) {
            val name = "$axis $sign $swapped"
            assertTrue(frustum.contains(Vec3d.EMPTY, axis, sign * 0.33333333, sign, swapped), name)
            assertTrue(frustum.contains(Vec3d.EMPTY, axis, sign * 0.3333333, sign, swapped), name)
            assertFalse(frustum.contains(Vec3d.EMPTY, axis, sign * 0.33333334, sign, swapped), name)
        }
        assertTrue(frustum.containsPoint(0.33333333, -0.33333333, 0.33333333))
        assertFalse(frustum.containsPoint(0.33333333, -0.33333334, 0.33333333))
    }

    fun `boxes at a plane match exact numbers`() {
        val random = Random(1)
        val counts = IntArray(2)
        repeat(20_000) {
            val eye = Vec3d(random.nextDouble(-3.0E7, 3.0E7), random.nextDouble(-64.0, 320.0), random.nextInt(-100, 100) / 8.0)
            val axis = random.nextInt(3)
            val sign = if (random.nextBoolean()) 1.0 else -1.0
            val near = sign * (1.0 / 3.0 + random.nextInt(-20, 21) * 2.0E-9)
            // without any rounding: 3 * (bound - eye) <= 1
            val position = doubleArrayOf(eye.x, eye.y, eye.z)[axis]
            val distance = (BigDecimal(position + near) - BigDecimal(position)) * BigDecimal(3.0 * sign)
            val visible = third(eye).contains(eye, axis, near, sign * 2.0, random.nextInt(8))
            if (distance <= BigDecimal.ONE) {
                assertTrue(visible, "$eye $axis $near")
                counts[0]++
            } else if (distance > BigDecimal("1.000000000001")) {
                assertFalse(visible, "$eye $axis $near")
                counts[1]++
            }
        }
        assertTrue(counts.all { it > 1000 }, counts.joinToString())
    }

    fun `parts lost by subtracting the eye position count`() {
        // all planes: x + y <= -5e-21
        val none = 0.0f
        val frustum = create(Mat4f(none, none, none, none, none, none, none, none, none, none, none, none, -1.0f, -1.0f, none, -5.0E-21f))
        assertFalse(frustum.containsPoint(64.0, -64.0, 0.0))
        EYE_POSITION[MATRIX_HANDLER[frustum]] = Vec3d(0.0, 1.0E-20, 0.0)._0
        assertTrue(frustum.containsPoint(64.0, -64.0, 0.0))
    }

    fun `culling from the inside keeps what touches a plane`() {
        // without a direction the cube stays where it is
        val culling = third().culling(Vec3d.EMPTY, Vec3f(0.0f, 0.0f, 0.0f))
        assertEquals(culling.test(0, 0, 0, 1, 1, 1), FrustumResults.PARTLY_INSIDE)
        assertEquals(culling.test(1, 0, 0, 2, 1, 1), FrustumResults.OUTSIDE)

        val eye = Vec3d(0.66666667, 0.0, 0.0)
        // 1 - 0.66666667 = 0.33333333
        assertEquals(third(eye).culling(Vec3d.EMPTY, Vec3f(0.0f, 0.0f, 0.0f)).test(1, 0, 0, 2, 1, 1), FrustumResults.PARTLY_INSIDE)
    }

    /** Planes at 16/3, 8 and 8 blocks from the eye, which is 16/3 (rounded down) from the border of the cell. */
    private fun narrow(): FrustumCulling {
        val frustum = create(Mat4f(3.0f / 16.0f, 1.0f / 8.0f, 1.0f / 8.0f, 1.0f))
        EYE_POSITION[MATRIX_HANDLER[frustum]] = Vec3d(16.0 / 3.0, 4.0, 4.0)._0
        return frustum
    }

    fun `culling keeps its place if the cell is contained but not its rounded bounds`() {
        val culling = narrow().culling(Vec3d(16.0 / 3.0, 4.0, 4.0), Vec3f(0.0f, 0.0f, 1.0f))
        assertEquals(culling.test(1, 1, 1, 2, 2, 2), FrustumResults.FULLY_INSIDE)
        assertEquals(culling.test(1, 1, 13, 2, 2, 14), FrustumResults.OUTSIDE)
    }

    fun `culling moves back only until the cell is contained`() {
        // the cell behind the one of the eye: one step is needed
        val culling = narrow().culling(Vec3d(16.0 / 3.0, 4.0, -4.0), Vec3f(0.0f, 0.0f, 1.0f))
        assertEquals(culling.test(1, 1, -8, 2, 2, -6), FrustumResults.FULLY_INSIDE)
        assertEquals(culling.test(1, 1, -10, 2, 2, -9), FrustumResults.OUTSIDE)
    }

    fun `culling with an unusable plane does not move`() {
        val frustum = create(Mat4f(Float.NaN, 1.0f / 8.0f, 1.0f / 8.0f, 1.0f))
        val eye = Vec3d(4.0, 4.0, 4.0)
        EYE_POSITION[MATRIX_HANDLER[frustum]] = eye._0
        val culling = frustum.culling(eye, Vec3f(0.0f, 0.0f, 1.0f))
        assertEquals(culling.test(1, 1, 1, 2, 2, 2), FrustumResults.PARTLY_INSIDE)
        assertEquals(culling.test(1, 1, 13, 2, 2, 14), FrustumResults.OUTSIDE)
    }

    fun `culling does not move if no step contains the cell`() {
        // the volume is narrower than a cell
        val culling = third().culling(Vec3d.EMPTY, Vec3f(0.0f, 0.0f, 1.0f))
        assertEquals(culling.test(0, 0, 0, 1, 1, 1), FrustumResults.PARTLY_INSIDE)
        assertEquals(culling.test(0, 0, 1, 1, 1, 2), FrustumResults.OUTSIDE)
    }

    fun test() {
        create(Mat4f())
    }

    fun `captured frustum is reused until cleared`() {
        val matrix = Mat4f()
        val frustum = create(matrix)
        val handler = MATRIX_HANDLER[frustum]
        frustum.recalculate()
        val live = FRUSTUM[frustum]
        frustum.capture()
        EYE_POSITION[handler] = Vec3d(0.0, 64.0, 0.0)._0
        CULLING_MATRIX[handler] = Mat4f(-0.86422914f, -0.09317832f, -0.24142957f, -0.24142484f, 0.0f, 1.3786901f, -0.26089254f, -0.26088744f, -0.2232244f, 0.36074647f, 0.9347118f, 0.9346935f, -240.01099f, -351.1156f, -635.5928f, -635.5603f).transpose()._0
        frustum.recalculate()
        assertTrue(frustum.capturing)
        assertSame(live, FRUSTUM[frustum])
        assertTrue(frustum.containsPoint(0.0, 0.0, 0.0))
        val revision = frustum.revision
        frustum.clearCapture()
        assertFalse(frustum.capturing)
        assertNotSame(live, FRUSTUM[frustum])
        assertEquals(frustum.revision, revision + 1)
    }

    fun `aabb without world offset`() {
        val frustum = create(Mat4f(-0.86422914f, -0.09317832f, -0.24142957f, -0.24142484f, 0.0f, 1.3786901f, -0.26089254f, -0.26088744f, -0.2232244f, 0.36074647f, 0.9347118f, 0.9346935f, -240.01099f, -351.1156f, -635.5928f, -635.5603f).transpose())

        assertTrue(AABB(-430.56384174919845, 70.0, 590.7873477416574, -430.31384174919845, 70.25, 591.0373477416574) in frustum)
        assertTrue(AABB(-427.9736901136882, 70.0, 591.3889686121771, -427.7236901136882, 70.25, 591.6389686121771) in frustum)
        assertTrue(AABB(-429.7579415072009, 70.0, 589.9114582687175, -429.5079415072009, 70.25, 590.1614582687175) in frustum)
        assertTrue(AABB(-431.5273749202669, 82.0, 620.1584206819141, -431.2773749202669, 82.25, 620.4084206819141) in frustum)
        assertTrue(AABB(-446.4892105819352, 71.0, 597.5531901263694, -446.2392105819352, 71.25, 597.8031901263694) in frustum)

        assertFalse(AABB(-465.25, 90.0, 621.2639389106629, -465.0, 90.25, 621.5139389106629) in frustum)
        assertFalse(AABB(-436.766502697732, 71.0, 569.5983995094291, -436.516502697732, 71.25, 569.8483995094291) in frustum)
        assertFalse(AABB(-414.4408577375436, 71.0, 574.9274371774848, -414.1908577375436, 71.25, 575.1774371774848) in frustum)
    }

    fun `aabb without world offset 2`() {
        val frustum = create(Mat4f(0.031299774f, 1.4272678f, 0.0017395335f, 0.0017394995f, 0.0f, 0.0024857917f, -1.0000181f, -0.99999857f, 0.89204353f, -0.050079573f, -6.103626E-5f, -6.103507E-5f, -533.13086f, 625.4982f, 80.68989f, 80.708305f).transpose())

        assertTrue(AABB(-412.8941188408839, 71.0, 602.2574852969693, -412.6441188408839, 71.25, 602.5074852969693) in frustum)
        assertTrue(AABB(-410.98738348932096, 71.0, 607.7848105520435, -410.73738348932096, 71.25, 608.0348105520435) in frustum)
        assertTrue(AABB(-417.95394770358087, 72.0, 620.8937501690496, -417.70394770358087, 72.25, 621.1437501690496) in frustum)
        assertTrue(AABB(-423.388668602769, 71.0, 608.7942468147539, -423.138668602769, 71.25, 609.0442468147539) in frustum)

        assertFalse(AABB(-412.53503708991184, 71.0, 601.6134733480285, -412.28503708991184, 71.25, 601.8634733480285) in frustum)
        assertFalse(AABB(-410.4017313378348, 71.0, 608.0433986608168, -410.1517313378348, 71.25, 608.2933986608168) in frustum)
        assertFalse(AABB(-418.0516536152496, 72.0, 621.3850756796448, -417.8016536152496, 72.25, 621.6350756796448) in frustum)
        assertFalse(AABB(-423.7324126895721, 71.0, 608.7248577357954, -423.4824126895721, 71.25, 608.9748577357954) in frustum)
    }

    fun `aabb with world offset`() {
        val frustum = create(Mat4f(-0.50417376f, 1.1785046f, 0.0014267226f, 0.0014266947f, 0.0f, 0.0024691392f, -1.0000181f, -0.99999857f, 0.7365663f, 0.80667686f, 9.765802E-4f, 9.765611E-4f, 482.31094f, 369.0533f, 91.83938f, 91.85758f).transpose(), BlockPosition(12288, 0, -1837056))

        assertTrue(AABB(12381.468664298143, 75.0, -1837647.3519469386, 12381.718664298143, 75.25, -1837647.1019469386) in frustum)
        assertTrue(AABB(12392.072452953968, 77.0, -1837649.209980461, 12392.322452953968, 77.25, -1837648.959980461) in frustum)
        assertTrue(AABB(12378.786446140077, 90.0, -1837647.5059374704, 12379.036446140077, 90.25, -1837647.2559374704) in frustum)
        assertTrue(AABB(12373.378926686006, 75.0, -1837657.9311021646, 12373.628926686006, 75.25, -1837657.6811021646) in frustum)
        assertTrue(AABB(12362.253648637714, 73.0, -1837642.526695204, 12362.503648637714, 73.25, -1837642.276695204) in frustum)
        assertTrue(AABB(12377.927700770964, 72.0, -1837625.270155985, 12378.177700770964, 72.25, -1837625.020155985) in frustum)

        assertFalse(AABB(12375.81703836898, 71.0, -1837622.0629902035, 12376.06703836898, 71.25, -1837621.8129902035) in frustum)
        assertFalse(AABB(12386.114232198135, 72.0, -1837629.4777019175, 12386.364232198135, 72.25, -1837629.2277019175) in frustum)
        assertFalse(AABB(12394.104957870117, 78.0, -1837650.8539772641, 12394.354957870117, 78.25, -1837650.6039772641) in frustum)
        assertFalse(AABB(12380.219527944339, 80.0, -1837665.479991612, 12380.469527944339, 80.25, -1837665.229991612) in frustum)
        assertFalse(AABB(12377.953316849576, 90.0, -1837647.0120724367, 12378.203316849576, 90.25, -1837646.7620724367) in frustum)
        assertFalse(AABB(12379.90899152872, 98.0, -1837647.6819665642, 12380.15899152872, 98.25, -1837647.4319665642) in frustum)
        assertFalse(AABB(12379.90899152872, 980.0, -1837647.6819665642, 12380.15899152872, 980.25, -1837647.4319665642) in frustum)
    }

    @Test(enabled = false)
    fun benchmark() {
        val frustum = create(Mat4f(-0.50417376f, 1.1785046f, 0.0014267226f, 0.0014266947f, 0.0f, 0.0024691392f, -1.0000181f, -0.99999857f, 0.7365663f, 0.80667686f, 9.765802E-4f, 9.765611E-4f, 482.31094f, 369.0533f, 91.83938f, 91.85758f).transpose(), BlockPosition(12288, 0, -1837056))

        BenchmarkUtil.benchmark(iterations = 10000000) {
            assertTrue(AABB(12381.468664298143, 75.0, -1837647.3519469386, 12381.718664298143, 75.25, -1837647.1019469386) in frustum)
            assertTrue(AABB(12392.072452953968, 77.0, -1837649.209980461, 12392.322452953968, 77.25, -1837648.959980461) in frustum)
            assertTrue(AABB(12378.786446140077, 90.0, -1837647.5059374704, 12379.036446140077, 90.25, -1837647.2559374704) in frustum)
            assertTrue(AABB(12373.378926686006, 75.0, -1837657.9311021646, 12373.628926686006, 75.25, -1837657.6811021646) in frustum)
            assertTrue(AABB(12362.253648637714, 73.0, -1837642.526695204, 12362.503648637714, 73.25, -1837642.276695204) in frustum)
            assertTrue(AABB(12377.927700770964, 72.0, -1837625.270155985, 12378.177700770964, 72.25, -1837625.020155985) in frustum)

            assertFalse(AABB(12375.81703836898, 71.0, -1837622.0629902035, 12376.06703836898, 71.25, -1837621.8129902035) in frustum)
            assertFalse(AABB(12386.114232198135, 72.0, -1837629.4777019175, 12386.364232198135, 72.25, -1837629.2277019175) in frustum)
            assertFalse(AABB(12394.104957870117, 78.0, -1837650.8539772641, 12394.354957870117, 78.25, -1837650.6039772641) in frustum)
            assertFalse(AABB(12380.219527944339, 80.0, -1837665.479991612, 12380.469527944339, 80.25, -1837665.229991612) in frustum)
            assertFalse(AABB(12377.953316849576, 90.0, -1837647.0120724367, 12378.203316849576, 90.25, -1837646.7620724367) in frustum)
            assertFalse(AABB(12379.90899152872, 98.0, -1837647.6819665642, 12380.15899152872, 98.25, -1837647.4319665642) in frustum)
            assertFalse(AABB(12379.90899152872, 980.0, -1837647.6819665642, 12380.15899152872, 980.25, -1837647.4319665642) in frustum)
        }.println()
    }

    // TODO: test chunk, section (with camera offset)
}
