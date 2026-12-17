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

package org.libreblock.data.registries.item.behavior

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.container.stack.ItemStack
import org.libreblock.data.entities.GlobalPosition
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.positions.BlockPosition
import java.util.Random
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.floor

/**
 * Compass, recovery compass, lodestone compass and clock needle angle calculations
 * (spec item/client-behavior statements 40-42).
 */
object NeedleAngleCalculator {
    const val COMPASS_WOBBLE_FACTOR = 0.8f
    const val CLOCK_WOBBLE_FACTOR = 0.9f
    private const val COMPASS_HASH_MULT = 1327217883
    private const val COMPASS_HASH_DIV = 2147483648.0f
    private val MIN_TARGET_DIST_SQ = 1.0E-5f.toDouble()
    private const val TWO_PI_F = (2.0 * PI).toFloat()

    data class TargetPosition(val dimension: ResourceLocation, val position: BlockPosition)

    enum class CompassTarget { NONE, LODESTONE, SPAWN, RECOVERY }
    enum class ClockSource { DAYTIME, MOON_PHASE, RANDOM }

    fun posmod(x: Float, m: Float): Float = ((x % m) + m) % m

    /** Statement 40.2: per-model-property wobbler state. */
    class Wobbler(
        val wobble: Boolean,
        val factor: Float,
    ) {
        var rotation: Float = 0.0f
            private set
        var velocity: Float = 0.0f
            private set
        var lastTick: Long = 0L
            private set

        fun shouldUpdate(gameTime: Long): Boolean = !wobble || lastTick != gameTime

        fun update(gameTime: Long, target: Float) {
            if (!wobble) {
                rotation = target
                return
            }
            if (lastTick == gameTime) return
            lastTick = gameTime
            val d = posmod(target - rotation + 0.5f, 1.0f) - 0.5f
            velocity = (velocity + d * 0.1f) * factor
            rotation = posmod(rotation + velocity, 1.0f)
        }
    }

    /** Statement 41: compass property node state (shared across stacks drawn with that node). */
    class CompassNode(
        val wobble: Boolean = true,
        val targetMode: CompassTarget = CompassTarget.SPAWN,
        val random: Random = Random(),
    ) {
        val targetWobbler = Wobbler(wobble, COMPASS_WOBBLE_FACTOR)
        val noTargetWobbler = Wobbler(wobble, COMPASS_WOBBLE_FACTOR)

        fun evaluate(
            stack: ItemStack,
            hasOwner: Boolean,
            hasClientLevel: Boolean,
            levelDimension: ResourceLocation?,
            gameTime: Long,
            runsNormally: Boolean,
            ownerPosition: Vec3d,
            ownerVisualYaw: Float,
            isLocalPlayer: Boolean,
            seed: Int,
            spawnPosition: TargetPosition? = null,
            lastDeathPosition: TargetPosition? = null,
        ): Float {
            if (!hasOwner || !hasClientLevel || levelDimension == null) return 0.0f

            val target = resolveTarget(targetMode, stack, spawnPosition, lastDeathPosition)
            if (!isTargetValid(target, levelDimension, ownerPosition)) {
                if (noTargetWobbler.shouldUpdate(gameTime)) {
                    noTargetWobbler.update(gameTime, random.nextFloat())
                }
                val h = seed * COMPASS_HASH_MULT // 32-bit signed wrapping multiply
                return posmod(noTargetWobbler.rotation + h.toFloat() / COMPASS_HASH_DIV, 1.0f)
            }

            val tx = target!!.position.x + 0.5
            val tz = target.position.z + 0.5
            val angle = (atan2(tz - ownerPosition.z, tx - ownerPosition.x) / TWO_PI_F).toFloat()
            val yaw = posmod(ownerVisualYaw / 360.0f, 1.0f)

            val raw = if (isLocalPlayer && runsNormally) {
                if (targetWobbler.shouldUpdate(gameTime)) {
                    targetWobbler.update(gameTime, 0.5f - (yaw - 0.25f))
                }
                angle + targetWobbler.rotation
            } else {
                0.5f - (yaw - 0.25f - angle)
            }
            return posmod(raw, 1.0f)
        }
    }

    /** Statement 42: clock property node state (shared across stacks drawn with that node). */
    class ClockNode(
        val wobble: Boolean = true,
        val source: ClockSource = ClockSource.DAYTIME,
        val random: Random = Random(),
    ) {
        val wobbler = Wobbler(wobble, CLOCK_WOBBLE_FACTOR)

        fun evaluate(
            hasOwner: Boolean,
            hasClientLevel: Boolean,
            gameTime: Long,
            sunAngleDegrees: Float = 0.0f,
            moonPhaseIndex: Int = 0,
        ): Float {
            if (!hasOwner || !hasClientLevel) return 0.0f
            val target = when (source) {
                ClockSource.DAYTIME -> sunAngleDegrees / 360.0f
                ClockSource.MOON_PHASE -> moonPhaseIndex.toFloat() / 8.0f
                ClockSource.RANDOM -> random.nextFloat()
            }
            wobbler.update(gameTime, target)
            return wobbler.rotation
        }
    }

    fun resolveTarget(
        mode: CompassTarget,
        stack: ItemStack,
        spawnPosition: TargetPosition?,
        lastDeathPosition: TargetPosition?,
    ): TargetPosition? = when (mode) {
        CompassTarget.NONE -> null
        CompassTarget.LODESTONE -> lodestoneTarget(stack)
        CompassTarget.SPAWN -> spawnPosition
        CompassTarget.RECOVERY -> lastDeathPosition
    }

    fun lodestoneTarget(stack: ItemStack): TargetPosition? {
        val map = ItemData[stack, "minecraft:lodestone_tracker"] as? Map<*, *> ?: return null
        if (map["has_global_position"] == false) return null
        val targetMap = map["target"] as? Map<*, *>
        val dimRaw = targetMap?.get("dimension") ?: map["dimension"] ?: return null
        val posRaw = targetMap?.get("pos") ?: map["position"] ?: return null
        val pos = when (posRaw) {
            is BlockPosition -> posRaw
            is Long -> BlockPosition((posRaw shr 38).toInt(), (posRaw shl 52 shr 52).toInt(), (posRaw shl 26 shr 38).toInt())
            is IntArray -> if (posRaw.size == 3) BlockPosition(posRaw[0], posRaw[1], posRaw[2]) else return null
            is List<*> -> if (posRaw.size == 3) BlockPosition((posRaw[0] as Number).toInt(), (posRaw[1] as Number).toInt(), (posRaw[2] as Number).toInt()) else return null
            else -> return null
        }
        return TargetPosition(ResourceLocation.of(dimRaw.toString()), pos)
    }

    fun isTargetValid(target: TargetPosition?, levelDimension: ResourceLocation, ownerPosition: Vec3d): Boolean {
        if (target == null || target.dimension != levelDimension) return false
        val dx = (target.position.x + 0.5) - ownerPosition.x
        val dy = (target.position.y + 0.5) - ownerPosition.y
        val dz = (target.position.z + 0.5) - ownerPosition.z
        return dx * dx + dy * dy + dz * dz >= MIN_TARGET_DIST_SQ
    }

    /** Statement 41.5: map `[0, 1)` compass value to sprite index `0..31` (16 = straight ahead). */
    fun compassSpriteIndex(value: Float): Int {
        if (value.isNaN()) return 16
        val scaled = value * 32.0f
        val thresholdIndex = floor(scaled + 0.5f).toInt().coerceIn(0, 32)
        return ((thresholdIndex - 16) % 32 + 32) % 32
    }

    /** Statement 42.3: map `[0, 1)` clock value to sprite index `0..63`. */
    fun clockSpriteIndex(value: Float): Int {
        if (value.isNaN()) return 0
        val scaled = value * 64.0f
        val thresholdIndex = floor(scaled + 0.5f).toInt().coerceIn(0, 64)
        return thresholdIndex % 64
    }
}
