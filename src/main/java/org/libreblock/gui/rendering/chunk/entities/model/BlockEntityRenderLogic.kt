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

package org.libreblock.gui.rendering.chunk.entities.model

import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.util.math.SineTable
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/** Pure formulas of rendering/block-entity-models, shared by renderers and tests. */
object BlockEntityRenderLogic {
    const val FULL_BRIGHT = 15728880
    const val NO_OVERLAY = 655360

    val DYE_TINTS = intArrayOf(
        -393218, -425955, -3715395, -12930086, -75715, -8337633, -816214, -12103854,
        -6447721, -15295332, -7785800, -12827478, -8170446, -10585066, -5231066, -14869215,
    )

    val BRIGHT_SIGN_COLORS = intArrayOf(
        -1, -38881, -65281, -6635315, -256, -4194560, -38476, -8355712, -2894893, -16711681,
        -6283024, -16776961, -7650029, -16711936, -65536, -16777216,
    )

    fun rgb(argb: Int) = RGBColor(argb and 0xFFFFFF)

    fun dyeTint(color: DyeColors?) = DYE_TINTS[color?.ordinal ?: 0]

    fun combineLight(first: Int, second: Int): Int {
        val block = maxOf(first shr 4 and 0xF, second shr 4 and 0xF)
        val sky = maxOf(first shr 20 and 0xF, second shr 20 and 0xF)
        return (block shl 4) or (sky shl 20)
    }

    // chests

    enum class ChestMaterial(val path: String) {
        ENDER("ender"),
        CHRISTMAS("christmas"),
        TRAPPED("trapped"),
        COPPER("copper"),
        COPPER_EXPOSED("copper_exposed"),
        COPPER_WEATHERED("copper_weathered"),
        COPPER_OXIDIZED("copper_oxidized"),
        REGULAR("normal"),
    }

    fun chestMaterial(copper: String?, ender: Boolean, trapped: Boolean, christmas: Boolean): ChestMaterial = when {
        copper != null -> when (copper) {
            "exposed" -> ChestMaterial.COPPER_EXPOSED
            "weathered" -> ChestMaterial.COPPER_WEATHERED
            "oxidized" -> ChestMaterial.COPPER_OXIDIZED
            else -> ChestMaterial.COPPER
        }

        ender -> ChestMaterial.ENDER
        christmas -> ChestMaterial.CHRISTMAS
        trapped -> ChestMaterial.TRAPPED
        else -> ChestMaterial.REGULAR
    }

    fun chestSprite(material: ChestMaterial, type: ChestTypes): String {
        if (material == ChestMaterial.ENDER) return "entity/chest/ender"
        val suffix = when (type) {
            ChestTypes.LEFT -> "_left"
            ChestTypes.RIGHT -> "_right"
            else -> ""
        }
        return "entity/chest/${material.path}$suffix"
    }

    fun chestModel(type: ChestTypes): BlockEntityModel = when (type) {
        ChestTypes.LEFT -> BlockEntityModels.CHEST_LEFT
        ChestTypes.RIGHT -> BlockEntityModels.CHEST_RIGHT
        else -> BlockEntityModels.CHEST_SINGLE
    }

    fun chestFacingY(facing: Directions) = when (facing) {
        Directions.NORTH -> 180.0f
        Directions.WEST -> 90.0f
        Directions.EAST -> 270.0f
        else -> 0.0f
    }

    fun chestAngle(openness: Float, block: Boolean): Float {
        val smoothed = if (block) 1.0f - (1.0f - openness) * (1.0f - openness) * (1.0f - openness) else openness
        return -PI.toFloat() / 2 * smoothed
    }

    // shulker boxes

    fun shulkerSprite(color: DyeColors?): String = "entity/shulker/shulker" + (color?.let { "_" + it.name.lowercase() } ?: "")

    fun shulkerProgress(previous: Float, progress: Float, partial: Float) = previous + (progress - previous) * partial

    fun shulkerFacing(facing: Directions): Vec3f = when (facing) {
        Directions.DOWN -> Vec3f(180.0f, 0.0f, 0.0f)
        Directions.UP -> Vec3f(0.0f)
        Directions.NORTH -> Vec3f(90.0f, 0.0f, 180.0f)
        Directions.SOUTH -> Vec3f(90.0f, 0.0f, 0.0f)
        Directions.WEST -> Vec3f(90.0f, 0.0f, 90.0f)
        Directions.EAST -> Vec3f(90.0f, 0.0f, -90.0f)
    }.let { Vec3f(Math.toRadians(it.x.toDouble()).toFloat(), Math.toRadians(it.y.toDouble()).toFloat(), Math.toRadians(it.z.toDouble()).toFloat()) }

    // banners

    fun bannerAngle(segment: Int) = 22.5f * segment * PI.toFloat() / 180.0f

    fun bannerWallAngle(facing: Directions) = Math.toRadians(chestFacingY(facing).toDouble()).toFloat()

    fun bannerPhase(blockX: Int, blockY: Int, blockZ: Int, gameTime: Long, partial: Float): Float {
        val sum = Math.floorMod(blockX * 7L + blockY * 9L + blockZ * 13L + gameTime, 100L)
        return (sum + partial) / 100.0f
    }

    fun bannerFlagXRotation(phase: Float) = PI.toFloat() * (-0.0125f + 0.01f * cos(2 * PI.toFloat() * phase))

    // signs

    fun signLineY(line: Int, hanging: Boolean): Float {
        val height = if (hanging) 9.0f else 10.0f
        return line * height - 4 * height / 2
    }

    fun darkColor(argb: Int): Int {
        val alpha = (argb ushr 24) and 0xFF
        val red = (((argb ushr 16) and 0xFF) * 0.4f).toInt()
        val green = (((argb ushr 8) and 0xFF) * 0.4f).toInt()
        val blue = ((argb and 0xFF) * 0.4f).toInt()
        return (alpha shl 24) or (red shl 16) or (green shl 8) or blue
    }

    // skulls

    fun skullGroundAngle(segment: Int) = 22.5f * segment * PI.toFloat() / 180.0f

    fun skullWallY(facing: Directions) = Math.toRadians(chestFacingY(facing.inverted).toDouble()).toFloat()

    fun dragonJaw(animation: Float) = 0.2f * (sin(0.2f * PI.toFloat() * animation) + 1.0f)

    fun piglinLeftEar(animation: Float) = -0.2f * (cos(0.24f * PI.toFloat() * animation) + 2.5f)

    fun piglinRightEar(animation: Float) = 0.2f * (cos(0.2f * PI.toFloat() * animation) + 2.5f)

    private val PLAYER_SKINS = arrayOf("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri")

    fun playerSkinIndex(most: Long, least: Long): Int {
        val folded = most xor least
        val h = (folded ushr 32 xor folded).toInt()
        return Math.floorMod(h, 18)
    }

    fun playerSkin(index: Int): String {
        val type = if (index < 9) "slim" else "wide"
        return "textures/entity/player/$type/${PLAYER_SKINS[index % 9]}.png"
    }

    // bells

    fun bellRotation(ticks: Float, direction: Directions?): Vec3f {
        if (direction == null) return Vec3f.EMPTY
        val base = SineTable.sin((ticks / PI.toFloat()).toDouble()) / (4.0f + ticks / 3.0f)
        return when (direction) {
            Directions.NORTH -> Vec3f(-base, 0.0f, 0.0f)
            Directions.SOUTH -> Vec3f(base, 0.0f, 0.0f)
            Directions.EAST -> Vec3f(0.0f, 0.0f, -base)
            Directions.WEST -> Vec3f(0.0f, 0.0f, base)
            else -> Vec3f.EMPTY
        }
    }

    // decorated pots

    fun potFacingAngle(facing: Directions) = Math.toRadians((180.0f - chestFacingY(facing)).toDouble()).toFloat()

    fun potPatternSprite(pattern: String) = "entity/decorated_pot/${pattern}_pottery_pattern"

    fun potWobble(style: Int, progress: Float, partial: Float, startTick: Long, gameTime: Long): ModelTransform? {
        if (progress < 0.0f || progress > 1.0f || style == 0) return null
        val duration = if (style > 0) 7 else 10
        val value = (gameTime - startTick + partial) / duration
        return if (style > 0) {
            ModelTransform(
                rotation = Vec3f(0.015625f * 1.5f * (cos(2 * PI.toFloat() * value) + 0.5f) * sin(PI.toFloat() * value), 0.0f, 0.015625f * sin(2 * PI.toFloat() * value)),
                pivot = Vec3f(0.5f, 0.0f, 0.5f),
            )
        } else {
            ModelTransform(rotation = Vec3f(0.0f, 0.125f * sin(3 * PI.toFloat() * value) * (1 - value), 0.0f), pivot = Vec3f(0.5f, 0.0f, 0.5f))
        }
    }

    // conduits

    fun conduitPhase(ticks: Long) = (ticks / 66 % 3).toInt()

    fun conduitRotation(rotation: Float, partial: Float, active: Boolean) = (if (active) rotation + partial else rotation) * -0.0375f

    fun conduitBob(ticks: Long, partial: Float): Float {
        val u = SineTable.sin(((ticks + partial) * 0.1f).toDouble()) / 2.0f + 0.5f
        return 0.3f + 0.2f * (u * u + u)
    }

    // enchanting table and lectern books

    fun bookOpenness(time: Float, open: Float) = (1.25f + 0.1f * sin(0.02f * time)) * open

    fun bookPageFlip(flip: Float, second: Boolean): Float = ((flip + if (second) 0.75f else 0.25f) - floor(flip + if (second) 0.75f else 0.25f)) * 1.6f - 0.3f

    fun bookLidRotation(openness: Float, left: Boolean) = if (left) PI.toFloat() + openness else -openness

    // beacons

    fun beaconTime(gameTime: Long, partial: Float) = (gameTime % 40).toFloat() + partial

    fun beaconRadiusScale(cameraDistance: Float, scoping: Boolean) = if (scoping) 1.0f else maxOf(1.0f, cameraDistance / 96.0f)

    fun beaconVOffset(animationTime: Float, length: Float): Float {
        val scroll = if (length < 0) animationTime else -animationTime
        val value = 0.2f * scroll - floor(0.1f * scroll)
        return value - floor(value)
    }

    fun beaconSolidTop(length: Float, scale: Float, radius: Float, animationTime: Float) =
        length * scale * 0.5f / radius - 1.0f + beaconVOffset(animationTime, length)

    fun beaconGlowTop(length: Float, scale: Float, animationTime: Float) =
        length * scale - 1.0f + beaconVOffset(animationTime, length)

    fun beaconRing(radius: Float, rotationDegrees: Float): Array<Vec3f> {
        val angle = Math.toRadians(rotationDegrees.toDouble()).toFloat()
        val cos = cos(angle)
        val sin = sin(angle)
        val corners = arrayOf(Vec3f(0.0f, 0.0f, radius), Vec3f(radius, 0.0f, 0.0f), Vec3f(0.0f, 0.0f, -radius), Vec3f(-radius, 0.0f, 0.0f))
        return Array(corners.size) {
            val x = corners[it].x * cos + corners[it].z * sin
            val z = corners[it].z * cos - corners[it].x * sin
            Vec3f(0.5f + x, 0.0f, 0.5f + z)
        }
    }

    fun beaconGlowRing(radius: Float): Array<Vec3f> = arrayOf(
        Vec3f(0.5f - radius, 0.0f, 0.5f - radius), Vec3f(0.5f + radius, 0.0f, 0.5f - radius),
        Vec3f(0.5f + radius, 0.0f, 0.5f + radius), Vec3f(0.5f - radius, 0.0f, 0.5f + radius),
    )

    // end portal and gateway

    fun endPortalY(value: Float) = 0.375f + value * 0.375f

    data class GatewayBeam(val percent: Float, val amount: Float, val height: Int, val magenta: Boolean)

    fun gatewayBeam(age: Long, cooldown: Int, partial: Float, maxY: Int): GatewayBeam? {
        val spawning = age < 200
        if (!spawning && cooldown <= 0) return null
        val percent = if (spawning) ((age + partial) / 200.0f).coerceIn(0.0f, 1.0f) else 1.0f - ((cooldown - partial) / 40.0f).coerceIn(0.0f, 1.0f)
        val amount = sin(PI.toFloat() * percent)
        val height = floor(amount * (if (spawning) maxY else 50)).toInt()
        if (height <= 0) return null
        return GatewayBeam(percent, amount, height, spawning)
    }

    // campfires

    fun campfireDirection(slot: Int, facing: Directions): Directions {
        val facingId = when (facing) {
            Directions.SOUTH -> 0
            Directions.WEST -> 1
            Directions.NORTH -> 2
            Directions.EAST -> 3
            else -> 0
        }
        return arrayOf(Directions.SOUTH, Directions.WEST, Directions.NORTH, Directions.EAST)[Math.floorMod(slot + facingId, 4)]
    }

    // brushable blocks

    fun brushableOffset(progress: Int, hit: Directions): Vec3f {
        val completion = progress / 10.0f * 0.75f
        return when (hit) {
            Directions.EAST -> Vec3f(0.73f + completion, 0.0f, 0.5f)
            Directions.WEST -> Vec3f(0.25f - completion, 0.0f, 0.5f)
            Directions.UP -> Vec3f(0.5f, 0.25f + completion, 0.5f)
            Directions.DOWN -> Vec3f(0.5f, -0.23f - completion, 0.5f)
            Directions.NORTH -> Vec3f(0.5f, 0.0f, 0.25f - completion)
            Directions.SOUTH -> Vec3f(0.5f, 0.0f, 0.73f + completion)
        }
    }

    fun brushableRotation(hit: Directions): Vec3f = Vec3f(0.0f, Math.toRadians((if (hit == Directions.EAST || hit == Directions.WEST) 176.0 else 75.0).toDouble()).toFloat(), 0.0f)

    // shelves

    fun shelfOffset(index: Int, alignToBottom: Boolean, minY: Float, maxY: Float): Vec3f {
        val y = (if (alignToBottom) -0.25f else 0.0f) + minY - (if (alignToBottom) 0.0f else (maxY - minY) / 2)
        return Vec3f((index - 1) * 0.3125f, y, -0.25f)
    }

    // spawners, trial spawners and vaults

    fun spawnerScale(width: Float, height: Float): Float {
        val larger = maxOf(width, height)
        return if (larger > 1.0f) 0.53125f / larger else 0.53125f
    }

    fun vaultAmount(count: Int) = when {
        count <= 1 -> 1
        count <= 16 -> 2
        count <= 32 -> 3
        count <= 48 -> 4
        else -> 5
    }

    fun spin(previous: Float, current: Float, partial: Float): Float {
        var delta = current - previous
        while (delta >= 180.0f) delta -= 360.0f
        while (delta < -180.0f) delta += 360.0f
        return previous + delta * partial
    }

    // structure blocks

    val STRUCTURE_ORIGIN_EDGES = intArrayOf(0xFFE56A6A.toInt(), 0xFF6AE56A.toInt(), 0xFF6A6AE5.toInt())

    fun structureCellColor(path: String): Int = when (path) {
        "air", "cave_air", "void_air" -> 0x008080FF.toInt()
        "structure_void" -> 0x00FFBFBF.toInt()
        "barrier" -> -65536
        "light" -> -256
        else -> 0
    }

    fun structureCellInflation(path: String) = if (path in setOf("air", "cave_air", "void_air")) 0.05f else 0.0f

    // pistons

    data class PistonState(val stateOffset: Int, val base: Boolean, val short: Boolean, val sticky: Boolean)

    fun pistonDrawnState(progress: Float, movedHead: Boolean, source: Boolean, extending: Boolean, sticky: Boolean): PistonState {
        if (movedHead) {
            return PistonState(0, false, progress <= 0.5f, sticky)
        }
        if (source && !extending) {
            return PistonState(0, true, progress >= 0.5f, sticky)
        }
        return PistonState(0, false, false, sticky)
    }

    // copper golem statues

    fun golemAngle(facing: Directions) = Math.toRadians(-chestFacingY(facing.inverted).toDouble()).toFloat()

    fun golemTexture(oxidation: String) = when (oxidation) {
        "exposed" -> "entity/copper_golem/copper_golem_exposed"
        "weathered" -> "entity/copper_golem/copper_golem_weathered"
        "oxidized" -> "entity/copper_golem/copper_golem_oxidized"
        else -> "entity/copper_golem/copper_golem"
    }

    // item forms

    fun chestItemSprite(texture: String): String {
        val split = texture.split(':', limit = 2)
        val path = split.getOrElse(1) { split[0] }
        return "entity/chest/$path"
    }

    fun shulkerItemSprite(texture: String): String {
        val split = texture.split(':', limit = 2)
        val path = split.getOrElse(1) { split[0] }
        return "entity/shulker/$path"
    }

    fun headItemTexture(texture: String): String {
        val split = texture.split(':', limit = 2)
        val path = split.getOrElse(1) { split[0] }
        return "textures/entity/$path.png"
    }

    fun endGlintU(t: Long, u: Float, v: Float): Float {
        val angle = PI.toFloat() / 18
        val scaledU = u * 0.5f
        val scaledV = v * 0.5f
        return scaledU * cos(angle) - scaledV * sin(angle) - (t % 110000L) / 110000.0f
    }

    fun endGlintV(t: Long, u: Float, v: Float): Float {
        val angle = PI.toFloat() / 18
        val scaledU = u * 0.5f
        val scaledV = v * 0.5f
        return scaledU * sin(angle) + scaledV * cos(angle) + (t % 30000L) / 30000.0f
    }

    fun absOrZero(value: Float) = abs(value)
}
