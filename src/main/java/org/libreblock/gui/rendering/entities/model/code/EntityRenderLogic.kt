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
import org.libreblock.data.scoreboard.NameTagVisibilities
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.sqrt

/** Shared formulas of rendering/entity-models: placement, death, shadows and small helpers. */
object EntityRenderLogic {
    const val DROP = 1.501f
    const val MAX_SHADOW = 32.0f
    const val NAME_TAG_STEP = 9 * 1.15f * 0.025f
    const val INVISIBLE_TINT = 654311423

    /** The standard Z-offset layering bias of every pass drawn over another, such as equipment, wolf armor cracks and the shulker. */
    const val Z_OFFSET = 1.0f

    fun rad(degrees: Float) = Math.toRadians(degrees.toDouble()).toFloat()
    fun deg(radians: Float) = Math.toDegrees(radians.toDouble()).toFloat()

    /** Wraps degrees into −180 inclusive through 180 exclusive. */
    fun wrapDegrees(value: Float): Float {
        var wrapped = value % 360.0f
        if (wrapped >= 180.0f) wrapped -= 360.0f
        if (wrapped < -180.0f) wrapped += 360.0f
        return wrapped
    }

    /** Wraps radians into −π inclusive through π exclusive. */
    fun wrapRadians(value: Float): Float {
        val tau = (2 * PI).toFloat()
        var wrapped = value % tau
        if (wrapped >= PI) wrapped -= tau
        if (wrapped < -PI) wrapped += tau
        return wrapped
    }

    fun lerp(t: Float, a: Float, b: Float) = a + t * (b - a)

    /** Shortest-arc blend in degrees: start + amount × wrap(target − start). */
    fun rotLerpDegrees(amount: Float, start: Float, target: Float) = start + amount * wrapDegrees(target - start)

    /** Shortest-path blend: start + amount × wrap(target − start). */
    fun rotlerp(amount: Float, start: Float, target: Float) = start + amount * wrapRadians(target - start)

    /** Behavior 3: whether an entity appears glowing. */
    fun appearsGlowing(sharedGlowing: Boolean, isPlayer: Boolean, localSpectator: Boolean, outlinesKeyHeld: Boolean) =
        sharedGlowing || (isPlayer && localSpectator && outlinesKeyHeld)

    /** Behavior 14: how the base model is submitted; null submits nothing. */
    fun baseMode(invisible: Boolean, ghost: Boolean, glowing: Boolean) = when {
        !invisible || ghost -> ModelDrawFeature.Mode.DRAW
        glowing -> ModelDrawFeature.Mode.OUTLINE
        else -> null
    }

    /** Behavior 14: the base model alpha, 38 of 255 for a body that is not visible but not invisible to the local player. */
    fun baseAlpha(ghost: Boolean) = if (ghost) (INVISIBLE_TINT ushr 24) / 255.0f else 1.0f

    /** Behavior 4: base radius times living scale and age scale, clamped to 32 blocks. */
    fun shadowRadius(base: Float, livingScale: Float = 1.0f, ageScale: Float = 1.0f, babyExtra: Float = 1.0f) =
        min(base * livingScale * ageScale, MAX_SHADOW) * babyExtra

    /** Behavior 4: pufferfish shadow radius replaces the scaled radius outright. */
    fun pufferfishShadowRadius(puffState: Int) = 0.1f + 0.1f * puffState

    /** Behavior 4: slime, magma cube and sulfur cube shadow radius replaces the scaled radius outright. */
    fun cubeShadowRadius(size: Int) = size * 0.25f

    /** Behavior 4: display shadow radius or strength interpolated linearly. */
    fun displayShadow(previous: Float, current: Float, progress: Float, hasState: Boolean = true) =
        if (hasState) lerp(progress, previous, current) else 0.0f

    /** rendering/entity-light-shadows B1: (1 − D ÷ 256) × strength, rounded to single precision. */
    fun shadowStrengthFactor(distance2: Double, strength: Float) = ((1.0 - distance2 / 256.0) * strength).toFloat()

    /** B1: nothing is drawn unless the strength factor is above 0, false when it is not a number. */
    fun shadowDrawn(distance2: Double, strength: Float) = shadowStrengthFactor(distance2, strength) > 0.0f

    /** B4: vertical search depth for shadow cells. */
    fun shadowSearchDepth(strengthFactor: Float, radius: Float) = min(strengthFactor / 0.5f - 1.0f, radius)

    /** B6: alpha of one shadow cell; the entity to cell height difference is taken in double precision, then rounded. */
    fun shadowPieceAlpha(strengthFactor: Float, entityY: Double, cellY: Int, brightness: Float) =
        ((strengthFactor - (entityY - cellY).toFloat() * 0.5f) * 0.5f * brightness).coerceIn(0.0f, 1.0f)

    /** Behavior 6: whether a living entity's name tag is shown. */
    fun showLivingNameTag(
        shouldShow: Boolean,
        hudHidden: Boolean,
        isCamera: Boolean,
        visibleToLocal: Boolean,
        isVehicle: Boolean,
        discrete: Boolean,
        distance2: Double,
        isLocalPlayer: Boolean,
        teamVisibility: NameTagVisibilities?,
        localHasTeam: Boolean = false,
        allied: Boolean = false,
        friendlyInvisibles: Boolean = false,
    ): Boolean {
        if (!shouldShow) return false
        if (discrete && distance2 >= 1024.0) return false
        if (!isLocalPlayer && teamVisibility != null) return teamNameTag(teamVisibility, visibleToLocal, localHasTeam, allied, friendlyInvisibles)
        return !hudHidden && !isCamera && visibleToLocal && !isVehicle
    }

    /** Behavior 6: the team name tag visibility branch of a living entity on a team that is not the local player. */
    fun teamNameTag(visibility: NameTagVisibilities, visibleToLocal: Boolean, localHasTeam: Boolean, allied: Boolean, friendlyInvisibles: Boolean) = when (visibility) {
        NameTagVisibilities.ALWAYS -> visibleToLocal
        NameTagVisibilities.NEVER -> false
        NameTagVisibilities.HIDE_FOR_ENEMIES -> (!localHasTeam && visibleToLocal) || (allied && (friendlyInvisibles || visibleToLocal))
        NameTagVisibilities.HIDE_FOR_MATES -> (!localHasTeam && visibleToLocal) || (!allied && visibleToLocal)
    }

    /** 48-bit LCG of rendering/block-entity-models behavior 88 and rendering/entity-models behaviors 32, 84, 90, 103, 140. */
    class Lcg48(seed: Long) {
        var state: Long = (seed xor 0x5DEECE66DL) and MASK
            private set

        fun next(bits: Int): Int {
            state = (state * 0x5DEECE66DL + 0xBL) and MASK
            return (state ushr (48 - bits)).toInt()
        }

        fun nextFloat(): Float = next(24) / (1 shl 24).toFloat()

        fun nextInt(bound: Int): Int {
            if ((bound and (bound - 1)) == 0) return ((bound.toLong() * next(31).toLong()) shr 31).toInt()
            while (true) {
                val bits = next(31)
                val value = bits % bound
                if (bits - value + (bound - 1) >= 0) return value
            }
        }

        companion object {
            const val MASK = (1L shl 48) - 1L
        }
    }

    /** Behavior 12: the fall angle in degrees for a death time including the partial tick. */
    fun deathFall(deathTime: Float, flip: Float = 90.0f): Float {
        if (deathTime <= 0.0f) return 0.0f
        val fall = min(1.0f, sqrt((deathTime - 1.0f) / 20.0f * 1.6f).let { if (it.isNaN()) 0.0f else it })
        return fall * flip
    }

    /** Behavior 9: the freeze wobble added to the body rotation (degrees) of a shaking entity. */
    fun shakeWobble(age: Float) = (cos(floor(age) * 3.25) * PI * 0.4).toFloat()

    /** Behavior 10: body rotation while riding a living vehicle (degrees). */
    fun ridingBodyRotation(vehicleBody: Float, headYaw: Float): Float {
        val difference = wrapDegrees(headYaw - vehicleBody).coerceIn(-85.0f, 85.0f)
        var body = headYaw - difference
        if (kotlin.math.abs(difference) > 50.0f) body += difference * 0.2f
        return body
    }

    /** The inputs of the living placement of behaviors 9 to 11. */
    data class Placement(
        val bodyRotation: Float,
        val scale: Float = 1.0f,
        val height: Float = 1.8f,
        val deathTime: Float = 0.0f,
        val flip: Float = 90.0f,
        val upsideDown: Boolean = false,
        val sleeping: Boolean = false,
        /** Bed direction step and angle while sleeping with a known bed, and the standing eye height that places the body in it. */
        val bedStep: Vec3f? = null,
        val bedAngle: Float? = null,
        val sleepingEyeHeight: Float = 0.2f,
        val autoSpin: Boolean = false,
        val pitch: Float = 0.0f,
        val age: Float = 0.0f,
    )

    /** Behavior 11: the sleeping turn for a bed facing south, west, north or east. */
    fun bedAngle(facing: Directions) = when (facing) {
        Directions.SOUTH -> 90.0f
        Directions.WEST -> 0.0f
        Directions.NORTH -> 270.0f
        Directions.EAST -> 180.0f
        else -> null
    }

    /** Behavior 11: the turn and the one exclusive branch after it, in degrees. */
    fun rotations(matrix: MMat4f, placement: Placement) = with(placement) {
        if (!sleeping) matrix.rotateYAssign(rad(180.0f - bodyRotation))
        when {
            deathTime > 0.0f -> matrix.rotateZAssign(rad(deathFall(deathTime, flip)))
            autoSpin -> {
                matrix.rotateXAssign(rad(-90.0f - pitch))
                matrix.rotateYAssign(rad(age * -75.0f))
            }

            sleeping -> {
                matrix.rotateYAssign(rad(bedAngle ?: bodyRotation))
                matrix.rotateZAssign(rad(flip))
                matrix.rotateYAssign(rad(270.0f))
            }

            upsideDown -> {
                matrix.translateAssign(Vec3f(0.0f, (height + 0.1f) / scale, 0.0f))
                matrix.rotateZAssign(PI.toFloat())
            }
        }
    }

    /**
     * Behavior 9: sleeping translation, entity scale, the rotation chain, the −1 X and Y flip, the renderer's
     * extra scale and the 1.501 block drop. [rotations] replaces the standard chain, [extra] is the extra scale.
     */
    fun placement(placement: Placement, rotations: (MMat4f) -> Unit = { rotations(it, placement) }, extra: (MMat4f) -> Unit = {}): MMat4f {
        val matrix = MMat4f()
        val step = placement.bedStep
        if (placement.sleeping && step != null) {
            val distance = placement.sleepingEyeHeight - 0.1f
            matrix.translateAssign(Vec3f(-step.x * distance, 0.0f, -step.z * distance))
        }
        matrix.scaleAssign(Vec3f(placement.scale))
        rotations(matrix)
        matrix.scaleAssign(Vec3f(-1.0f, -1.0f, 1.0f))
        extra(matrix)
        matrix.translateAssign(Vec3f(0.0f, -DROP, 0.0f))
        return matrix
    }

    fun clampDegrees(radians: Float, min: Float, max: Float) = rad(deg(radians).coerceIn(min, max))

    /** A triangle wave of period [period]: (|x mod P − P/2| − P/4) / (P/4), mod keeping the sign of x. */
    fun triangleWave(x: Float, period: Float) = (kotlin.math.abs(x % period - period * 0.5f) - period * 0.25f) / (period * 0.25f)
}
