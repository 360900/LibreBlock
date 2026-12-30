/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.hud.spec

import de.bixilon.kmath.mat.mat4.f.Mat4f
import de.bixilon.kmath.vec.vec2.f.Vec2f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kmath.vec.vec3.i.Vec3i
import de.bixilon.kmath.vec.vec4.f.Vec4f
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil.validate
import org.libreblock.data.scoreboard.team.TeamFormatting
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPosition.Companion.clampX
import org.libreblock.data.world.positions.BlockPosition.Companion.clampY
import org.libreblock.data.world.positions.BlockPosition.Companion.clampZ
import org.libreblock.physics.VanillaMath
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.NumberFormat
import org.libreblock.protocol.packets.s2c.play.scoreboard.format.StyledFormat
import org.libreblock.util.math.SineTable
import java.util.UUID
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.asin
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt

/** Pure layout and drawing values of the in-game HUD (spec ui/hud). */
object HudSpec {
    data class Size(val scale: Int, val width: Int, val height: Int)

    fun scale(framebufferWidth: Int, framebufferHeight: Int, requestedMax: Int = 0, forcedUnicode: Boolean = false): Size {
        var scale = 1
        while (scale != requestedMax &&
            scale < framebufferWidth && scale < framebufferHeight &&
            framebufferWidth / (scale + 1) >= 320 &&
            framebufferHeight / (scale + 1) >= 240
        ) {
            scale++
        }
        if (forcedUnicode && scale % 2 == 1) scale++
        return Size(scale, ceilDiv(framebufferWidth, scale), ceilDiv(framebufferHeight, scale))
    }

    fun ceilDiv(value: Int, divisor: Int) = (value + divisor - 1) / divisor

    enum class AttackIndicator { NONE, FULL, PROGRESS }

    /** Statement 16: the crosshair indicator for strength [a], attack-strength [delay] and whether the pick is a [living], [alive] entity hit [inRange]. */
    fun crosshairAttackIndicator(a: Float, delay: Float, living: Boolean, alive: Boolean, inRange: Boolean) = when {
        living && a >= 1.0f && delay > 5.0f && alive && inRange -> AttackIndicator.FULL
        a < 1.0f -> AttackIndicator.PROGRESS
        else -> AttackIndicator.NONE
    }

    fun crosshairAttackProgress(attackStrength: Float) = (attackStrength * 17).toInt()
    fun hotbarAttackProgress(attackStrength: Float) = (attackStrength * 19).toInt()
    fun crosshairAttackX(guiWidth: Int) = guiWidth / 2 - 8
    fun crosshairAttackY(guiHeight: Int) = guiHeight / 2 + 9

    fun crosshairX(guiWidth: Int) = (guiWidth - 15) / 2
    fun crosshairY(guiHeight: Int) = (guiHeight - 15) / 2
    fun hotbarX(guiWidth: Int) = guiWidth / 2 - 91
    fun hotbarY(guiHeight: Int) = guiHeight - 22
    fun selectionX(guiWidth: Int, slot: Int) = guiWidth / 2 - 92 + slot * 20
    fun selectionY(guiHeight: Int) = guiHeight - 23
    fun itemX(guiWidth: Int, slot: Int) = guiWidth / 2 - 88 + slot * 20
    fun itemY(guiHeight: Int) = guiHeight - 19

    /** Statement 21: x and y scale of a popping item around (item x + 8, item y + 12), null without a pop. */
    fun itemPop(popTime: Int, partial: Float): Vec2f? {
        val pop = popTime - partial
        if (pop <= 0.0f) return null
        val squeeze = 1.0f + pop / 5.0f
        return Vec2f(1.0f / squeeze, (squeeze + 1.0f) / 2.0f)
    }
    fun offhandPlateX(guiWidth: Int, left: Boolean) = if (left) guiWidth / 2 - 120 else guiWidth / 2 + 91
    fun offhandItemX(guiWidth: Int, left: Boolean) = if (left) guiWidth / 2 - 117 else guiWidth / 2 + 101
    fun offhandY(guiHeight: Int) = guiHeight - 23
    fun offhandItemY(guiHeight: Int) = guiHeight - 19

    fun hotbarAttackBackgroundX(guiWidth: Int, leftHanded: Boolean) = if (leftHanded) guiWidth / 2 - 113 else guiWidth / 2 + 97
    fun hotbarAttackBackgroundY(guiHeight: Int) = guiHeight - 20

    /** Top and bottom of the cooldown overlay of an item at text top [y] for cooldown fraction [c] (statement 22), null when nothing draws. */
    fun cooldownOverlay(y: Int, c: Float): Pair<Int, Int>? {
        if (c <= 0.0f) return null
        val top = y + floor(16.0f * (1.0f - c)).toInt()
        return Pair(top, top + ceil(16.0f * c).toInt())
    }

    /** The configured background colour for a caller's default opacity (statement 2a). */
    fun background(chatOnly: Boolean, textBackgroundOpacity: Float, defaultOpacity: Float): Int =
        (floor((if (chatOnly) defaultOpacity else textBackgroundOpacity) * 255.0f).toInt() shl 24)

    /** The backdrop multiplied per channel by the text colour (statement 2a). */
    fun textBackdrop(background: Int, textColor: Int): Int {
        var result = 0
        for (shift in intArrayOf(24, 16, 8, 0)) {
            result = result or (((background ushr shift and 0xFF) * (textColor ushr shift and 0xFF) / 255) shl shift)
        }
        return result
    }

    // world-space overlays

    fun waterColor(brightness: Float): Int = ((25 shl 24) or (channel(brightness) shl 16) or (channel(brightness) shl 8) or channel(brightness))

    fun waterU(yaw: Float) = -yaw / 64.0f

    /** Splits texture coordinates from [start] to [end] into repeat cells: fraction along the span at both ends, then the in-texture coordinate at both ends. */
    fun repeatCells(start: Float, end: Float): List<FloatArray> {
        val low = minOf(start, end) + 0.0f
        val high = maxOf(start, end) + 0.0f
        val cuts = listOf(low) + (floor(low).toInt() + 1..ceil(high).toInt() - 1).map { it.toFloat() } + high
        return cuts.zipWithNext().map { (a, b) ->
            val base = floor((a + b) / 2.0f)
            val fa = (a - start) / (end - start) + 0.0f
            val fb = (b - start) / (end - start) + 0.0f
            if (start <= end) floatArrayOf(fa, fb, a - base, b - base) else floatArrayOf(fb, fa, b - base, a - base)
        }.sortedBy { it[0] }
    }
    fun waterV(pitch: Float) = pitch / 64.0f

    /** Device coordinates of the block or water overlay quad point ([x], [y]), with the quad from (-1, -1) to (1, 1) at depth -0.5 under [projection]. */
    fun waterCorner(projection: Mat4f, x: Float, y: Float): Vec2f = (projection * Vec4f(x, y, -0.5f, 1.0f)).let { Vec2f(it.x / it.w, it.y / it.w) }

    fun vignetteNext(value: Float, localBrightness: Float): Float {
        val target = (1.0f - localBrightness).coerceIn(0.0f, 1.0f)
        return value + (target - value) * 0.01f
    }

    fun vignetteTint(value: Float): Int = gray((value.coerceIn(0.0f, 1.0f) * 255.0f).toInt())

    fun borderTint(brightness: Float, strength: Float): Int {
        if (strength <= 0.0f) return gray((brightness * 255.0f).toInt())
        val red = (brightness * (1.0f - strength) * 255.0f).toInt()
        val green = ((brightness + (1.0f - brightness) * strength) * 255.0f).toInt()
        return (255 shl 24) or (red shl 16) or (green shl 8) or green
    }

    fun borderStrength(distance: Double, warningDistance: Double): Float {
        val single = distance.toFloat().toDouble()
        if (!(single < warningDistance)) return 0.0f
        return (1.0f - (single / warningDistance).toFloat()).coerceIn(0.0f, 1.0f)
    }

    /**
     * The axis-aligned box (min x, y, z, max x, y, z) enclosing the near-plane corners of a camera at the eye looking along the unit vector front,
     * with the near distance and the near plane's half width and half height (statement 5b).
     */
    fun nearPlaneBox(x: Double, y: Double, z: Double, fx: Double, fy: Double, fz: Double, near: Double, halfWidth: Double, halfHeight: Double): DoubleArray {
        var rx = -fz
        var rz = fx
        val length = sqrt(rx * rx + rz * rz)
        if (length < 1.0E-6) {
            rx = 1.0
            rz = 0.0
        } else {
            rx /= length
            rz /= length
        }
        val ux = -rz * fy
        val uy = rz * fx - rx * fz
        val uz = rx * fy
        val box = doubleArrayOf(Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE)
        for (sx in intArrayOf(-1, 1)) for (sy in intArrayOf(-1, 1)) {
            val cx = x + fx * near + rx * halfWidth * sx + ux * halfHeight * sy
            val cy = y + fy * near + uy * halfHeight * sy
            val cz = z + fz * near + rz * halfWidth * sx + uz * halfHeight * sy
            box[0] = min(box[0], cx); box[1] = min(box[1], cy); box[2] = min(box[2], cz)
            box[3] = max(box[3], cx); box[4] = max(box[4], cy); box[5] = max(box[5], cz)
        }
        return box
    }

    /** Block positions touched by the box, by section x, z and y, then within a section by y, z and x (statement 5b). */
    fun nearPlaneBlocks(box: DoubleArray): List<BlockPosition> {
        val positions = mutableListOf<BlockPosition>()
        for (x in floor(box[0]).toInt()..floor(box[3]).toInt()) for (y in floor(box[1]).toInt()..floor(box[4]).toInt()) for (z in floor(box[2]).toInt()..floor(box[5]).toInt()) {
            positions += BlockPosition(x.clampX(), y.clampY(), z.clampZ())
        }
        return positions.sortedWith(compareBy({ it.x shr 4 }, { it.z shr 4 }, { it.y shr 4 }, { it.y }, { it.z }, { it.x }))
    }

    const val SPYGLASS_IDLE = 0.5f

    /** One frame of the scope scale approach to 1.125 (statement 9). */
    fun spyglassScale(scale: Float, deltaTicks: Float) = scale + 0.5f * deltaTicks * (1.125f - scale)

    data class Square(val left: Int, val top: Int, val right: Int, val bottom: Int)

    fun spyglassSquare(guiWidth: Int, guiHeight: Int, scale: Float): Square {
        val size = floor(min(guiWidth, guiHeight) * scale).toInt()
        val left = (guiWidth - size) / 2
        val top = (guiHeight - size) / 2
        return Square(left, top, left + size, top + size)
    }

    fun freezingAlpha(frozenTicks: Int): Float = min(frozenTicks, 140) / 140.0f

    fun portalAlpha(intensity: Float): Int {
        if (intensity <= 0.0f) return 0
        val alpha = if (intensity < 1.0f) intensity * intensity * intensity * intensity * 0.8f + 0.2f else 1.0f
        return (alpha * 255.0f).toInt().coerceIn(0, 255)
    }

    fun nauseaStrength(intensity: Float, screenEffectScale: Float): Float = intensity * (1.0f - screenEffectScale)

    fun nauseaSize(strength: Float) = 2.0f - strength

    fun nauseaTint(strength: Float): Int {
        val red = (0.2f * strength * 255.0f).toInt()
        val green = (0.4f * strength * 255.0f).toInt()
        val blue = (0.2f * strength * 255.0f).toInt()
        return (255 shl 24) or (red shl 16) or (green shl 8) or blue
    }

    fun damageTiltZ(hurtTime: Int, hurtDuration: Int, strength: Float): Float {
        if (hurtTime <= 0 || hurtDuration <= 0) return 0.0f
        val h = hurtTime.toFloat() / hurtDuration
        val s = SineTable.sin((h * h * h * h * 3.1415927f).toDouble())
        return (-(s.toDouble() * 14.0 * strength.toDouble())).toFloat()
    }

    fun deathTiltZ(deathTicks: Int): Float = 40.0f - 8000.0f / (min(deathTicks, 20) + 200)

    /**
     * View-space corners (bottom-left, top-left, top-right, bottom-right, the winding of every overlay quad) of a fire quad (statement 5d): a 1 by 1 quad at depth -0.5,
     * rotated by -10 degrees times [side] about the vertical axis, then translated by (0.24 times [side], -0.3, 0).
     */
    fun fireQuad(side: Float): List<FloatArray> {
        val angle = Math.toRadians(-10.0 * side)
        val cos = cos(angle).toFloat()
        val sin = sin(angle).toFloat()
        return listOf(-0.5f to -0.5f, -0.5f to 0.5f, 0.5f to 0.5f, 0.5f to -0.5f).map { (x, y) ->
            floatArrayOf(x * cos - 0.5f * sin + 0.24f * side, y - 0.3f, -x * sin - 0.5f * cos)
        }
    }

    // water/fire constants
    val FIRE_TINT = 0xE5FFFFFF.toInt()
    const val BLOCK_OVERLAY_TINT = 0xFF191919.toInt()

    // blending (statement 2b), channels 0..1

    fun vignetteBlend(destination: Float, texel: Float, tint: Float = 1.0f) = destination * (1.0f - texel * tint)
    fun additiveBlend(destination: Float, source: Float) = destination + source
    fun invertBlend(destination: Float, source: Float) = source * (1.0f - destination) + destination * (1.0f - source)

    /** Fills (x0, y0, x1, y1, colour) of a visible item bar at item (x, y) (statement 22). */
    fun itemBar(x: Int, y: Int, width: Int, color: Int): List<IntArray> = listOf(
        intArrayOf(x + 2, y + 13, x + 15, y + 15, 0xFF000000.toInt()),
        intArrayOf(x + 2, y + 13, x + 2 + width, y + 14, color or (0xFF shl 24)),
    )

    // health

    data class HealthMetrics(val rows: Int, val rowHeight: Int, val left: Int, val right: Int, val base: Int)

    fun healthMetrics(guiWidth: Int, guiHeight: Int, maximum: Int, absorption: Int): HealthMetrics {
        val rows = ceilDiv(maximum + absorption, 20)
        return HealthMetrics(rows, max(10 - (rows - 2), 3), guiWidth / 2 - 91, guiWidth / 2 + 91, guiHeight - 39)
    }

    fun heartSprite(type: String, hardcore: Boolean, half: Boolean, blinking: Boolean) =
        "hud/heart/" + type + (if (hardcore) "hardcore_" else "") + (if (half) "half" else "full") + (if (blinking) "_blinking" else "")

    fun containerSprite(hardcore: Boolean, blinking: Boolean) = "hud/heart/container" + (if (hardcore) "_hardcore" else "") + (if (blinking) "_blinking" else "")

    fun healthContainers(maximum: Int) = ceilDiv(maximum, 2)
    fun absorptionContainers(absorption: Int) = ceilDiv(absorption, 2)

    fun blink(deadline: Long, tickCount: Long): Boolean =
        deadline > tickCount && ((deadline - tickCount) / 3) % 2 == 1L

    fun regenerationOffset(hasRegeneration: Boolean, tickCount: Int, maximum: Int): Int =
        if (hasRegeneration) tickCount % ceilDiv(maximum + 5, 1) else -1

    fun lowHealthJitter(random: java.util.Random, healthPlusAbsorption: Int): Int =
        if (healthPlusAbsorption <= 4) random.nextInt(2) else 0

    fun healthSeed(guiTick: Long) = guiTick * 312871L

    /** Delayed health and blink deadline of the player hearts (statement 26). */
    class HealthTracker {
        var blinkDeadline = 0L
            private set
        var displayed = 0
            private set
        private var remembered = 0
        private var timer = 0L

        fun tick(tickCount: Long, health: Int, damageCooldown: Boolean, now: Long) {
            if (health < remembered && damageCooldown) {
                timer = now
                blinkDeadline = tickCount + 20
            } else if (health > remembered && damageCooldown) {
                timer = now
                blinkDeadline = tickCount + 10
            }
            if (now - timer > 1000) {
                displayed = health
                timer = now
            }
            remembered = health
        }
    }

    /** The selected item name timer (statement 24). */
    class SelectedName<T : Any> {
        var timer = 0
            private set
        var remembered: T? = null
            private set

        fun tick(selected: T?, same: (T, T) -> Boolean, notificationTime: Float) {
            val remembered = this.remembered
            timer = when {
                selected == null -> 0
                remembered == null || !same(selected, remembered) -> selectedNameTimer(notificationTime)
                timer > 0 -> timer - 1
                else -> timer
            }
            this.remembered = selected
        }
    }

    fun selectedNameY(guiHeight: Int, canBeHurt: Boolean) = guiHeight - 59 + if (canBeHurt) 0 else 14

    // armour, food, air and mounts

    fun armourTop(base: Int, rows: Int, rowHeight: Int) = base - (rows - 1) * rowHeight - 10

    fun foodShake(random: java.util.Random, saturation: Float, food: Int, guiTick: Long): Int =
        if (saturation <= 0.0f && guiTick % (food * 3 + 1) == 0L) random.nextInt(3) - 1 else 0

    data class Air(val full: Int, val popping: Int, val empty: Int, val line: Int)

    fun air(guiHeight: Int, maximum: Int, currentSupply: Int, underwater: Boolean, mountHeartRows: Int = 0): Air {
        val current = currentSupply.coerceIn(0, maximum)
        val delay = if (current != 0 && underwater) 1 else 0
        val full = ceilDiv((current - 2) * 10, maximum).coerceAtLeast(0)
        val popping = ceilDiv(current * 10, maximum)
        val empty = 10 - ceilDiv((current + delay) * 10, maximum)
        return Air(full, popping, empty, guiHeight - 39 - 10 - max(0, mountHeartRows - 1) * 10)
    }

    fun airPopVolume(empty: Int) = 0.5f + 0.1f * max(0, empty - 2)
    fun airPopPitch(empty: Int) = 1.0f + 0.1f * max(0, empty - 4)

    fun mountHearts(maximumHealth: Float): Int = min(30, ((maximumHealth + 0.5f).toInt()) / 2)

    // contextual bars

    enum class ContextualBar { EMPTY, EXPERIENCE, LOCATOR, JUMP }

    /** Statement 37. */
    fun contextualBar(locator: Boolean, jump: Boolean, experience: Boolean, jumping: Boolean, experienceRecent: Boolean): ContextualBar = when {
        locator && jump && jumping -> ContextualBar.JUMP
        locator && experience && experienceRecent -> ContextualBar.EXPERIENCE
        locator -> ContextualBar.LOCATOR
        jump -> ContextualBar.JUMP
        experience -> ContextualBar.EXPERIENCE
        else -> ContextualBar.EMPTY
    }

    /** Statement 37: a jumpable vehicle takes the bar from the locator while a jump charges or the vehicle cools down. */
    fun jumpActive(scale: Float, cooldown: Int) = scale > 0.0f || cooldown > 0

    /** Statement 41: the jump bar foreground, null for the cooldown sprite, otherwise the progress width. */
    fun jumpProgress(scale: Float, cooldown: Int): Int? = if (cooldown > 0) null else barProgressWidth(scale)

    /** The experience display start of a newly created local player (world/waypoints statement 18). */
    const val EXPERIENCE_UNSET = Int.MIN_VALUE

    /** The experience display start after `set_experience` changes progress from [old] to [new] at player tick [tick]. */
    fun experienceStart(start: Int, old: Float, new: Float, tick: Int): Int = when {
        old == new -> start
        start == EXPERIENCE_UNSET -> EXPERIENCE_UNSET + 1
        else -> tick
    }

    fun experienceRecent(start: Int, tick: Int) = start + 100 > tick

    fun levelY(guiHeight: Int) = guiHeight - 35
    const val LEVEL_COLOR = 0xFF80FF20.toInt()

    fun experienceProgressWidth(progress: Float) = (progress * 183).toInt()
    fun barProgressWidth(progress: Float) = if (progress <= 0.0f) 0 else floor(progress * 181).toInt() + 1
    fun contextualBarX(guiWidth: Int) = (guiWidth - 182) / 2
    fun contextualBarY(guiHeight: Int) = guiHeight - 29

    // effects

    fun effectX(guiWidth: Int, count: Int, harmful: Boolean, y: Int): Pair<Int, Int> {
        return Pair(guiWidth - 25 * count, if (harmful) y + 26 else y)
    }

    data class EffectKey(val ambient: Boolean, val infinite: Boolean, val duration: Int, val color: Int)

    /** Effects that both last longer than this are ordered without their duration */
    const val EFFECT_ORDER_LIMIT = 32147

    /** Natural effect instance order (statement 42); the HUD draws it reversed. */
    val EFFECT_ORDER = Comparator<EffectKey> { a, b ->
        val ambient = a.ambient.compareTo(b.ambient)
        when {
            ambient != 0 -> ambient
            (a.duration <= EFFECT_ORDER_LIMIT || b.duration <= EFFECT_ORDER_LIMIT) && !(a.ambient && b.ambient) -> compareValuesBy(a, b, { it.infinite }, { it.duration }, { it.color })
            else -> a.color.compareTo(b.color)
        }
    }

    data class EffectSlot(val x: Int, val y: Int)

    /** Background positions for effects in draw order (statement 43). */
    fun effectSlots(guiWidth: Int, demo: Boolean, beneficial: List<Boolean>): List<EffectSlot> {
        var good = 0
        var bad = 0
        val top = if (demo) 16 else 1
        return beneficial.map {
            if (it) EffectSlot(guiWidth - 25 * ++good, top) else EffectSlot(guiWidth - 25 * ++bad, top + 26)
        }
    }

    /** Icon alpha (statement 44): only a non-ambient entry ending within 200 ticks flickers; [remaining] is -1 when infinite. */
    fun effectIconAlpha(ambient: Boolean, remaining: Int) = if (!ambient && remaining != -1 && remaining <= 200) effectIconAlpha(remaining) else 1.0f

    fun effectIconAlpha(remaining: Int): Float {
        val used = 10 - remaining / 20
        val first = (remaining / 10.0f / 5.0f * 0.5f).coerceIn(0.0f, 0.5f)
        val second = SineTable.cos((remaining * PI.toFloat() / 5.0f).toDouble()) * (used / 10.0f * 0.25f).coerceIn(0.0f, 0.25f)
        return (first + second).coerceIn(0.0f, 1.0f)
    }

    /** Duration text of a finite effect in the inventory list (entity/effects 29). */
    fun effectDuration(duration: Int, tickRate: Float): String {
        val seconds = floor(floor(duration.toFloat() * 1.0f).toInt() / tickRate).toInt()
        val minutes = seconds / 60
        val hours = minutes / 60
        return if (hours > 0) "%02d:%02d:%02d".format(hours, minutes % 60, seconds % 60) else "%02d:%02d".format(minutes % 60, seconds % 60)
    }

    // boss bars

    fun bossBarY(index: Int) = 12 + index * 19
    fun bossBarCount(guiHeight: Int): Int {
        val limit = guiHeight / 3
        if (limit <= 12) return 0
        return ceilDiv(limit - 12, 19)
    }

    fun bossProgressWidth(progress: Float): Int = if (progress <= 0.0f) 0 else floor(progress * 181.0f).toInt() + 1

    class BossLerp {
        var current = 0.0f
            private set
        private var target = 0.0f
        private var started = 0L

        fun reset(value: Float) {
            current = value
            target = value
            started = 0
        }

        fun set(value: Float, now: Long) {
            current = valueAt(now)
            target = value
            started = now
        }

        fun value(now: Long) = valueAt(now)

        private fun valueAt(now: Long): Float {
            val elapsed = ((now - started) / 100.0f).coerceIn(0.0f, 1.0f)
            return current + (target - current) * elapsed
        }
    }

    // titles, action bar and selected name

    fun titleAlpha(timer: Float, fadeIn: Int, stay: Int, fadeOut: Int, partial: Float): Int {
        if (timer <= 0.0f) return 0
        val t = timer - partial
        var alpha = 255
        if (timer > fadeOut + stay) {
            if (fadeIn <= 0) alpha = 255 else alpha = ((fadeIn + stay + fadeOut - t) * 255.0f / fadeIn).toInt()
        }
        if (timer <= fadeOut) {
            if (fadeOut <= 0) alpha = 255 else alpha = (t * 255.0f / fadeOut).toInt()
        }
        return alpha.coerceIn(0, 255)
    }

    /** Title texts and timer (statement 58). */
    class TitleState<T : Any> {
        var fadeIn = 10
            private set
        var stay = 70
            private set
        var fadeOut = 20
            private set
        var title: T? = null
            private set
        var subtitle: T? = null
            private set
        var timer = 0
            private set

        fun times(fadeIn: Int, stay: Int, fadeOut: Int) {
            if (fadeIn >= 0) this.fadeIn = fadeIn
            if (stay >= 0) this.stay = stay
            if (fadeOut >= 0) this.fadeOut = fadeOut
            if (title != null && timer > 0) timer = this.fadeIn + this.stay + this.fadeOut
        }

        fun resetTimes() = times(10, 70, 20)

        fun title(title: T) {
            this.title = title
            timer = fadeIn + stay + fadeOut
        }

        fun subtitle(subtitle: T) {
            this.subtitle = subtitle
        }

        fun clear() {
            title = null
            subtitle = null
            timer = 0
        }

        fun tick() {
            if (timer <= 0) return
            if (--timer <= 0) clear()
        }

        fun alpha(partial: Float) = if (title == null) 0 else titleAlpha(timer.toFloat(), fadeIn, stay, fadeOut, partial)
    }

    fun actionBarAlpha(timer: Float, partial: Float): Int {
        if (timer <= 0.0f) return 0
        return ((timer - partial) * 255.0f / 20.0f).toInt().coerceIn(0, 255)
    }

    fun selectedNameAlpha(timer: Int): Int = (timer * 256 / 10).coerceAtMost(255)
    fun selectedNameTimer(notificationTime: Float) = (40.0f * notificationTime).toInt()

    // chat

    fun chatWidth(percent: Double) = floor(percent * 280.0 + 40.0).toInt()
    fun chatHeight(percent: Double) = floor(percent * 160.0 + 20.0).toInt()

    fun chatWidthFraction(pixels: Float): Double {
        val fraction = ((pixels - 40.0) / 280.0).coerceIn(0.0, 1.0)
        // An integral profile width must still reach that pixel after the option is saved and reapplied.
        return if (fraction < 1.0 && chatWidth(fraction) < pixels.toInt()) Math.nextUp(fraction) else fraction
    }

    fun chatLineHeight(spacing: Float) = (9.0f * (spacing + 1.0f)).toInt()
    fun chatFade(age: Long): Float {
        val t = ((1.0f - age / 200.0f) * 10.0f).coerceIn(0.0f, 1.0f)
        return t * t
    }

    fun chatMaxWidth(width: Int, scale: Float) = ceil(width / scale).toInt()
    fun chatBottom(guiHeight: Int, scale: Float) = floor((guiHeight - 40) / scale).toInt()
    fun chatTextOffset(spacing: Float) = Math.round(8.0 * (spacing + 1.0) - 4.0 * spacing).toInt()
    fun chatTextOpacity(opacity: Float) = opacity * 0.9f + 0.1f
    fun chatScroll(scroll: Int, delta: Int, total: Int, perPage: Int) = (scroll + delta).coerceAtMost(total - perPage).coerceAtLeast(0)
    fun chatWheel(amount: Double, shift: Boolean) = (amount.coerceIn(-1.0, 1.0) * if (shift) 1.0 else 7.0).toInt()
    fun chatChannel(alpha: Float) = (alpha * 255.0f).toInt().coerceIn(0, 255)

    /** Chat screen input background (statement 66). */
    fun chatInputBackground(chatOnly: Boolean, textBackgroundOpacity: Float): Int =
        if (chatOnly) 0x80000000.toInt() else floor(textBackgroundOpacity * 255.0f).toInt() shl 24

    /** Message tags (statement 64a). */
    enum class ChatTag(val indicator: Int, val icon: String?, val tooltip: String) {
        SYSTEM(0xD0D0D0, null, "chat.tag.system"),
        SINGLE_PLAYER_SYSTEM(0xD0D0D0, null, "chat.tag.system_single_player"),
        NOT_SECURE(0xD0D0D0, null, "chat.tag.not_secure"),
        MODIFIED(0x606060, "icon/chat_modified", "chat.tag.modified"),
        ERROR(0xFF5555, null, "chat.tag.error"),
        ;

        val splitReduction get() = if (icon == null) 0 else 15
    }

    data class ScrollbarColors(val alpha: Int, val color: Int, val edge: Int)

    fun chatScrollbarColors(scroll: Int, visibleHeight: Int, totalLines: Int, chatBottom: Int, newMessages: Boolean): ScrollbarColors {
        val alpha = if (scroll * visibleHeight / totalLines > chatBottom) 170 else 96
        return ScrollbarColors(alpha, (alpha shl 24) or if (newMessages) 13382451 else 3355562, (alpha shl 24) or 13421772)
    }

    data class Scrollbar(val top: Int, val bottom: Int, val height: Int)

    fun chatScrollbar(chatBottom: Int, scroll: Int, visibleLines: Int, totalLines: Int, entryHeight: Int): Scrollbar {
        val visible = visibleLines * entryHeight
        val virtual = totalLines * entryHeight
        val bottom = chatBottom - scroll * visible / totalLines
        val height = visible * visible / virtual
        return Scrollbar(bottom - height, bottom, height)
    }

    // sleep, demo and saving

    /** Client-side sleep timer: ramps up over 100 ticks while sleeping; awake it goes on to 110 from any value above 0, then to 0 (constants table, sleep fill). */
    class SleepTimer {
        var value = 0
            private set

        fun tick(sleeping: Boolean) {
            value = when {
                sleeping -> minOf(value + 1, 100)
                value in 1 until 109 -> value + 1
                else -> 0
            }
        }

        /** The wake animation: the fill fades from full. */
        fun wake() {
            value = 100
        }

        fun reset() {
            value = 0
        }
    }

    fun sleepColor(timer: Float): Int {
        val amount = (timer / 100.0f).let { if (it > 1.0f) 1.0f - (timer - 100.0f) / 10.0f else it }
        return ((220.0f * amount).toInt() shl 24) or 0x101020
    }

    fun demoTicks(gameTime: Long) = 120500L - gameTime
    fun demoTime(ticks: Long, tickRate: Int): String {
        val total = ticks / tickRate
        val hours = total / 3600
        val minutes = (total / 60) % 60
        val seconds = total % 60
        return if (hours > 0) "%02d:%02d:%02d".format(hours, minutes, seconds) else "%02d:%02d".format(minutes, seconds)
    }

    class SavingIndicator {
        var previous = 0.0f
            private set
        var current = 0.0f
            private set

        fun tick(saving: Boolean) {
            previous = current
            current += 0.2f * ((if (saving) 1.0f else 0.0f) - current)
        }

        fun alpha(deltaTicks: Float): Int =
            (255.0f * (previous + (current - previous) * deltaTicks).coerceIn(0.0f, 1.0f)).toInt()

        /** Drawn with the option on while either value is above 0; a remote client ticks it with saving false (other/gaps-6 statement 50). */
        fun drawn(option: Boolean) = option && (current > 0.0f || previous > 0.0f)
    }

    // sound captions

    fun captionBrightness(ageMillis: Long, looping: Boolean, notificationTime: Float): Int {
        val full = if (looping) 500.0f else 0.0f
        val fraction = max(0.0f, (ageMillis - full) / ((3000.0f - full) * notificationTime))
        return floor(255.0f + fraction.coerceIn(0.0f, 1.0f) * (75.0f - 255.0f)).toInt()
    }

    fun captionLocationLifetime(notificationTime: Float): Long = (3000.0f * notificationTime).toLong()

    /** The arrow toward a caption's [location]: 0 when in view or straight to the side, 1 for `>` and -1 for `<`; right is [forward] × [up] (sound/engine 4.6). */
    fun captionArrow(forward: Vec3f, up: Vec3f, listener: Vec3d, location: Vec3d): Int {
        val dx = location.x - listener.x
        val dy = location.y - listener.y
        val dz = location.z - listener.z
        val length = sqrt(dx * dx + dy * dy + dz * dz).takeIf { it > 0.0 } ?: 1.0
        if ((forward.x * dx + forward.y * dy + forward.z * dz) / length > 0.5) return 0
        val right = Vec3f(forward.y * up.z - forward.z * up.y, forward.z * up.x - forward.x * up.z, forward.x * up.y - forward.y * up.x)
        return sign(right.x * dx + right.y * dy + right.z * dz).toInt()
    }

    // totem

    data class Totem(val x: Float, val y: Float, val z: Float, val scale: Float, val angle: Float)

    fun totem(tick: Int, partial: Float, storedX: Float, storedY: Float, aspect: Float): Totem {
        val p = (tick + partial) / 40.0f
        val s = p * p
        val c = p * s
        val g = 10.25f * c * s - 24.95f * s * s + 25.5f * c - 13.8f * s + 4.0f * p
        val angle = g * PI.toFloat()
        val sine = abs(sin(2.0f * angle))
        return Totem(storedX * 0.3f * aspect * sine, storedY * 0.3f * sine, -10.0f + 9.0f * sin(angle), 0.8f, angle)
    }

    // locator bar

    fun fastAtan2(y0: Double, x0: Double): Double {
        var y = y0
        var x = x0
        val s = x * x + y * y
        if (s.isNaN()) return Double.NaN
        val negativeY = y < 0.0
        val negativeX = x < 0.0
        if (negativeY) y = -y
        if (negativeX) x = -x
        val swapped = y > x
        if (swapped) {
            val temp = x
            x = y
            y = temp
        }
        val bits = java.lang.Double.doubleToRawLongBits(s)
        var r = java.lang.Double.longBitsToDouble(6910469410427058090L - (bits shr 1))
        r *= 1.5 - 0.5 * s * r * r
        y *= r
        x *= r
        val i = Math.rint(y * 256.0)
        val phi = asin(i / 256.0)
        val delta = y * cos(phi) - x * (i / 256.0)
        var theta = phi + delta + delta * delta * delta / 6.0
        if (swapped) theta = PI / 2.0 - theta
        if (negativeX) theta = PI - theta
        if (negativeY) theta = -theta
        return theta
    }

    private const val DEGREES = (180.0 / PI).toFloat()

    /** Waypoint angle in degrees for d = camera position minus target (statement 40b). */
    fun waypointAngle(dx: Double, dz: Double): Float = fastAtan2(dx, -dz).toFloat() * DEGREES

    fun azimuthAngle(radians: Float): Float = radians * DEGREES

    fun yawAngle(waypointAngle: Float, cameraYaw: Float): Float = VanillaMath.wrapDegrees(waypointAngle - cameraYaw)

    /** The locator dot is drawn unless the angle is at most -60 or above 60; NaN passes (statement 40). */
    fun locatorVisible(angle: Float) = !(angle <= -60.0f || angle > 60.0f)

    fun locatorDotX(guiWidth: Int, angle: Float): Int {
        val centre = ceilDiv(guiWidth - 9, 2)
        val offset = angle * 173.0f / 120.0f
        return centre + if (offset.isNaN()) 0 else floor(offset).toInt()
    }

    enum class PitchDirection { NONE, UP, DOWN }

    /** Pitch direction of a projected position waypoint (statement 40b). */
    fun pitchDirection(y: Double, z: Double): PitchDirection {
        val behind = z > 1.0
        val v = if (behind) -y else y
        return when {
            v < -1.0 -> PitchDirection.DOWN
            v > 1.0 -> PitchDirection.UP
            behind && y > 0.0 -> PitchDirection.UP
            behind && y < 0.0 -> PitchDirection.DOWN
            else -> PitchDirection.NONE
        }
    }

    /** Pitch direction of a chunk or azimuth waypoint from the camera pitch and vertical field of view in degrees. */
    fun horizonDirection(pitch: Float, fov: Float): PitchDirection {
        val horizon = when {
            pitch <= -90.0f -> Double.NEGATIVE_INFINITY
            pitch >= 90.0f -> Double.POSITIVE_INFINITY
            else -> kotlin.math.tan(Math.toRadians(pitch.toDouble())) / kotlin.math.tan(Math.toRadians(fov / 2.0))
        }
        return when {
            horizon < -1.0 -> PitchDirection.DOWN
            horizon > 1.0 -> PitchDirection.UP
            else -> PitchDirection.NONE
        }
    }

    fun waypointDistance(dx: Double, dy: Double, dz: Double): Float = sqrt(dx * dx + dy * dy + dz * dz).toFloat()

    fun positionDistance(block: Vec3i, feet: Vec3d): Float = waypointDistance(feet.x - (block.x + 0.5), feet.y - (block.y + 0.5), feet.z - (block.z + 0.5))

    /** Distance to a chunk waypoint: the y of its target is the camera entity's floored feet y plus 0.5 (world/waypoints statement 10). */
    fun chunkDistance(chunkX: Int, chunkZ: Int, feet: Vec3d): Float = waypointDistance(feet.x - (chunkX * 16 + 8.5), feet.y - (floor(feet.y) + 0.5), feet.z - (chunkZ * 16 + 8.5))

    /**
     * Yaw and pitch target of a position waypoint (world/waypoints statement 9): the eye of its entity, interpolated from [previous] to [current]
     * feet by [partial] plus [eyeHeight], when the entity's floored block is within Manhattan distance 3 of [block]; else the block centre.
     */
    fun positionTarget(block: Vec3i, current: Vec3d?, previous: Vec3d?, partial: Float, eyeHeight: Float): Vec3d {
        if (current == null || previous == null || abs(floor(current.x).toInt() - block.x) + abs(floor(current.y).toInt() - block.y) + abs(floor(current.z).toInt() - block.z) > 3) {
            return Vec3d(block.x + 0.5, block.y + 0.5, block.z + 0.5)
        }
        val delta = partial.toDouble()
        return Vec3d(previous.x + delta * (current.x - previous.x), previous.y + delta * (current.y - previous.y) + eyeHeight, previous.z + delta * (current.z - previous.z))
    }

    const val WAYPOINT_NEAR = 0.05f

    /**
     * Normalized device y and z of a camera-relative point under the reversed-Z [0, 1] perspective of rendering/camera rule 26,
     * with only the camera's yaw and pitch rotation (world/waypoints statement 11).
     */
    fun projectWaypoint(dx: Float, dy: Float, dz: Float, yaw: Float, pitch: Float, fov: Float, far: Float): Pair<Float, Float> {
        val yawSin = sin(Math.toRadians(yaw.toDouble())).toFloat()
        val yawCos = cos(Math.toRadians(yaw.toDouble())).toFloat()
        val pitchSin = sin(Math.toRadians(pitch.toDouble())).toFloat()
        val pitchCos = cos(Math.toRadians(pitch.toDouble())).toFloat()
        val depth = -yawSin * pitchCos * dx - pitchSin * dy + yawCos * pitchCos * dz
        val up = -yawSin * pitchSin * dx + pitchCos * dy + yawCos * pitchSin * dz
        val y = up / kotlin.math.tan(Math.toRadians(fov / 2.0)).toFloat() / depth
        val z = WAYPOINT_NEAR / (far - WAYPOINT_NEAR) * (far / depth - 1.0f)
        return Pair(y, z)
    }

    fun waypointHash(identity: Any): Int = when (identity) {
        is UUID -> uuidHash(identity)
        else -> nameHash(identity.toString())
    }

    fun fallbackColor(hash: Int): Int {
        var red = hash ushr 16 and 0xFF
        var green = hash ushr 8 and 0xFF
        var blue = hash and 0xFF
        val max = max(red, max(green, blue))
        val min = min(red, min(green, blue))
        val saturation = if (max == 0) 0.0f else (max - min).toFloat() / max
        if (saturation == 0.0f) {
            val grey = (0.9f * 255.0f).roundToInt()
            return (255 shl 24) or (grey shl 16) or (grey shl 8) or grey
        }
        val rc = (max - red).toFloat() / (max - min)
        val gc = (max - green).toFloat() / (max - min)
        val bc = (max - blue).toFloat() / (max - min)
        var hue = when (max) {
            red -> bc - gc
            green -> 2.0f + rc - bc
            else -> 4.0f + gc - rc
        }
        hue /= 6.0f
        if (hue < 0) hue += 1.0f
        val k = (hue - floor(hue)) * 6.0f
        val f = k - floor(k)
        val p = 0.9f * (1.0f - saturation)
        val q = 0.9f * (1.0f - saturation * f)
        val t = 0.9f * (1.0f - saturation * (1.0f - f))
        val (r, g, b) = when (floor(k).toInt()) {
            0 -> Triple(0.9f, t, p)
            1 -> Triple(q, 0.9f, p)
            2 -> Triple(p, 0.9f, t)
            3 -> Triple(p, q, 0.9f)
            4 -> Triple(t, p, 0.9f)
            else -> Triple(0.9f, p, q)
        }
        val rr = (r * 255.0f).roundToInt()
        val gg = (g * 255.0f).roundToInt()
        val bb = (b * 255.0f).roundToInt()
        return (255 shl 24) or (rr shl 16) or (gg shl 8) or bb
    }

    fun nameHash(name: String): Int {
        var hash = 0
        for (char in name) hash = 31 * hash + char.code
        return hash
    }

    fun uuidHash(uuid: UUID): Int {
        val value = uuid.mostSignificantBits xor uuid.leastSignificantBits
        return ((value ushr 32) xor value).toInt()
    }

    fun stringHash(name: String): Int = nameHash(name)

    data class Style(val near: Float, val far: Float, val sprites: List<String>)

    val MISSING_STYLE = Style(0.0f, 1.0f, listOf("missingno"))

    fun style(id: String): Style = when (id) {
        "minecraft:default" -> DEFAULT_STYLE
        "minecraft:bowtie" -> BOWTIE_STYLE
        else -> MISSING_STYLE
    }

    /** A `waypoint_style` resource file, or null when it fails validation (world/waypoints statement 12). */
    fun parseStyle(json: Map<String, Any?>): Style? {
        val near = styleDistance(json["near_distance"], 128) ?: return null
        val far = styleDistance(json["far_distance"], 332) ?: return null
        if (near < 1 || near >= far) return null
        val sprites = json["sprites"] as? List<*> ?: return null
        if (sprites.isEmpty()) return null
        return Style(near.toFloat(), far.toFloat(), sprites.map { styleSpriteId(it) ?: return null })
    }

    private fun styleDistance(value: Any?, default: Int): Int? = when (value) {
        null -> default
        is Int, is Long, is Short, is Byte, is java.math.BigInteger -> (value as Number).toLong().takeIf { it in 0..60000000 }?.toInt()
        else -> null
    }

    private fun styleSpriteId(value: Any?): String? {
        val id = (value as? String)?.let { runCatching { ResourceLocation.of(it).validate() }.getOrNull() } ?: return null
        return if (id.namespace == Namespaces.MINECRAFT) id.path else id.toString()
    }

    /** The GUI sprite id of a style sprite: the path gets `hud/locator_bar_dot/` prefixed. */
    fun dotSprite(sprite: String): String {
        val split = sprite.indexOf(':')
        return if (split < 0) "hud/locator_bar_dot/$sprite" else sprite.substring(0, split + 1) + "hud/locator_bar_dot/" + sprite.substring(split + 1)
    }

    val DEFAULT_STYLE = Style(128.0f, 332.0f, listOf("default_0", "default_1", "default_2", "default_3"))
    val BOWTIE_STYLE = Style(64.0f, 332.0f, listOf("bowtie", "default_0", "default_1", "default_2", "default_3"))

    fun styleSprite(style: Style, distance: Float): String {
        val sprites = style.sprites
        if (distance < style.near) return sprites.first()
        if (distance >= style.far) return sprites.last()
        if (sprites.size == 1) return sprites.first()
        if (sprites.size == 3) return sprites[1]
        val index = 1 + floor((distance - style.near) / (style.far - style.near) * (sprites.size - 2)).toInt()
        return sprites[index]
    }

    // tab list

    fun tabPingSprite(ping: Int): String = when {
        ping < 0 -> "ping_unknown"
        ping < 150 -> "ping_5"
        ping < 300 -> "ping_4"
        ping < 600 -> "ping_3"
        ping < 1000 -> "ping_2"
        else -> "ping_1"
    }

    /** Per-player heart state of the tab list (statement 56). */
    class TabHearts(score: Int, tick: Long) {
        var last = score
            private set
        var displayed = score
            private set
        private var changed = tick
        private var blinkUntil = 0L

        fun update(score: Int, tick: Long) {
            if (score != last) {
                blinkUntil = tick + if (score < last) 20 else 10
                last = score
                changed = tick
            }
            if (tick - changed > 20) displayed = score
        }

        fun blinking(tick: Long) = blinkUntil > tick && (blinkUntil - tick) % 6 >= 3
    }

    fun tabHeartWidth(areaWidth: Int, toDraw: Int): Int = floor(min((areaWidth - 4).toFloat() / toDraw, 9.0f)).toInt()

    fun tabHeartColor(score: Int): Int {
        val p = (score / 20.0f).coerceIn(0.0f, 1.0f)
        return (0xFF shl 24) or (((1.0f - p) * 255.0f).toInt() shl 16) or ((p * 255.0f).toInt() shl 8)
    }

    fun tabHalfScore(score: Int): String = (score.toFloat() / 2.0f).toString()

    /** On a local server the held player list stays closed while at most one player is listed and no list objective is set. */
    fun tabListHidden(local: Boolean, listed: Int, objective: Boolean) = local && listed <= 1 && !objective

    data class TabColumns(val columns: Int, val rows: Int)

    fun tabColumns(players: Int): TabColumns {
        var columns = 1
        var rows = players
        while (rows > 20) {
            columns++
            rows = ceilDiv(players, columns)
        }
        return TabColumns(columns, rows)
    }

    fun tabSlotWidth(columns: Int, heads: Int, maxNameWidth: Float, scoreWidth: Float, guiWidth: Int): Float =
        min(columns * (heads + maxNameWidth + scoreWidth + 13.0f), guiWidth - 50.0f) / columns

    // scoreboard

    fun scoreboardWidth(objectiveWidth: Float, entryWidths: List<Pair<Float, Float>>, spacer: Float): Float {
        var width = objectiveWidth
        for ((owner, score) in entryWidths) {
            width = max(width, owner + if (score > 0) spacer + score else 0.0f)
        }
        return width
    }

    val SIDEBAR_FORMAT = StyledFormat(mapOf("color" to "red"))
    val TAB_LIST_FORMAT = StyledFormat(mapOf("color" to "yellow"))

    /** Statement 49: owners not starting with `#`, by value descending then owner case-insensitively, at most 15. */
    fun <T> sidebarEntries(scores: Collection<Pair<String, T>>, value: (T) -> Int) = scores
        .filterNot { it.first.startsWith("#") }
        .sortedWith(compareByDescending<Pair<String, T>> { value(it.second) }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.first })
        .take(15)

    /** Statements 49 and 56: the score's own number format, else the objective's, else [default]. */
    fun scoreText(value: Int, own: NumberFormat?, objective: NumberFormat?, default: NumberFormat) = (own ?: objective ?: default).format(value)

    /** Statement 49: the score entry's display name, else the owner, decorated by the owner's team. */
    fun ownerText(owner: String, display: ChatComponent?, team: TeamFormatting?): ChatComponent {
        val name = display ?: ChatComponent.of(owner)
        return team?.decorate(name) ?: name
    }

    fun sidebarBottom(guiHeight: Int, count: Int) = guiHeight / 2 + count * 9 / 3
    fun sidebarHeaderTop(guiHeight: Int, count: Int) = sidebarBottom(guiHeight, count) - count * 9
    fun sidebarLeft(guiWidth: Int, width: Float) = guiWidth - width.toInt() - 3

    // debug overlay

    enum class DebugSide { LEFT, RIGHT }

    const val DEBUG_GROUP_BODY = 0x90505050.toInt()
    const val DEBUG_GROUP_TITLE = 0x90303030.toInt()
    const val DEBUG_LINE_COLOR = 0xFFE0E0E0.toInt()
    const val DEBUG_FACT_VALUE_COLOR = 0xFFD0D0D0.toInt()

    /** Group width of statement 77; widths are measured text widths, title is null for an untitled group. */
    fun debugGroupWidth(lines: List<Int>, title: Int?, factNames: List<Int>, factValues: List<Int>, custom: List<Int> = emptyList()): Int {
        val names = factNames.maxOrNull() ?: 0
        return maxOf(lines.maxOrNull() ?: 0, title?.plus(3) ?: 0, factValues.maxOfOrNull { names + 5 + it } ?: 0, custom.maxOrNull() ?: 0)
    }

    fun debugGroupHeight(lines: Int, facts: Int, titled: Boolean, custom: Int = 0) = 9 * (lines + facts) + (if (titled) 9 else 0) + custom

    /** x of a fact name right-aligned to the widest name, and x of every fact value (statement 77). */
    fun debugFactNameX(x: Int, widest: Int, name: Int) = x + widest - name
    fun debugFactValueX(x: Int, widest: Int) = x + widest + 5

    fun debugGroupX(side: DebugSide, debugWidth: Int, width: Int) = if (side == DebugSide.LEFT) 3 else debugWidth - 3 - width

    /** Accent bar (x0, y0, x1, y1) at the outer edge (statement 77). */
    fun debugAccent(side: DebugSide, debugWidth: Int, top: Int, height: Int): IntArray =
        if (side == DebugSide.LEFT) intArrayOf(0, top - 1, 1, top + height + 1) else intArrayOf(debugWidth - 1, top - 1, debugWidth, top + height + 1)

    /** Column placement of statement 76 and spec ui/debug-overlay 3.5 for groups after the priority groups; [previousLeft] and [previousRight] index the groups the previous frame put in each column; null when neither column has room. */
    fun debugColumns(heights: List<Int>, preferences: List<DebugSide?>, previousLeft: List<Int>, previousRight: List<Int>, debugHeight: Int, leftStart: Int = 2, rightStart: Int = 2): List<DebugSide?> {
        val sides = arrayOfNulls<DebugSide>(heights.size)
        for ((index, side) in debugPlacement(heights, preferences, previousLeft, previousRight, debugHeight, leftStart, rightStart)) sides[index] = side
        return sides.toList()
    }

    /** The groups of [debugColumns] in the order they are placed, which is their top to bottom order in each column. */
    fun debugPlacement(heights: List<Int>, preferences: List<DebugSide?>, previousLeft: List<Int>, previousRight: List<Int>, debugHeight: Int, leftStart: Int = 2, rightStart: Int = 2): List<Pair<Int, DebugSide>> {
        val placed = mutableListOf<Pair<Int, DebugSide>>()
        val sides = arrayOfNulls<DebugSide>(heights.size)
        var left = leftStart
        var right = rightStart
        fun add(index: Int, side: DebugSide) {
            sides[index] = side
            placed += index to side
            if (side == DebugSide.LEFT) left += heights[index] + 9 else right += heights[index] + 9
        }
        fun room(side: DebugSide) = (if (side == DebugSide.LEFT) left else right) < debugHeight
        for ((side, previous) in listOf(DebugSide.LEFT to previousLeft, DebugSide.RIGHT to previousRight)) for (index in previous) if (index in heights.indices && sides[index] == null && room(side)) add(index, side)
        for (index in heights.indices) {
            val preference = preferences[index] ?: continue
            if (sides[index] == null && room(preference)) add(index, preference)
        }
        for (index in heights.indices) {
            if (sides[index] != null) continue
            if (left < right && room(DebugSide.LEFT)) add(index, DebugSide.LEFT) else if (room(DebugSide.RIGHT)) add(index, DebugSide.RIGHT)
        }
        return placed
    }

    /** Help lines of the debug overlay; [keys] name the profiler, fps, network, lightmap, environment attributes and debug options keys. */
    fun debugHelpLines(
        modifier: String?,
        toggles: ChartToggles,
        integratedServer: Boolean,
        localServer: Boolean,
        lightmap: Boolean,
        keys: List<String> = DEBUG_HELP_KEYS,
        environmentAttributes: Boolean = true,
    ): List<String> {
        fun key(index: Int) = "[" + (modifier?.let { "$it+" } ?: "") + keys[index] + "]"
        fun item(index: Int, name: String, visible: Boolean) = "${key(index)} $name ${if (visible) "visible" else "hidden"}"
        return buildList {
            add("Debug charts: " + item(0, "Profiler", toggles.profiler) + "; " + item(1, if (integratedServer) "fps + tps" else "fps", toggles.fps) + ";")
            add(item(2, if (localServer) "Ping" else "Bandwidth + Ping", toggles.network) + "; " + item(3, "Lightmap", lightmap))
            if (environmentAttributes) add(key(4) + " Environment attributes")
            add("To edit: press " + key(5))
        }
    }

    val DEBUG_HELP_KEYS = listOf("1", "2", "3", "4", "5", "F6")

    /** The debug scale of statement 74 and spec ui/debug-overlay Behavior 2, or 0 when the normal GUI size is used. */
    fun debugScale(framebufferWidth: Int, framebufferHeight: Int, option: Int, normal: Int, forcedUnicode: Boolean = false): Int {
        val scale = when {
            option < 0 -> return 0
            option == 0 -> scale(framebufferWidth, framebufferHeight, forcedUnicode = forcedUnicode).scale / 2
            else -> scale(framebufferWidth, framebufferHeight, option, forcedUnicode = forcedUnicode).scale
        }
        return if (scale in 1 until normal) scale else 0
    }

    enum class Chart { PROFILER, FPS, NETWORK }

    /** Chart toggles of statement 78a. */
    class ChartToggles {
        var profiler = false
            private set
        var fps = false
            private set
        var network = false
            private set

        /** Returns whether the toggle ended up on, which turns the overlay-shown flag on. */
        fun press(chart: Chart, overlayShown: Boolean): Boolean {
            val on = !overlayShown || !when (chart) {
                Chart.PROFILER -> profiler
                Chart.FPS -> fps
                Chart.NETWORK -> network
            }
            when (chart) {
                Chart.PROFILER -> profiler = on
                Chart.FPS -> fps = on
                Chart.NETWORK -> network = on
            }
            if (on && chart == Chart.FPS) network = false
            if (on && chart == Chart.NETWORK) fps = false
            return on
        }
    }

    const val CHART_HEIGHT = 60
    fun chartWidth(debugWidth: Int) = min(242, debugWidth / 2)
    fun chartWindow(samples: Int, width: Int) = maxOf(0, minOf(samples, 240) - maxOf(0, 240 - (width - 2)))

    fun fpsSampleHeight(millis: Double): Int = Math.round(millis * 60.0 / 33.333333333333336).toInt()
    fun tpsSampleHeight(millis: Double, millisecondsPerTick: Double): Int = Math.round(millis * 60.0 / millisecondsPerTick).toInt()
    fun pingSampleHeight(millis: Double): Int = Math.round(millis * 60.0 / 500.0).toInt()

    fun debugBarSampleHeight(millis: Float, scale: Float): Int = (millis * 60.0f / scale).roundToInt()

    fun fpsSampleColor(millis: Float): Int = colorAt(
        millis,
        0.0f, 0xFF00FF00.toInt(),
        28.0f, 0xFFFFFF00.toInt(),
        56.0f, 0xFFFF0000.toInt(),
    )

    fun tpsSampleColor(millis: Float, millisecondsPerTick: Float): Int = colorAt(
        millis,
        millisecondsPerTick, 0xFF00FF00.toInt(),
        millisecondsPerTick * 1.125f, 0xFFFFFF00.toInt(),
        millisecondsPerTick * 1.25f, 0xFFFF0000.toInt(),
    )

    fun pingSampleColor(millis: Float): Int = colorAt(
        millis,
        0.0f, 0xFF00FF00.toInt(),
        250.0f, 0xFFFFFF00.toInt(),
        500.0f, 0xFFFF0000.toInt(),
    )

    fun bandwidthSampleHeight(bytesPerTick: Long): Int = bandwidthRateHeight(bytesPerTick * 20.0)

    fun bandwidthRateHeight(bytesPerSecond: Double): Int = Math.round(ln(bytesPerSecond + 1.0) * 60.0 / ln(1048576.0)).toInt()

    fun bandwidthSampleColor(bytesPerTick: Long): Int {
        val bytesPerSecond = (bytesPerTick * 20).toFloat()
        return colorAtMagnitude(
            bytesPerSecond,
            0.0f, 0xFF00FFFF.toInt(),
            8192.0f, 0xFFA0A0FF.toInt(),
            10485760.0f, 0xFFFF0000.toInt(),
        )
    }

    fun bandwidthLabel(bytesPerSecond: Double): String = when {
        bytesPerSecond >= 1048576.0 -> String.format(java.util.Locale.ROOT, "%.1f MiB/s", bytesPerSecond / 1048576.0)
        bytesPerSecond >= 1024.0 -> String.format(java.util.Locale.ROOT, "%.1f KiB/s", bytesPerSecond / 1024.0)
        else -> "${bytesPerSecond.toLong()} B/s"
    }

    const val PROFILER_SEPARATOR = '\u001e'
    private val PERCENT = java.text.DecimalFormat("##0.00", java.text.DecimalFormatSymbols(java.util.Locale.ROOT))

    data class ProfilerChild(val name: String, val local: Double, val global: Double)
    data class ProfilerNode(val header: Double, val children: List<ProfilerChild>)

    /** Children of [path] in a recorded profile, `unspecified` included, in pie order (statement 79f). */
    fun profilerNode(times: Map<String, Long>, path: String): ProfilerNode {
        val prefix = path + PROFILER_SEPARATOR
        val recorded = times.filterKeys { it.startsWith(prefix) && it.indexOf(PROFILER_SEPARATOR, prefix.length) < 0 }.map { it.key.substring(prefix.length) to it.value }
        val sum = recorded.sumOf { it.second }
        val total = max(sum, times[path] ?: 0L)
        val global = max(times["root"] ?: 0L, total)
        val children = recorded.mapTo(mutableListOf()) { (name, time) -> ProfilerChild(name, time * 100.0 / total, time * 100.0 / global) }
        if (total.toFloat() > sum.toFloat()) {
            val difference = (total.toFloat() - sum.toFloat()).toDouble()
            children += ProfilerChild(UNSPECIFIED, difference * 100.0 / total, difference * 100.0 / global)
        }
        children.sortWith(compareByDescending<ProfilerChild> { it.local }.thenByDescending { it.name })
        return ProfilerNode(total * 100.0 / global, children)
    }

    /** The current path after pressing [digit] (statement 79f). */
    fun profilerNavigate(path: String, digit: Int, children: List<ProfilerChild>): String {
        if (digit == 0) return path.lastIndexOf(PROFILER_SEPARATOR).let { if (it < 0) path else path.substring(0, it) }
        val child = children.getOrNull(digit - 1) ?: return path
        if (child.name == UNSPECIFIED) return path
        return path + PROFILER_SEPARATOR + child.name
    }

    const val UNSPECIFIED = "unspecified"

    fun profilerPercent(value: Double) = PERCENT.format(value) + "%"

    fun profilerPrefix(index: Int, name: String) = if (name == UNSPECIFIED) "[?] " else "[${index + 1}] "

    data class ProfilerLayout(val childTop: Int, val centreX: Int, val centreY: Int, val left: Int, val right: Int, val nameTop: Int, val panelTop: Int, val panelBottom: Int)

    /** Pie layout of statement 79a for debug size [width] by [height], bottom offset [offset], [children] child lines and [nameLines] current-name lines. */
    fun profilerLayout(width: Int, height: Int, offset: Int, children: Int, nameLines: Int): ProfilerLayout {
        val bottom = height - offset - 5
        val childTop = bottom - 9 * children
        val centreX = width - 140
        val centreY = childTop - 67
        val nameTop = centreY - 62 - 9 * (nameLines - 1)
        return ProfilerLayout(childTop, centreX, centreY, centreX - 130, centreX + 130, nameTop, nameTop - 5, bottom + 5)
    }

    /** Pie bottom offset (statement 79a). */
    fun profilerOffset(fpsCharts: Boolean, networkCharts: Boolean) = if (fpsCharts || networkCharts) 69 else 10

    /** Points of a slice from cumulative percentage [start] spanning [percent], relative to the pie centre (statement 79b). */
    fun profilerSlice(start: Double, percent: Double): List<Pair<Double, Double>> {
        val steps = floor(percent / 4.0).toInt() + 1
        return (0..steps).map {
            val angle = (start + percent * it / steps) * 2.0 * PI / 100.0
            Pair(sin(angle) * 105.0, cos(angle) * 52.5)
        }
    }

    /** Demangled current-name lines (statement 79c); [width] measures text. */
    fun profilerNameLines(path: String, maxWidth: Int, width: (String) -> Int): List<String> {
        val tokens = path.replace(PROFILER_SEPARATOR, '.').split('.')
        val lines = mutableListOf<String>()
        var line = ""
        for ((index, token) in tokens.withIndex()) {
            val part = if (index == 0) token else ".$token"
            val limit = if (lines.isEmpty()) maxWidth else maxWidth - 10
            if (line.isNotEmpty() && width(line + part) > limit) {
                lines += line
                line = part
            } else {
                line += part
            }
        }
        lines += line
        return lines
    }

    fun profilerColor(name: String): Int {
        val hash = nameHash(name)
        val bits = hash and 0xAAAAAA
        return 0xFF444444.toInt() or bits
    }

    /** A pie edge segment gets its darker skirt only when its midpoint lies in the lower half (y at least 0). */
    fun profilerSkirt(y0: Double, y1: Double) = (y0 + y1) / 2.0 >= 0.0

    fun profilerSkirtColor(color: Int): Int {
        val red = (color ushr 16 and 0xFF) * 128 / 255
        val green = (color ushr 8 and 0xFF) * 128 / 255
        val blue = (color and 0xFF) * 128 / 255
        return (255 shl 24) or (red shl 16) or (green shl 8) or blue
    }

    private fun colorAt(value: Float, start: Float, startColor: Int, mid: Float, midColor: Int, end: Float, endColor: Int): Int {
        return when {
            value <= start -> lerp(startColor, startColor, 0.0f)
            value < mid -> lerp(startColor, midColor, (value - start) / (mid - start))
            value < end -> lerp(midColor, endColor, (value - mid) / (end - mid))
            else -> endColor
        }
    }

    private fun colorAtMagnitude(value: Float, start: Float, startColor: Int, mid: Float, midColor: Int, end: Float, endColor: Int): Int {
        if (value <= start) return startColor
        val (from, to, fraction) = when {
            value < mid -> Triple(startColor, midColor, (value - start) / (mid - start))
            value < end -> Triple(midColor, endColor, (value - mid) / (end - mid))
            else -> return endColor
        }
        return lerp(from, to, fraction)
    }

    private fun lerp(from: Int, to: Int, fraction: Float): Int {
        var result = 0xFF shl 24
        for (shift in intArrayOf(16, 8, 0)) {
            val start = from ushr shift and 0xFF
            result = result or ((start + floor(fraction * ((to ushr shift and 0xFF) - start)).toInt()) shl shift)
        }
        return result
    }

    private fun channel(value: Float) = (value.coerceIn(0.0f, 1.0f) * 255.0f).toInt()
    private fun gray(value: Int) = (255 shl 24) or (value shl 16) or (value shl 8) or value
}
