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


package org.libreblock.gui.rendering.entities.renderer.living.player

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModel
import org.libreblock.gui.rendering.entities.model.code.EntityMesh
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.find
import org.libreblock.gui.rendering.entities.model.code.EntityMesh.replace
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.Lcg48
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.lerp
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.rad
import org.libreblock.gui.rendering.entities.model.code.EntityRenderLogic.wrapDegrees
import org.libreblock.gui.rendering.entities.model.code.ModelPose
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.HeldItems
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** The player meshes and formulas of rendering/entity-models behaviors 30 to 37. */
object PlayerMeshes {
    private const val PI_F = PI.toFloat()

    fun player(slim: Boolean): BlockEntityModel = EntityMesh.mesh(64, 64) {
        val arm = if (slim) 3 else 4
        part("head") {
            box(0, 0, -4, -8, -4, 8, 8, 8)
            part("hat") { box(32, 0, -4, -8, -4, 8, 8, 8, 0.5f) }
        }
        part("body") {
            box(16, 16, -4, 0, -2, 8, 12, 4)
            part("jacket") { box(16, 32, -4, 0, -2, 8, 12, 4, 0.25f) }
        }
        part("right_arm", -5, 2, 0) {
            box(40, 16, if (slim) -2 else -3, -2, -2, arm, 12, 4)
            part("right_sleeve") { box(40, 32, if (slim) -2 else -3, -2, -2, arm, 12, 4, 0.25f) }
        }
        part("left_arm", 5, 2, 0) {
            box(32, 48, -1, -2, -2, arm, 12, 4)
            part("left_sleeve") { box(48, 48, -1, -2, -2, arm, 12, 4, 0.25f) }
        }
        part("right_leg", -1.9f, 12, 0) {
            box(0, 16, -2, 0, -2, 4, 12, 4)
            part("right_pants") { box(0, 32, -2, 0, -2, 4, 12, 4, 0.25f) }
        }
        part("left_leg", 1.9f, 12, 0) {
            box(16, 48, -2, 0, -2, 4, 12, 4)
            part("left_pants") { box(0, 48, -2, 0, -2, 4, 12, 4, 0.25f) }
        }
    }

    /** Behavior 33: the cape model, 10 by 16 by 1 at 0,0 with V scale 0.5, attached to body at 0,0,2 with yaw π. */
    fun cape(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("body") {
            part("cape", 0, 0, 2, yaw = PI_F) { box(0, 0, -5, 0, -1, 10, 16, 1, vScale = 0.5f) }
        }
    }

    /** Behavior 33: adult or baby (half-scale) elytra model, 64 by 32. */
    fun elytra(baby: Boolean = false, height: Int = 32, back: Float = 0.0f): BlockEntityModel = EntityMesh.mesh(64, height, scale = if (baby) 0.5f else 1.0f) {
        part("left_wing", 5, 0, back, pitch = PI_F / 12.0f, roll = -PI_F / 12.0f) { box(22, 0, -10, 0, 0, 10, 20, 2, 1.0f) }
        part("right_wing", -5, 0, back, pitch = PI_F / 12.0f, roll = PI_F / 12.0f) { box(22, 0, 0, 0, 0, 10, 20, 2, 1.0f, mirror = true) }
    }

    /** Behavior 32: extra ears for deadmau5. */
    fun ears(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("head") {
            part("right_ear", -6, -6, 0) { box(24, 0, -3, -6, -1, 6, 6, 1, 1.0f) }
            part("left_ear", 6, -6, 0) { box(24, 0, -3, -6, -1, 6, 6, 1, 1.0f) }
        }
    }

    /** Behavior 32: bee stinger stuck in a player. */
    fun stinger(): BlockEntityModel = EntityMesh.mesh(16, 16) {
        part("cross_1", pitch = PI_F / 4.0f) { box(0, 0, -1, -0.5f, 0, 2, 1, 0) }
        part("cross_2", pitch = 3.0f * PI_F / 4.0f) { box(0, 0, -1, -0.5f, 0, 2, 1, 0) }
    }

    /** Behavior 37: spin attack riptide effect boxes. */
    fun spinAttack(): BlockEntityModel = EntityMesh.mesh(64, 64) {
        part("box_0", 0, -6.4f, 0, scale = 0.75f) { box(0, 0, -8, -16, -8, 16, 32, 16) }
        part("box_1", 0, -16.0f, 0, scale = 1.5f) { box(0, 0, -8, -16, -8, 16, 32, 16) }
    }

    /**
     * The avatar drawn with the dynamic skin: the player mesh with the ears on the head, the cape on the body and the player-textured elytra
     * 0.125 blocks behind the root; the cape and elytra UVs address the 64x64 dynamic texture layer the 64x32 cape or elytra is uploaded into.
     */
    fun avatar(slim: Boolean): BlockEntityModel {
        val cape = EntityMesh.mesh(64, 64) { part("cape", 0, 0, 2, yaw = PI_F) { box(0, 0, -5, 0, -1, 10, 16, 1) } }.find("cape")!!
        val ears = EARS.find("head")!!.children
        val wings = elytra(height = 64, back = 2.0f).find(EntityMesh.ROOT)!!.children
        return player(slim)
            .replace("head") { it.copy(children = it.children + ears) }
            .replace("body") { it.copy(children = it.children + ("cape" to cape)) }
            .replace(EntityMesh.ROOT) { it.copy(children = it.children + wings) }
    }

    /** rendering/skins-capes behavior 39: the Euler angles (radians, applied Z then Y then X) of `R_x(pitch) × R_z(roll) × R_y(yaw)` given in degrees. */
    fun capeRotation(pitch: Float, roll: Float, yaw: Float): Vec3f {
        val a = Math.toRadians(pitch.toDouble())
        val b = Math.toRadians(roll.toDouble())
        val c = Math.toRadians(yaw.toDouble())
        val sa = sin(a)
        val ca = cos(a)
        val sb = sin(b)
        val cb = cos(b)
        val sc = sin(c)
        val cc = cos(c)
        val m20 = sa * sb * cc - ca * sc
        return Vec3f(
            atan2(sa * cb, sa * sb * sc + ca * cc).toFloat(),
            asin((-m20).coerceIn(-1.0, 1.0)).toFloat(),
            atan2(ca * sb * cc + sa * sc, cb * cc).toFloat(),
        )
    }

    /** [vector] in the frame of a part rotated by [pitch], [yaw] and [roll] (radians, applied Z then Y then X). */
    fun unrotate(vector: Vec3f, pitch: Float, yaw: Float, roll: Float): Vec3f {
        var x = vector.x * cos(roll) + vector.y * sin(roll)
        var y = -vector.x * sin(roll) + vector.y * cos(roll)
        var z = vector.z
        val x1 = x * cos(yaw) - z * sin(yaw)
        z = x * sin(yaw) + z * cos(yaw)
        x = x1
        val y1 = y * cos(pitch) + z * sin(pitch)
        z = -y * sin(pitch) + z * cos(pitch)
        y = y1
        return Vec3f(x, y, z)
    }

    /** rendering/skins-capes behavior 31: the cape shift under humanoid chest equipment, `(0, -0.053125, 0.06875)` blocks in model pixels. */
    val CAPE_ARMOR_OFFSET = Vec3f(0.0f, -0.053125f * 16.0f, 0.06875f * 16.0f)

    val WIDE = player(false)
    val SLIM = player(true)
    val CAPE = cape()
    val ELYTRA = elytra(false)
    val BABY_ELYTRA = elytra(true)
    val EARS = ears()
    val STINGER = stinger()
    val SPIN_ATTACK = spinAttack()

    /** Behavior 36: the fall-flying scale from the fall-flying ticks including the partial tick. */
    fun flyingScale(ticks: Float) = (ticks * ticks / 100.0f).coerceIn(0.0f, 1.0f)

    /** Behavior 36: the fall-flying X rotation by the flying [scale] times (−90 − [pitch]) degrees, then the flying [yaw] (radians) around Y when nonzero. */
    fun fallFlying(matrix: MMat4f, scale: Float, pitch: Float, yaw: Float) {
        matrix.rotateXAssign(Math.toRadians((scale * (-90.0f - pitch)).toDouble()).toFloat())
        if (yaw != 0.0f) matrix.rotateYAssign(yaw)
    }

    /** Behavior 36: the swim X rotation in degrees, the swim [amount] times (−90 − [pitch]) in water and times −90 otherwise. */
    fun swimPitch(amount: Float, pitch: Float, water: Boolean) = amount * if (water) -90.0f - pitch else -90.0f

    /** Behavior 35: flying yaw in radians from movement and look horizontal vectors. */
    fun flyingYaw(moveX: Float, moveZ: Float, lookX: Float, lookZ: Float): Float {
        val m2 = moveX * moveX + moveZ * moveZ
        val l2 = lookX * lookX + lookZ * lookZ
        if (m2 <= 0.00001f || l2 <= 0.00001f) return 0.0f
        val invM = 1.0f / sqrt(m2)
        val invL = 1.0f / sqrt(l2)
        val dot = abs((moveX * invM) * (lookX * invL) + (moveZ * invM) * (lookZ * invL))
        val cross = moveX * lookZ - moveZ * lookX
        return sign(cross) * acos(min(1.0f, dot))
    }

    /** Behavior 33: cape pitch in degrees (6 + lean/2 + flap). */
    fun capePitch(lean: Float, flap: Float) = 6.0f + lean * 0.5f + flap

    /** Behavior 33: the cape lean from the horizontal cloak movement projected on the body forward. */
    fun capeLean(projection: Float, flyingScale: Float) = (100.0f * projection * (1.0f - flyingScale)).coerceIn(0.0f, 150.0f)

    /** Behavior 33: cape sideways lean. */
    fun capeLean2(sideways: Float) = (100.0f * sideways).coerceIn(-20.0f, 20.0f)

    /** Behavior 33: left elytra target (pitch, yaw, roll) in radians. */
    fun elytraTarget(fallFlying: Boolean, crouching: Boolean, normalizedY: Float): Vec3f = when {
        fallFlying -> {
            val r = if (normalizedY < 0.0f) 1.0f - (-normalizedY).pow(1.5f) else 1.0f
            Vec3f(lerp(r, PI_F / 12.0f, PI_F / 9.0f), 0.0f, lerp(r, -PI_F / 12.0f, -PI_F / 2.0f))
        }

        crouching -> Vec3f(2.0f * PI_F / 9.0f, 0.08726646f, -PI_F / 4.0f)
        else -> Vec3f(PI_F / 12.0f, 0.0f, -PI_F / 12.0f)
    }

    /** Behavior 33: player elytra texture selection (skin elytra -> cape while cape part shown -> null). */
    fun <T> elytraTexture(skinElytra: T?, skinCape: T?, capeShown: Boolean): T? = skinElytra ?: if (capeShown) skinCape else null

    /** Behavior 37: spin attack box Y angles wrapped to -180..180 degrees. */
    fun spinBoxAngle(age: Float, boxIndex: Int) = wrapDegrees(age * if (boxIndex == 0) -50.0f else -55.0f)

    /** Behavior 32: stuck object placement (arrow or stinger). */
    data class StuckPlacement(val part: String, val mx: Float, val my: Float, val mz: Float, val yawDeg: Float, val rollDeg: Float)

    private val STUCK_PARTS = arrayOf("head", "body", "left_arm", "right_arm", "left_leg", "right_leg")

    /** Behavior 32: snaps one stinger axis float: > 0.5 -> 1, else 0.5. */
    fun snapStingerAxis(value: Float) = if (value > 0.5f) 1.0f else 0.5f

    /** Behavior 32: generates placements for [count] stuck arrows or stingers seeded by [entityId]. */
    fun stuckPlacements(entityId: Int, count: Int, stinger: Boolean): List<StuckPlacement> {
        if (count <= 0) return emptyList()
        val rng = Lcg48(entityId.toLong())
        return List(count) {
            val part = STUCK_PARTS[rng.nextInt(6)]
            rng.nextInt(1) // cube index
            var mx = rng.nextFloat()
            var my = rng.nextFloat()
            var mz = rng.nextFloat()
            if (stinger) when (rng.nextInt(3)) {
                0 -> mx = snapStingerAxis(mx)
                1 -> my = snapStingerAxis(my)
                else -> mz = snapStingerAxis(mz)
            }
            val dx = -(2.0f * mx - 1.0f)
            val dy = -(2.0f * my - 1.0f)
            val dz = -(2.0f * mz - 1.0f)
            val yawDeg = Math.toDegrees(atan2(dx.toDouble(), dz.toDouble())).toFloat() - 90.0f
            val rollDeg = Math.toDegrees(atan2(dy.toDouble(), sqrt((dx * dx + dz * dz).toDouble()))).toFloat()
            StuckPlacement(part, mx, my, mz, yawDeg, rollDeg)
        }
    }

    /**
     * Behavior 32: places a stuck object on [part] (its own animated transform, not its parents'), at the point of its first cube's uninflated
     * box chosen by the placement, turned to face the placement direction.
     */
    fun stuckTransform(matrix: MMat4f, part: ModelPose.Part, placement: StuckPlacement) {
        HeldItems.part(matrix, part)
        val cube = part.rest.cubes.first()
        val from = cube.from
        val size = cube.size
        matrix.translateAssign(Vec3f((from.x + placement.mx * size.x) / 16.0f, (from.y + placement.my * size.y) / 16.0f, (from.z + placement.mz * size.z) / 16.0f))
        matrix.rotateYAssign(rad(placement.yawDeg))
        matrix.rotateZAssign(rad(placement.rollDeg))
    }

    /** Behavior 36: the crouching render offset in blocks. */
    fun crouchOffset(scale: Float) = -scale * 2.0f / 16.0f
}
