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


package org.libreblock.gui.rendering.entities.renderer.vehicle

import org.libreblock.gui.rendering.chunk.entities.model.BlockStateForms
import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.item.TNTRenderLogic
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Boats and minecarts of rendering/entity-models behaviors 81, 82 and 126. */
class VehicleTest {
    /** The matrix turns use a table sine, accurate to about 1e-4. */
    private val TRIG = 5e-4f

    private fun assertVec(expected: Vec3f, actual: Vec3f, delta: Float = 1e-5f) {
        assertEquals(expected.x, actual.x, delta, "x of $actual")
        assertEquals(expected.y, actual.y, delta, "y of $actual")
        assertEquals(expected.z, actual.z, delta, "z of $actual")
    }

    /** A Y turn by [degrees]: x' = x cos + z sin, z' = z cos − x sin. */
    private fun turnY(p: Vec3f, degrees: Double): Vec3f {
        val a = Math.toRadians(degrees)
        return Vec3f((p.x * cos(a) + p.z * sin(a)).toFloat(), p.y, (p.z * cos(a) - p.x * sin(a)).toFloat())
    }

    @Test
    fun boatMeshes() {
        val bottom = BoatRenderer.BOAT.find("bottom")!!
        assertEquals(Vec3f(0.0f, 3.0f, 1.0f), bottom.pivot)
        assertEquals((PI / 2).toFloat(), bottom.rotation.x, 1e-6f)
        assertEquals(Vec3f(-14.0f, -9.0f, -3.0f), bottom.cubes.single().from)
        assertEquals(Vec3f(28.0f, 16.0f, 3.0f), bottom.cubes.single().size)
        assertEquals(Vec3f(-13.0f, -7.0f, -1.0f), BoatRenderer.BOAT.find("back")!!.cubes.single().from)
        val left = BoatRenderer.BOAT.find("left_paddle")!!
        assertEquals(Vec3f(3.0f, -5.0f, 9.0f), left.pivot)
        assertEquals((PI / 16).toFloat(), left.rotation.z, 1e-6f)
        assertEquals(-1.001f, left.cubes[1].from.x)
        val right = BoatRenderer.BOAT.find("right_paddle")!!
        assertEquals(Vec3f(3.0f, -5.0f, -9.0f), right.pivot)
        assertEquals(PI.toFloat(), right.rotation.y, 1e-6f)
        assertEquals(0.001f, right.cubes[1].from.x)
        assertEquals(20, right.cubes[0].textureOffset.y)
        assertNull(BoatRenderer.BOAT.find("chest_lid"))

        assertEquals(128, BoatRenderer.CHEST_BOAT.find("chest_lid")!!.cubes.single().textureSize.y)
        assertEquals(Vec3f(-2.0f, -9.0f, -6.0f), BoatRenderer.CHEST_BOAT.find("chest_lid")!!.pivot)
        assertEquals(Vec3f(-1.0f, -6.0f, -1.0f), BoatRenderer.CHEST_BOAT.find("chest_lock")!!.pivot)

        val raft = BoatRenderer.RAFT.find("bottom")!!
        assertEquals(Vec3f(0.0f, -2.1f, 1.0f), raft.pivot)
        assertEquals(2, raft.cubes.size)
        assertEquals(Vec3f(3.0f, -4.0f, -9.0f), BoatRenderer.RAFT.find("right_paddle")!!.pivot)
        assertEquals(40, BoatRenderer.RAFT.find("right_paddle")!!.cubes[0].textureOffset.x)
        assertEquals(24, BoatRenderer.RAFT.find("left_paddle")!!.cubes[0].textureOffset.y)
        assertVec(Vec3f(-2.0f, -10.1f, -6.0f), BoatRenderer.CHEST_RAFT.find("chest_bottom")!!.pivot)
        assertVec(Vec3f(-2.0f, -14.1f, -6.0f), BoatRenderer.CHEST_RAFT.find("chest_lid")!!.pivot)
        assertVec(Vec3f(-1.0f, -11.1f, -1.0f), BoatRenderer.CHEST_RAFT.find("chest_lock")!!.pivot)
    }

    @Test
    fun boatTextures() {
        assertEquals("boat/pale_oak", BoatRenderer.model("pale_oak_boat").texture)
        assertEquals("chest_boat/poplar", BoatRenderer.model("poplar_chest_boat").texture)
        assertEquals("boat/bamboo", BoatRenderer.model("bamboo_raft").texture)
        assertEquals("chest_boat/bamboo", BoatRenderer.model("bamboo_chest_raft").texture)
        assertEquals(22, BoatRenderer.FACTORIES.size)
        assertEquals(0.8f, BoatRenderer.SHADOW)
    }

    @Test
    fun paddles() {
        assertEquals(0.0f, BoatRenderer.rowing(false, 2.0f, 0.5f))
        assertEquals(2.0f - Boat.PADDLE_STEP * 0.5f, BoatRenderer.rowing(true, 2.0f, 0.5f), 1e-6f)
        val pose = ModelPose(BoatRenderer.BOAT)
        BoatRenderer.paddle(pose["left_paddle"], 0.0f, false)
        BoatRenderer.paddle(pose["right_paddle"], 0.0f, true)
        val yaw = (-PI / 4 + (sin(1.0) + 1) / 2 * (PI / 2)).toFloat()
        assertEquals((-PI / 3 + 0.5 * (-PI / 12 + PI / 3)).toFloat(), pose["left_paddle"].pitch, 1e-6f)
        assertEquals(yaw, pose["left_paddle"].yaw, 1e-6f)
        assertEquals(PI.toFloat() - yaw, pose["right_paddle"].yaw, 1e-6f)
        assertEquals((PI / 16).toFloat(), pose["right_paddle"].roll, 1e-6f)
    }

    @Test
    fun boatTransformVector() {
        // a boat with yaw 30, not hurt or underwater: lift 0.375, Y by 150 degrees, X and Y scale −1, Y by 90 degrees
        val matrix = MMat4f().apply { BoatRenderer.transform(this, 30.0f, 0.0f, 0.0f, 1, 0.0f) }.unsafe
        val p = Vec3f(1.0f, 2.0f, 3.0f)
        val turned = turnY(p, 90.0)
        val expected = turnY(Vec3f(-turned.x, -turned.y, turned.z), 150.0)
        assertVec(Vec3f(expected.x, expected.y + 0.375f, expected.z), matrix * p, TRIG)
        assertEquals(0.0f, Boat.bubbleAngle(0, 1.0f))
        // Double-precision sine cast to single precision, not the 65536-entry table sine.
        assertEquals(10.0f * sin(1.0).toFloat(), Boat.bubbleAngle(2, 1.0f), 1e-6f)
        assertEquals(0.5f * 10.0f * sin(0.5 * 3).toFloat(), Boat.bubbleAngle(3, 0.5f), 1e-6f)
    }

    @Test
    fun minecartMesh() {
        val mesh = MinecartRenderer.MESH
        assertEquals(Vec3f(0.0f, 4.0f, 0.0f), mesh.find("bottom")!!.pivot)
        assertEquals(Vec3f(20.0f, 16.0f, 2.0f), mesh.find("bottom")!!.cubes.single().size)
        assertEquals(Vec3f(-9.0f, 4.0f, 0.0f), mesh.find("front")!!.pivot)
        assertEquals((3 * PI / 2).toFloat(), mesh.find("front")!!.rotation.y, 1e-6f)
        assertEquals(Vec3f(0.0f, 4.0f, 7.0f), mesh.find("right")!!.pivot)
        assertEquals(Vec3f(-8.0f, -9.0f, -1.0f), mesh.find("left")!!.cubes.single().from)
        assertEquals(7, MinecartRenderer.FACTORIES.size)
        assertEquals(0.7f, MinecartRenderer.SHADOW)
    }

    @Test
    fun minecartOffsetOfIdZero() {
        assertVec(Vec3f(-0.00175f), MinecartRenderer.offset(0), 1e-9f)
        val other = MinecartRenderer.offset(12345)
        for (axis in listOf(other.x, other.y, other.z)) assertTrue(axis in -0.00175f..0.00175f)
    }

    @Test
    fun oldBehaviourRailPlacement() {
        val lookup = MinecartRenderer.RailLookup { x, y, z -> if (x == 10 && y == 64 && z == 20) "east_west" else null }
        val position = Vec3d(10.5, 64.0625, 20.3)
        val rail = MinecartRenderer.position(lookup, position.x, position.y, position.z)!!
        assertEquals(10.5, rail.x, 1e-9); assertEquals(64.0625, rail.y, 1e-9); assertEquals(20.5, rail.z, 1e-9)
        val front = MinecartRenderer.end(lookup, position.x, position.y, position.z, 0.3)!!
        assertEquals(10.8, front.x, 1e-9); assertEquals(64.0625, front.y, 1e-9); assertEquals(20.5, front.z, 1e-9)
        val back = MinecartRenderer.end(lookup, position.x, position.y, position.z, -0.3)!!
        assertEquals(10.2, back.x, 1e-9); assertEquals(64.0625, back.y, 1e-9); assertEquals(20.5, back.z, 1e-9)

        // translate (0, 0, 0.2), yaw 180 so the Y turn after the 0.375 lift is 0, pitch 0
        val matrix = MMat4f().apply { MinecartRenderer.placement(this, lookup, position, 37.0f, 0.0f) }.unsafe
        assertVec(Vec3f(0.0f, 0.375f, 0.2f), matrix * Vec3f(0.0f, 0.0f, 0.0f))
        assertVec(Vec3f(1.0f, 0.375f, 0.2f), matrix * Vec3f(1.0f, 0.0f, 0.0f))
        assertVec(Vec3f(0.0f, 0.375f, 1.2f), matrix * Vec3f(0.0f, 0.0f, 1.0f))

        // without a rail the interpolated yaw stays and nothing is translated
        val free = MMat4f().apply { MinecartRenderer.placement(this, { _, _, _ -> null }, position, 37.0f, 0.0f) }.unsafe
        assertVec(Vec3f(0.0f, 0.375f, 0.0f), free * Vec3f(0.0f, 0.0f, 0.0f))
        assertVec(turnY(Vec3f(1.0f, 0.0f, 0.0f), 143.0).let { Vec3f(it.x, 0.375f, it.z) }, free * Vec3f(1.0f, 0.0f, 0.0f), TRIG)
    }

    @Test
    fun newBehaviourPlacement() {
        // rendering/entity-models 126: turn around Y by the yaw and around Z by minus the pitch, then lift 0.375
        val flat = MMat4f().apply { MinecartRenderer.placement(this, 90.0f, 0.0f) }.unsafe
        assertVec(Vec3f(0.0f, 0.375f, 0.0f), flat * Vec3f(0.0f, 0.0f, 0.0f), TRIG)
        assertVec(turnY(Vec3f(1.0f, 0.0f, 0.0f), 90.0).let { Vec3f(it.x, 0.375f, it.z) }, flat * Vec3f(1.0f, 0.0f, 0.0f), TRIG)
        // the lift follows the pitch turn: 0.375 along the turned Y axis
        val tilted = MMat4f().apply { MinecartRenderer.placement(this, 0.0f, 30.0f) }.unsafe * Vec3f(0.0f, 0.0f, 0.0f)
        assertEquals(0.375f * cos(PI / 6).toFloat(), tilted.y, TRIG)
        assertEquals(0.375f * sin(PI / 6).toFloat(), kotlin.math.abs(tilted.x), TRIG)
        assertEquals(0.0f, tilted.z, TRIG)
        // the render position offset: interpolated cart position minus the entity render position
        assertVec(Vec3f(0.25f, 0.2f, -0.5f), MinecartRenderer.offset(Vec3d(10.25, 64.2, 19.5), Vec3d(10.0, 64.0, 20.0)))
    }

    @Test
    fun railLookupUsesTheCellBelow() {
        val lookup = MinecartRenderer.RailLookup { x, y, z -> if (x == 0 && y == 63 && z == 0) "north_south" else null }
        val rail = MinecartRenderer.position(lookup, 0.5, 64.2, 0.25)!!
        assertEquals(0.5, rail.x, 1e-9); assertEquals(63.0625, rail.y, 1e-9); assertEquals(0.25, rail.z, 1e-9)
    }

    @Test
    fun endCubeHeightsInACart() {
        val identity = MMat4f().unsafe
        for ((cube, offset, bottom, top) in listOf(
            Quad(BlockStateForms.END_PORTAL, 6, 0.5625f, 0.84375f),
            Quad(identity, 6, 0.28125f, 1.03125f),
            Quad(identity, 8, 0.375f, 1.125f),
        )) {
            val matrix = (MMat4f().apply { MinecartRenderer.placement(this, { _, _, _ -> null }, Vec3d(0.0, 64.0, 0.0), 0.0f, 0.0f); MinecartRenderer.display(this, offset) } * cube).unsafe
            val from = matrix * Vec3f(0.0f, 0.0f, 0.0f)
            val to = matrix * Vec3f(1.0f, 1.0f, 1.0f)
            assertEquals(bottom, from.y, 1e-6f)
            assertEquals(top, to.y, 1e-6f)
            assertEquals(0.375f, kotlin.math.abs(from.x), 1e-6f); assertEquals(0.375f, kotlin.math.abs(from.z), 1e-6f)
            assertEquals(0.375f, kotlin.math.abs(to.x), 1e-6f); assertEquals(0.375f, kotlin.math.abs(to.z), 1e-6f)
        }
    }

    private data class Quad(val cube: Mat4f, val offset: Int, val bottom: Float, val top: Float)

    @Test
    fun displayBlockAndRock() {
        val display = MMat4f().apply { MinecartRenderer.display(this, 6) }.unsafe
        // the block spans −0.375 to 0.375 horizontally after the 0.75 scale, lifted by (6 − 8)/16 × 0.75
        assertVec(Vec3f(-0.375f, -0.09375f, -0.375f), display * Vec3f(1.0f, 0.0f, 0.0f))
        assertVec(Vec3f(0.375f, 0.65625f, 0.375f), display * Vec3f(0.0f, 1.0f, 1.0f))

        val rock = MMat4f().apply { MinecartRenderer.rock(this, 5.0f, 10.0f, 1) }.unsafe
        val angle = Math.toRadians(sin(5.0) * 5.0 * 10.0 / 10.0)
        assertVec(Vec3f(0.0f, cos(angle).toFloat(), sin(angle).toFloat()), rock * Vec3f(0.0f, 1.0f, 0.0f), TRIG)
        val still = MMat4f().apply { MinecartRenderer.rock(this, 0.0f, 10.0f, 1) }.unsafe
        assertVec(Vec3f(0.0f, 1.0f, 0.0f), still * Vec3f(0.0f, 1.0f, 0.0f))
    }

    @Test
    fun hurtRockUsesTheSineTable() {
        // entity/combat-visuals: hurt time 1, damage 10, direction 1, partial 0 rocks by S(1.0) = 0.8414514 degrees, not the exact 0.8414710
        assertEquals(0.8414514f, MinecartRenderer.rockAngle(1.0f, 10.0f, 1), 1.0e-7f)
        assertEquals(-0.8414514f, MinecartRenderer.rockAngle(1.0f, 10.0f, -1), 1.0e-7f)
        assertEquals(0.0f, MinecartRenderer.rockAngle(0.0f, 10.0f, 1))
    }

    @Test
    fun tntMinecartFuse5() {
        val fuse = MinecartRenderer.fuseRemaining(5, 0.5f)
        assertEquals(5.5f, fuse)
        assertEquals(0.012301875f, TNTRenderLogic.swell(fuse), 1e-7f)
        val matrix = MMat4f().apply { MinecartRenderer.swell(this, fuse) }.unsafe
        assertVec(Vec3f(-0.0061509375f, 0.0f, -0.0061509375f), matrix * Vec3f(0.0f), 1e-7f)
        assertVec(Vec3f(1.012301875f - 0.0061509375f, 1.012301875f, 1.012301875f - 0.0061509375f), matrix * Vec3f(1.0f), 1e-6f)
        assertFalse(TNTRenderLogic.flashes(fuse))
    }

    @Test
    fun tntMinecartFuse0() {
        val fuse = MinecartRenderer.fuseRemaining(0, 0.5f)
        assertEquals(0.5f, fuse)
        assertEquals(0.244351875f, TNTRenderLogic.swell(fuse), 1e-7f)
        val matrix = MMat4f().apply { MinecartRenderer.swell(this, fuse) }.unsafe
        assertVec(Vec3f(-0.1221759375f, 0.0f, -0.1221759375f), matrix * Vec3f(0.0f), 1e-6f)
        assertVec(Vec3f(1.244351875f - 0.1221759375f, 1.244351875f, 1.244351875f - 0.1221759375f), matrix * Vec3f(1.0f), 1e-6f)
        assertTrue(TNTRenderLogic.flashes(fuse))
    }

    @Test
    fun tntMinecartUnprimed() {
        val fuse = MinecartRenderer.fuseRemaining(-1, 0.5f)
        assertEquals(-1.0f, fuse)
        val matrix = MMat4f().apply { MinecartRenderer.swell(this, fuse) }.unsafe
        assertVec(Vec3f(1.0f), matrix * Vec3f(1.0f), 0.0f)
        assertVec(Vec3f(0.0f), matrix * Vec3f(0.0f), 0.0f)
        assertFalse(TNTRenderLogic.flashes(fuse))
    }
}
