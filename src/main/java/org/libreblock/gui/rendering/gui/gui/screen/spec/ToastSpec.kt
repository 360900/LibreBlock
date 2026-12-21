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

package org.libreblock.gui.rendering.gui.gui.screen.spec

import org.libreblock.advancements.AdvancementFrames
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.world.audio.MusicToasts
import kotlin.math.floor

/** Toast slots, animation and layouts. */
object ToastSpec {
    const val SLOTS = 5
    const val SLOT_HEIGHT = 32
    const val SLIDE_MS = 600L
    const val WIDTH = 160
    const val DURATION_MS = 5000.0
    const val LONG_DURATION_MS = 10000.0
    const val TUTORIAL_MS = 8000.0

    enum class Visibility { SHOW, HIDE }

    /** Slide in and out of one toast, all times in real milliseconds. */
    class Animation {
        var start = -1L
            private set
        var visibleSince = -1L
        var state = Visibility.HIDE
            private set

        fun progress(now: Long) = ((now - start) / SLIDE_MS.toFloat()).coerceIn(0.0f, 1.0f)

        fun portion(now: Long): Float {
            val p = progress(now)
            return if (state == Visibility.SHOW) p * p else 1.0f - p * p
        }

        /** Updates for a frame and returns whether the state flipped; [wanted] maps the visible time to the wanted state. */
        fun update(now: Long, wanted: (Long) -> Visibility): Boolean {
            if (start < 0) {
                start = now
                visibleSince = now
                state = Visibility.SHOW
                return true
            }
            if (state == Visibility.SHOW && now - start <= SLIDE_MS) visibleSince = now
            val want = wanted(now - visibleSince)
            if (want == state) return false
            start = now - ((1.0f - portion(now)) * SLIDE_MS).toLong()
            state = want
            return true
        }

        fun finished(now: Long) = state == Visibility.HIDE && start >= 0 && now - start > SLIDE_MS
    }

    /** Toasts keep updating every frame but draw only while the HUD is shown, with or without a screen (spec ui/gaps C1, C2). */
    fun drawn(hudShown: Boolean) = hudShown

    fun x(width: Int, toastWidth: Int, portion: Float) = width - toastWidth * portion
    fun y(slot: Int, toastHeight: Int) = slot * toastHeight
    fun slotsNeeded(height: Int) = (height + SLOT_HEIGHT - 1) / SLOT_HEIGHT

    /** The topmost run of [count] free slots, null when none fits. */
    fun findSlots(occupied: BooleanArray, count: Int): Int? {
        for (start in 0..SLOTS - count) {
            if ((start until start + count).none { occupied[it] }) return start
        }
        return null
    }

    /** Moves every queued toast that fits into the free slots, in queue order; returns the placed toasts with their first slot. */
    fun <T> place(queue: MutableList<T>, occupied: BooleanArray, height: (T) -> Int): List<Pair<T, Int>> {
        if (occupied.all { it }) return emptyList()
        val placed = ArrayList<Pair<T, Int>>()
        val iterator = queue.iterator()
        while (iterator.hasNext()) {
            val toast = iterator.next()
            val count = slotsNeeded(height(toast))
            val slot = findSlots(occupied, count) ?: continue
            for (index in slot until slot + count) occupied[index] = true
            iterator.remove()
            placed += Pair(toast, slot)
        }
        return placed
    }

    /** Sounds of one frame: each distinct sound of the toasts entering slots, then at most one visibility sound. */
    fun <T> sounds(entering: List<T?>, flipped: Visibility?, show: T, hide: T): List<T> = entering.filterNotNull().distinct() + listOfNotNull(
        when (flipped) {
            Visibility.SHOW -> show
            Visibility.HIDE -> hide
            null -> null
        },
    )

    fun duration(multiplier: Double, long: Boolean = false) = ((if (long) LONG_DURATION_MS else DURATION_MS) * multiplier).toLong()

    /** The other players tutorial toast (ui/social-accessibility 1.1 and 3.10). */
    fun tutorialDuration(multiplier: Double) = floor(TUTORIAL_MS * multiplier).toLong()

    /** The tutorial toast. */
    object Tutorial {
        const val WRAP = 126
        const val LINE = 11
        const val TITLE = 0xFF500050.toInt()
        const val TEXT = 0xFF000000.toInt()
        const val DONE = 0xFF005500.toInt()
        const val BEHIND = 0xFF550000.toInt()
        const val ICON = 20
        const val ICON_X = 6
        const val TEXT_X = 30

        fun contentHeight(lines: Int) = LINE * maxOf(lines, 2)
        fun height(lines: Int) = contentHeight(lines) + 10
        fun textTop(lines: Int) = 7 + (contentHeight(lines) - LINE * lines) / 2
        fun barY(height: Int) = height - 4
        fun barEnd(smoothed: Float) = (3 + 154 * smoothed).toInt()
        fun barColor(progress: Float, smoothed: Float) = if (progress >= smoothed) DONE else BEHIND

        /** The progress bar value: smoothed towards the progress for an untimed toast, the elapsed share of [duration] for a timed one. */
        class Progress(private val duration: Long? = null) {
            var progress = 0.0f
            var smoothed = 0.0f
                private set
            private var last = 0L

            /** Updates at visible time [visible] in ms; false when a timed toast hides. */
            fun update(visible: Long): Boolean {
                if (duration != null) {
                    progress = minOf(visible.toFloat() / duration, 1.0f)
                    smoothed = progress
                    return visible <= duration
                }
                smoothed += ((visible - last) / 100.0f).coerceIn(0.0f, 1.0f) * (progress - smoothed)
                last = visible
                return true
            }
        }
    }

    object Advancement {
        const val CHALLENGE = 0xFFFF88FF.toInt()
        const val OTHER = 0xFFFFFF00.toInt()
        const val TITLE_WIDTH = 125

        fun challenge(frame: AdvancementFrames) = frame == AdvancementFrames.CHALLENGE
        fun color(frame: AdvancementFrames) = if (challenge(frame)) CHALLENGE else OTHER

        fun headingAlpha(time: Long) = floor(((1500 - time) / 300.0f).coerceIn(0.0f, 1.0f) * 255.0f).toInt()
        fun titleAlpha(time: Long) = floor(((time - 1500) / 300.0f).coerceIn(0.0f, 1.0f) * 252.0f).toInt()
        fun titleTop(lines: Int) = 16 - 9 * lines / 2
    }

    object Recipe {
        const val TITLE = 0xFF500050.toInt()
        const val STATION_SCALE = 0.6f

        /** Width and height of the crafting station item, the 16-pixel item at [STATION_SCALE]. */
        const val STATION_ITEM = 16 * STATION_SCALE

        fun index(time: Long, multiplier: Double, count: Int) = (time / maxOf(1.0, DURATION_MS * multiplier / count)).toInt() % count
    }

    object System {
        const val WRAP = 200
        const val TITLE = 0xFFFFFF00.toInt()

        fun width(widest: Int) = maxOf(WIDTH, widest) + 30
        fun height(titleLines: Int, messageLines: Int) = 20 + 12 * (titleLines - 1) + 12 * maxOf(messageLines, 1)
        fun titleTop(hasMessage: Boolean) = if (hasMessage) 7 else 12
        fun messageTop(titleLines: Int) = 7 + 12 * titleLines
        fun lineY(top: Int, line: Int) = top + 12 * line
        const val X = 18
    }

    object NowPlaying {
        const val HEIGHT = 30
        const val TEXT = 0xFFD3D3D3.toInt()
        const val STEP_MS = 25L
        const val STEPS = 30
        val DYES = listOf(DyeColors.WHITE, DyeColors.LIGHT_GRAY, DyeColors.LIGHT_BLUE, DyeColors.BLUE, DyeColors.CYAN, DyeColors.GREEN, DyeColors.LIME, DyeColors.YELLOW, DyeColors.ORANGE, DyeColors.PINK, DyeColors.RED, DyeColors.MAGENTA)

        fun width(textWidth: Int) = 30 + textWidth + 7
        fun x(width: Int, portion: Float) = width * portion - width

        /** Colour of a dye: its texture tint times 1.25 per channel, white 0xFFE6E6E6. */
        fun dye(dye: DyeColors): Int {
            if (dye == DyeColors.WHITE) return 0xFFE6E6E6.toInt()
            val rgb = dye.rgb.rgb
            var color = 0xFF shl 24
            for (shift in intArrayOf(16, 8, 0)) color = color or (minOf(255, floor((rgb ushr shift and 0xFF) * 1.25).toInt()) shl shift)
            return color
        }

        /** Note tint at step [step]. */
        fun tint(step: Int): Int {
            val k = step / STEPS % DYES.size
            return ScreenSpec.mix(dye(DYES[k]), dye(DYES[(k + 1) % DYES.size]), (step % STEPS) / STEPS.toFloat())
        }

        /** The toast's slide and visible time and the note tint, in real milliseconds. */
        class Panel {
            private var animation: Animation? = null
            private var stopped = false
            private var lastStep = 0L
            private var duration = 0L
            var step = 0
                private set

            val active get() = animation != null

            /** A track started or the volume option brought the toast up: it slides in for [duration] ms, captured on display, or stays for a new full time. */
            fun show(now: Long, duration: Long = ToastSpec.duration(1.0)) {
                stopped = false
                val animation = animation ?: Animation().also { animation = it; this.duration = duration }
                if (animation.start >= 0) animation.visibleSince = now
            }

            /** The music stopped. */
            fun hide() {
                stopped = true
            }

            /** Back to a new panel: the slide, the visible time and the tint start over. */
            fun destroy() {
                animation = null
                stopped = false
                lastStep = 0L
                duration = 0L
                step = 0
            }

            /** The Music Toast option changed to [option]: a new panel, none with Never, shown at once only with Pause Menu and Toast and a [volume] above 0. */
            fun option(option: MusicToasts, volume: Float, now: Long, duration: Long) {
                destroy()
                if (option.toast && volume > 0.0f) show(now, duration)
            }

            /** One frame: the tint advances only while a track plays and the option is not Never ([playing]), the toast stays [duration] ms of visible time. */
            fun update(now: Long, playing: Boolean) {
                if (playing && now - lastStep > STEP_MS) {
                    step++
                    lastStep = now
                }
                val animation = animation ?: return
                animation.update(now) { if (!stopped && it < duration) Visibility.SHOW else Visibility.HIDE }
                if (animation.finished(now)) this.animation = null
            }

            fun portion(now: Long) = animation?.takeIf { it.start >= 0 }?.portion(now) ?: 0.0f
        }

        /** The toast draws only with Pause Menu and Toast, outside the pause screen and while the HUD is shown. */
        fun toast(option: MusicToasts, pauseScreen: Boolean, hudShown: Boolean) = option.toast && !pauseScreen && hudShown

        /** The pause screen's panel; it also draws while the HUD is hidden. */
        fun pause(option: MusicToasts, volume: Float, menu: Boolean) = option.pauseMenu && volume > 0.0f && menu
    }
}
