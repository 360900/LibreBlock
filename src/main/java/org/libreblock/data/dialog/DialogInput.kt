/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.dialog

import org.libreblock.data.text.ChatComponent

/** The value a dialog control submits: an nbt tag for dynamic custom actions and a string for command templates */
data class DialogValue(val tag: Any, val template: String)

sealed interface DialogInput {
    val key: String
    val label: ChatComponent
    val width: Int

    data class Toggle(
        override val key: String,
        override val label: ChatComponent,
        override val width: Int,
        val initial: Boolean,
        val onTrue: String,
        val onFalse: String,
    ) : DialogInput {
        fun value(checked: Boolean) = DialogValue((if (checked) 1 else 0).toByte(), if (checked) onTrue else onFalse)
    }

    data class Text(
        override val key: String,
        override val label: ChatComponent,
        override val width: Int,
        val labelVisible: Boolean,
        val initial: String,
        val maxLength: Int,
        val multiline: Multiline?,
    ) : DialogInput {
        data class Multiline(val maxLines: Int?, val height: Int?) {
            val computedHeight: Int get() = height ?: minOf(9 * (maxLines ?: DEFAULT_LINES) + 8, MAX_HEIGHT)
        }

        fun value(text: String) = DialogValue(text, escape(text))

        companion object {
            const val DEFAULT_LINES = 4
            const val MAX_HEIGHT = 512
            private val EMAIL = Regex("\\S*\\w@\\w\\S*\\.\\S+")

            fun looksLikeEmail(text: String) = EMAIL.containsMatchIn(text)

            fun escape(text: String): String {
                val builder = StringBuilder(text.length)
                for (char in text) {
                    when (char) {
                        '"' -> builder.append("\\\"")
                        '\'' -> builder.append("\\'")
                        '\\' -> builder.append("\\\\")
                        '\b' -> builder.append("\\b")
                        '\t' -> builder.append("\\t")
                        '\n' -> builder.append("\\n")
                        '\u000C' -> builder.append("\\f")
                        '\r' -> builder.append("\\r")
                        else -> if (char.code < 0x20) builder.append("\\x").append("%02X".format(char.code)) else builder.append(char)
                    }
                }
                return builder.toString()
            }
        }
    }

    data class SingleOption(
        override val key: String,
        override val label: ChatComponent,
        override val width: Int,
        val labelVisible: Boolean,
        val options: List<Option>,
    ) : DialogInput {
        data class Option(val id: String, val display: ChatComponent?, val initial: Boolean)

        val initialIndex: Int get() = options.indexOfFirst { it.initial }.coerceAtLeast(0)

        fun value(index: Int) = options[index].id.let { DialogValue(it, it) }
    }

    data class NumberRange(
        override val key: String,
        override val label: ChatComponent,
        override val width: Int,
        val labelFormat: String,
        val start: Float,
        val end: Float,
        val initial: Float?,
        val step: Float?,
    ) : DialogInput {
        val initialValue: Float get() = initial ?: ((start + end) / 2.0f)
        val initialSlider: Float get() = slider(initialValue)

        fun slider(value: Float): Float = if (start == end) 0.5f else (value - start) / (end - start)

        fun scaled(slider: Float): Float {
            val raw = start + slider * (end - start)
            val step = step ?: return raw
            val initial = initialValue
            val steps = round((raw - initial) / step)
            val candidate = initial + steps * step
            val position = slider(candidate)
            if (position < 0.0f || position > 1.0f) return initial + (steps - Integer.signum(steps)) * step
            return candidate
        }

        fun value(slider: Float): DialogValue {
            val scaled = scaled(slider)
            return DialogValue(scaled, format(scaled))
        }

        private fun round(value: Float): Int = Math.round(value)

        companion object {
            fun format(value: Float): String {
                val integer = value.toInt()
                return if (integer.toFloat() == value) integer.toString() else value.toString()
            }
        }
    }
}

object DialogTemplate {
    const val MAX_LENGTH = 2000000

    /** Replaces every $(name) with its value, or nothing when no input has that key */
    fun substitute(template: String, values: Map<String, String>): String {
        val builder = StringBuilder()
        var index = 0
        while (index < template.length) {
            val start = template.indexOf("$(", index)
            val end = if (start < 0) -1 else template.indexOf(')', start + 2)
            if (end < 0) {
                builder.append(template, index, template.length)
                break
            }
            builder.append(template, index, start)
            builder.append(values[template.substring(start + 2, end)] ?: "")
            check(builder.length <= MAX_LENGTH) { "Command too long: ${builder.length}" }
            index = end + 1
        }
        check(builder.length <= MAX_LENGTH) { "Command too long: ${builder.length}" }
        return builder.toString()
    }

    /** Later inputs with a repeated key replace earlier ones */
    fun tags(values: List<Pair<String, DialogValue>>): Map<String, Any> = values.associate { (key, value) -> key to value.tag }

    fun templates(values: List<Pair<String, DialogValue>>): Map<String, String> = values.associate { (key, value) -> key to value.template }

    fun command(template: String, values: Map<String, String>) = substitute(template, values).removePrefix("/")

    fun payload(additions: Map<*, *>?, values: Map<String, Any>): Map<Any?, Any?> {
        val payload: MutableMap<Any?, Any?> = LinkedHashMap(additions ?: emptyMap<Any?, Any?>())
        payload.putAll(values)
        return payload
    }
}
