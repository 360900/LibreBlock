/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.time

import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.unsafe.UnsafeUtil.setUnsafeAccessible
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.nanoseconds

object DurationUtil {
    private const val DAYS_PER_WEEK = 7
    private val RAW_CONSTRUCTOR by lazy { Duration::class.java.getDeclaredConstructor(Long::class.java).apply { setUnsafeAccessible() } }
    private val RAW_FIELD by lazy { DurationRaw::duration.field }

    private class DurationRaw(val duration: Duration)

    fun Duration.raw(): Long { // Duration is inlined by the kotlin compiler and if you must set a field with reflections, you will have your issues.
        val wrapped = DurationRaw(this)
        return RAW_FIELD.getLong(wrapped)
    }

    @JvmStatic
    fun Long.durationString(): String {
        return RAW_CONSTRUCTOR.newInstance(this).toString()
    }

    inline fun minOf(a: Duration, b: Duration) = if (a < b) a else b
    inline fun maxOf(a: Duration, b: Duration) = if (a > b) a else b


    operator fun Duration.rem(rem: Duration): Duration {
        if (rem == Duration.ZERO) throw ArithmeticException("Division by zero!")

        // return RAW_CONSTRUCTOR.newInstance(this.raw() % rem.raw())
        return (inWholeNanoseconds % rem.inWholeNanoseconds).nanoseconds
    }


    val Int.weeks get() = this.days * DAYS_PER_WEEK
    val Long.weeks get() = this.days * DAYS_PER_WEEK
    val Duration.inWholeWeeks get() = this.inWholeDays / DAYS_PER_WEEK


    inline fun <E> Iterable<E>.sumOf(selector: (E) -> Duration): Duration {
        var sum = Duration.ZERO
        for (element in this) {
            sum += selector.invoke(element)
        }

        return sum
    }

    inline fun <E> Array<E>.sumOf(selector: (E) -> Duration): Duration {
        var sum = Duration.ZERO
        for (element in this) {
            sum += selector.invoke(element)
        }

        return sum
    }
}
