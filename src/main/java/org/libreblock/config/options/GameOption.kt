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

package org.libreblock.config.options

import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.math.floor
import kotlin.math.sqrt

/** The message is for the log and never quotes the value. */
class OptionDecodeException(message: String) : RuntimeException(message)

/** One `options.txt` entry; [read] parses the raw text after the first colon, [write] gives the saved text. */
abstract class GameOption<T>(val key: String, val initial: T) {
    var value: T = initial
        internal set
    internal var owner: GameOptions? = null
    var presetControlled = false
        internal set

    /** Whether the option is changed by a cycle button (saves at once) rather than a slider (saves when the screen closes). */
    open val cycle: Boolean get() = false

    /** Whether [value] passes validation; a rejected value resets to [initial]. */
    open fun accepts(value: T) = true

    /** Clamps or quantizes an accepted value. */
    open fun normalize(value: T) = value

    fun validate(value: T): T = if (accepts(value)) normalize(value) else initial

    fun set(value: T) {
        val next = validate(value)
        if (next == this.value) return
        this.value = next
        owner?.changed(this)
    }

    fun reset() {
        value = initial
    }

    abstract fun read(raw: String)
    abstract fun write(): String

    protected fun error(message: String) {
        owner?.dropped = true
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Invalid option $key: $message" }
    }

    override fun toString() = "$key:${write()}"
}

abstract class CodecOption<T>(key: String, initial: T) : GameOption<T>(key, initial) {
    abstract fun decode(json: Any?): T
    abstract fun encode(value: T): Any?

    protected fun invalid(json: Any?): Nothing = throw OptionDecodeException("Can not decode the ${when (json) { null -> "null"; is String -> "text"; is Number -> "number"; is Boolean -> "boolean"; is List<*> -> "list"; else -> "object" }}")

    override fun read(raw: String) {
        val json = OptionsJson.lenient(raw.ifEmpty { "\"\"" })
        val decoded = try {
            decode(json)
        } catch (exception: OptionDecodeException) {
            return error(exception.message ?: "")
        }
        if (!accepts(decoded)) error("Not a valid value")
        value = validate(decoded)
    }

    override fun write() = OptionsJson.write(encode(value))

    protected fun Any?.int(min: Int, max: Int): Int {
        val number = this as? Number ?: invalid(this)
        val long = if (number is Double) number.toLong() else number.toLong()
        if (long < min || long > max) invalid(this)
        return long.toInt()
    }

    protected fun Any?.double(min: Double, max: Double, booleans: Boolean = false): Double {
        if (booleans && this is Boolean) return if (this) 1.0 else 0.0
        val double = (this as? Number ?: invalid(this)).toDouble()
        if (double < min || double > max) invalid(this)
        return double
    }
}

class BoolOption(key: String, initial: Boolean) : CodecOption<Boolean>(key, initial) {
    override val cycle get() = true
    override fun decode(json: Any?) = json as? Boolean ?: invalid(json)
    override fun encode(value: Boolean) = value
}

/** A `[0, 1]` double that also takes JSON booleans. */
open class UnitOption(key: String, initial: Double) : CodecOption<Double>(key, initial) {
    override fun accepts(value: Double) = value in 0.0..1.0
    override fun decode(json: Any?) = json.double(0.0, 1.0, true)
    override fun encode(value: Double): Any = value
}

/** Darkness effect scale: the file and slider hold the square root of the runtime value. */
class SquaredUnitOption(key: String, initial: Double) : UnitOption(key, initial) {
    override fun decode(json: Any?) = json.double(0.0, 1.0, true).let { it * it }
    override fun encode(value: Double): Any = sqrt(value)
}

class DoubleOption(key: String, initial: Double, val min: Double, val max: Double) : CodecOption<Double>(key, initial) {
    override fun accepts(value: Double) = value in min..max
    override fun decode(json: Any?) = json.double(min, max)
    override fun encode(value: Double): Any = value
}

/** A double backed by an integer slider step; values quantize through the step on validation. */
class SteppedOption(key: String, initial: Double, val min: Double, val max: Double, val toStep: (Double) -> Int, val fromStep: (Int) -> Double) : CodecOption<Double>(key, initial) {
    override fun accepts(value: Double) = value in min..max
    override fun normalize(value: Double) = fromStep(toStep(value))
    override fun decode(json: Any?) = json.double(min, max)
    override fun encode(value: Double): Any = value

    companion object {
        fun linear(key: String, initial: Double, minStep: Int, maxStep: Int, divisor: Double) =
            SteppedOption(key, initial, minStep / divisor, maxStep / divisor, { floor(it * divisor).toInt().coerceIn(minStep, maxStep) }, { it / divisor })

        fun logarithmic(key: String, initial: Double, minStep: Int, maxStep: Int) =
            SteppedOption(
                key, initial, OptionsSpec.wheelSensitivity(minStep), OptionsSpec.wheelSensitivity(maxStep),
                { OptionsSpec.wheelIndex(it).coerceIn(minStep, maxStep) }, OptionsSpec::wheelSensitivity,
            )
    }
}

/** An integer range whose codec takes `max + 1`, which validation then resets to the initial value. */
open class IntOption(key: String, initial: Int, val min: Int, val max: Int) : CodecOption<Int>(key, initial) {
    override fun accepts(value: Int) = value in min..max
    override fun decode(json: Any?) = json.int(min, max + 1)
    override fun encode(value: Int): Any = value
}

/** Max framerate: steps of 10 from 10 to 260. */
class SteppedIntOption(key: String, initial: Int, val min: Int, val max: Int, val step: Int) : CodecOption<Int>(key, initial) {
    override fun accepts(value: Int) = value in min..max
    override fun normalize(value: Int) = value / step * step
    override fun decode(json: Any?) = json.int(min, max)
    override fun encode(value: Int): Any = value
}

/** GUI scale and debug GUI scale: any integer from [min] decodes, validation clamps to the current maximum. */
class ClampedIntOption(key: String, initial: Int, val min: Int, val max: () -> Int) : CodecOption<Int>(key, initial) {
    override fun normalize(value: Int) = value.coerceIn(min, maxOf(min, max()))
    override fun decode(json: Any?) = json.int(min, Int.MAX_VALUE)
    override fun encode(value: Int): Any = value
}

/** Legacy integer enums that wrap out of range values with a floored modulo. */
class ModIntOption(key: String, initial: Int, val size: Int) : CodecOption<Int>(key, initial) {
    override val cycle get() = true
    override fun normalize(value: Int) = Math.floorMod(value, size)
    override fun decode(json: Any?) = Math.floorMod(json.int(Int.MIN_VALUE, Int.MAX_VALUE), size)
    override fun encode(value: Int): Any = value
}

class EnumOption(key: String, initial: String, val values: List<String>) : CodecOption<String>(key, initial) {
    override val cycle get() = true
    override fun accepts(value: String) = value in values
    override fun decode(json: Any?) = (json as? String)?.takeIf { it in values } ?: invalid(json)
    override fun encode(value: String) = value
}

/** Clouds: `"false"`, `"fast"`, `"true"`, or a JSON boolean. */
class CloudsOption(key: String, initial: String) : CodecOption<String>(key, initial) {
    override val cycle get() = true
    override fun accepts(value: String) = value in VALUES
    override fun decode(json: Any?) = when (json) {
        is Boolean -> json.toString()
        is String -> json.takeIf { it in VALUES } ?: invalid(json)
        else -> invalid(json)
    }

    override fun encode(value: String) = value

    companion object {
        val VALUES = listOf("false", "fast", "true")
    }
}

class StringOption(key: String, initial: String) : CodecOption<String>(key, initial) {
    override val cycle get() = true
    override fun decode(json: Any?) = json as? String ?: invalid(json)
    override fun encode(value: String) = value
}

/** Field of view in degrees, saved as `(fov - 70) / 40`. */
class FovOption(key: String, initial: Int) : CodecOption<Int>(key, initial) {
    override fun accepts(value: Int) = value in 30..110
    override fun decode(json: Any?) = OptionsSpec.decodeFov(json.double(-1.0, 1.0))
    override fun encode(value: Int): Any = OptionsSpec.encodeFov(value)
}

class RawBoolOption(key: String, initial: Boolean) : GameOption<Boolean>(key, initial) {
    override val cycle get() = true
    override fun read(raw: String) {
        value = raw == "true"
    }

    override fun write() = value.toString()
}

class RawIntOption(key: String, initial: Int) : GameOption<Int>(key, initial) {
    override fun read(raw: String) {
        value = raw.toIntOrNull() ?: return error("Not an integer")
    }

    override fun write() = value.toString()
}

open class RawStringOption(key: String, initial: String) : GameOption<String>(key, initial) {
    override fun read(raw: String) {
        value = raw
    }

    override fun write() = value
}

class TutorialStepOption(key: String) : RawStringOption(key, "movement") {
    override fun read(raw: String) {
        value = if (raw in STEPS) raw else "none"
    }

    companion object {
        val STEPS = listOf("movement", "find_tree", "punch_tree", "open_inventory", "craft_planks", "none")
    }
}

/** Resource pack lists: strict JSON arrays of strings; anything else aborts loading. */
class StringListOption(key: String) : GameOption<List<String>>(key, emptyList()) {
    override fun read(raw: String) {
        val json = OptionsJson.strict(raw)
        value = when (json) {
            null -> emptyList()
            is List<*> -> json.map { it as? String ?: throw OptionsSyntaxException("Expected a string") }
            else -> throw OptionsSyntaxException("Expected an array")
        }
    }

    override fun write() = OptionsJson.write(value)
}

class KeyOption(val id: String, initial: String) : GameOption<String>("key_$id", initial) {
    override val cycle get() = true
    override fun read(raw: String) {
        if (raw == value) return
        value = KeyNames.resolve(raw)
    }

    override fun write() = value
}

/** The saved fullscreen video mode; written last and only when it is a valid one. */
class FullscreenResolutionOption(key: String) : GameOption<String?>(key, null) {
    override fun read(raw: String) {
        value = raw
    }

    override fun write() = value ?: ""

    data class VideoMode(val width: Int, val height: Int, val redBits: Int, val greenBits: Int, val blueBits: Int, val refreshRate: Float) {
        fun write() = OptionsJson.write(mapOf("width" to width, "height" to height, "red_bits" to redBits, "green_bits" to greenBits, "blue_bits" to blueBits, "refresh_rate" to refreshRate))
    }

    /** The parsed mode, or null for the monitor's current desktop mode. */
    fun mode(): VideoMode? {
        val json = try {
            OptionsJson.lenient(value ?: return null) as? Map<*, *>
        } catch (exception: OptionsSyntaxException) {
            null
        } ?: return null
        fun int(name: String) = (json[name] as? Number)?.takeIf { it !is Double }?.toInt()
        return VideoMode(
            int("width") ?: return null, int("height") ?: return null,
            int("red_bits") ?: return null, int("green_bits") ?: return null, int("blue_bits") ?: return null,
            (json["refresh_rate"] as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: return null,
        )
    }
}
