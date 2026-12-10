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
    fun offhandPlateX(guiWidth: Int, left: Boolean) = if (left) guiWidth / 2 - 120 else guiWidth / 2 + 91
    fun offhandItemX(guiWidth: Int, left: Boolean) = if (left) guiWidth / 2 - 117 else guiWidth / 2 + 101
    fun offhandY(guiHeight: Int) = guiHeight - 23
    fun offhandItemY(guiHeight: Int) = guiHeight - 19

    fun hotbarAttackBackgroundX(guiWidth: Int, leftHanded: Boolean) = if (leftHanded) guiWidth / 2 - 113 else guiWidth / 2 + 97
    fun hotbarAttackBackgroundY(guiHeight: Int) = guiHeight - 20

    fun textBackdrop(textColor: Int, backgroundOpacity: Float, chatOnly: Boolean): Int {
        if (chatOnly) return 0
        val alpha = (backgroundOpacity * 255.0f).toInt()
        val textAlpha = textColor ushr 24 and 0xFF
        return ((alpha * textAlpha / 255) shl 24)
    }

    // world-space overlays

    fun waterColor(brightness: Float): Int = ((25 shl 24) or (channel(brightness) shl 16) or (channel(brightness) shl 8) or channel(brightness))

    fun waterU(yaw: Float) = -yaw / 64.0f
    fun waterV(pitch: Float) = pitch / 64.0f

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
        if (warningDistance <= 0.0 || distance >= warningDistance) return 0.0f
        return (1.0 - distance / warningDistance).coerceIn(0.0, 1.0).toFloat()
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
        if (hurtTime < 0) return 0.0f
        val h = hurtTime.toFloat() / hurtDuration
        val s = sin(h * h * h * h * PI.toFloat())
        return -s * 14.0f * strength
    }

    fun deathTiltZ(deathTicks: Int): Float = 40.0f - 8000.0f / (min(deathTicks, 20) + 200)

    // water/fire constants
    val FIRE_TINT = 0xE5FFFFFF.toInt()
    const val BLOCK_OVERLAY_TINT = 0xFF191919.toInt()

    // health

    data class HealthMetrics(val rows: Int, val rowHeight: Int, val left: Int, val right: Int, val base: Int)

    fun healthMetrics(guiWidth: Int, guiHeight: Int, maximum: Int, absorption: Int): HealthMetrics {
        val rows = ceilDiv(maximum + absorption, 20)
        return HealthMetrics(rows, max(10 - (rows - 2), 3), guiWidth / 2 - 91, guiWidth / 2 + 91, guiHeight - 39)
    }

    fun healthContainers(maximum: Int) = ceilDiv(maximum, 2)
    fun absorptionContainers(absorption: Int) = ceilDiv(absorption, 2)

    fun blink(deadline: Long, tickCount: Long): Boolean =
        deadline > tickCount && ((deadline - tickCount) / 3) % 2 == 1L

    fun regenerationOffset(hasRegeneration: Boolean, tickCount: Int, maximum: Int): Int =
        if (hasRegeneration) tickCount % ceilDiv(maximum + 5, 1) else -1

    fun lowHealthJitter(random: java.util.Random, healthPlusAbsorption: Int): Int =
        if (healthPlusAbsorption <= 4) random.nextInt(2) else 0

    fun healthSeed(guiTick: Long) = guiTick * 312871L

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

    fun experienceProgressWidth(progress: Float) = (progress * 183).toInt()
    fun barProgressWidth(progress: Float) = if (progress <= 0.0f) 0 else floor(progress * 181).toInt() + 1
    fun contextualBarX(guiWidth: Int) = (guiWidth - 182) / 2
    fun contextualBarY(guiHeight: Int) = guiHeight - 29

    // effects

    fun effectX(guiWidth: Int, count: Int, harmful: Boolean, y: Int): Pair<Int, Int> {
        return Pair(guiWidth - 25 * count, if (harmful) y + 26 else y)
    }

    fun effectIconAlpha(remaining: Int): Float {
        val used = 10 - remaining / 20
        val first = (remaining / 10 / 5.0f * 0.5f).coerceIn(0.0f, 0.5f)
        val second = cos(remaining * PI.toFloat() / 5.0f) * (used / 10.0f * 0.25f).coerceIn(0.0f, 0.25f)
        return (first + second).coerceIn(0.0f, 1.0f)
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

    fun actionBarAlpha(timer: Float, partial: Float): Int {
        if (timer <= 0.0f) return 0
        return ((timer - partial) * 255.0f / 20.0f).toInt().coerceIn(0, 255)
    }

    fun selectedNameAlpha(timer: Int): Int = (timer * 256 / 10).coerceAtMost(255)
    fun selectedNameTimer(notificationTime: Float) = (40.0f * notificationTime).toInt()

    // chat

    fun chatWidth(percent: Float) = floor(percent * 280.0f + 40.0f).toInt()
    fun chatHeight(percent: Float) = floor(percent * 160.0f + 20.0f).toInt()
    fun chatLineHeight(spacing: Float) = (9.0f * (spacing + 1.0f)).toInt()
    fun chatFade(age: Long): Float {
        val t = ((1.0f - age / 200.0f) * 10.0f).coerceIn(0.0f, 1.0f)
        return t * t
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

    fun sleepColor(timer: Float): Int {
        val amount = if (timer > 1.0f) 1.0f - (timer - 100.0f) / 10.0f else timer / 100.0f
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
    }

    // sound captions

    fun captionBrightness(ageMillis: Long, looping: Boolean, notificationTime: Float): Int {
        val full = if (looping) 500.0f else 0.0f
        val fraction = max(0.0f, (ageMillis - full) / ((3000.0f - full) * notificationTime))
        return floor(255.0f + fraction.coerceIn(0.0f, 1.0f) * (75.0f - 255.0f)).toInt()
    }

    fun captionLocationLifetime(notificationTime: Float): Long = (3000.0f * notificationTime).toLong()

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

    fun wrapDegrees(value: Float): Float {
        var result = value % 360.0f
        if (result >= 180.0f) result -= 360.0f
        if (result < -180.0f) result += 360.0f
        return result
    }

    fun locatorDotX(guiWidth: Int, angle: Float): Int {
        val centre = ceilDiv(guiWidth - 9, 2)
        return centre + floor(angle * 173.0f / 120.0f).toInt()
    }

    fun fastAtan2(y0: Float, x0: Float): Float {
        var y = y0
        var x = x0
        val s = x * x + y * y
        if (s.isNaN()) return Float.NaN
        val signY = y.sign
        val signX = x.sign
        y = abs(y)
        x = abs(x)
        val swapped = y > x
        if (swapped) {
            val temp = x
            x = y
            y = temp
        }
        val bits = java.lang.Double.doubleToRawLongBits(s.toDouble())
        val g = java.lang.Double.longBitsToDouble(6910469410427058090L - (bits shr 1))
        val r = g * (1.5 - 0.5 * s * g * g)
        val scaledY = (y * r).toFloat()
        val scaledX = (x * r).toFloat()
        val i = Math.rint((scaledY * 256.0f).toDouble()).toFloat()
        val phi = asin((i / 256.0f).toDouble()).toFloat()
        val fraction = i / 256.0f
        val delta = scaledY * cos(phi.toDouble()).toFloat() - scaledX * fraction
        var theta = phi + delta + delta * delta * delta / 6.0f
        if (swapped) theta = (PI / 2).toFloat() - theta
        if (signX < 0) theta = PI.toFloat() - theta
        if (signY < 0) theta = -theta
        return theta
    }

    fun waypointAngle(x: Float, z: Float): Float =
        (fastAtan2(x, -z) * (180.0f / PI.toFloat()))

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

    fun sidebarBottom(guiHeight: Int, count: Int) = guiHeight / 2 + count * 9 / 3
    fun sidebarHeaderTop(guiHeight: Int, count: Int) = sidebarBottom(guiHeight, count) - count * 9
    fun sidebarLeft(guiWidth: Int, width: Float) = guiWidth - width.toInt() - 3

    // debug overlay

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

    fun bandwidthSampleHeight(bytesPerTick: Long): Int {
        val bytesPerSecond = bytesPerTick * 20.0
        return (ln(bytesPerSecond + 1.0) * 60.0 / ln(1048576.0)).roundToInt()
    }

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

    fun profilerColor(name: String): Int {
        val hash = nameHash(name)
        val bits = hash and 0xAAAAAA
        return 0xFF444444.toInt() or bits
    }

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
        val red = (from ushr 16 and 0xFF) + ((to ushr 16 and 0xFF) - (from ushr 16 and 0xFF)) * fraction
        val green = (from ushr 8 and 0xFF) + ((to ushr 8 and 0xFF) - (from ushr 8 and 0xFF)) * fraction
        val blue = (from and 0xFF) + ((to and 0xFF) - (from and 0xFF)) * fraction
        return (255 shl 24) or (red.toInt() shl 16) or (green.toInt() shl 8) or blue.toInt()
    }

    private fun channel(value: Float) = (value.coerceIn(0.0f, 1.0f) * 255.0f).toInt()
    private fun gray(value: Int) = (255 shl 24) or (value shl 16) or (value shl 8) or value
}
