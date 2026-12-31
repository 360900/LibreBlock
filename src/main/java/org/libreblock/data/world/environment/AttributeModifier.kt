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

package org.libreblock.data.world.environment

import org.libreblock.data.registries.identified.ResourceLocationUtil

/** A layer's modifier applied to the running value of an attribute (rendering/sky, rules 1 and 4). */
sealed interface AttributeModifier {
    fun apply(value: Any): Any

    data class Override(val value: Any) : AttributeModifier {
        override fun apply(value: Any) = this.value
    }

    data class Multiply(val argument: Any) : AttributeModifier {
        override fun apply(value: Any): Any = when (value) {
            is Float -> value * (argument as Number).toFloat()
            is EnvColor -> value * (argument as? EnvColor ?: (argument as Number).toFloat().let { EnvColor(it, it, it, it) })
            else -> value
        }
    }

    data class Add(val argument: Any) : AttributeModifier {
        override fun apply(value: Any): Any = when (value) {
            is Float -> value + (argument as Number).toFloat()
            is EnvColor -> {
                val add = argument as EnvColor
                EnvColor(minOf(value.r + add.r, 1.0f), minOf(value.g + add.g, 1.0f), minOf(value.b + add.b, 1.0f), value.a)
            }
            else -> value
        }
    }

    data class Subtract(val argument: Any) : AttributeModifier {
        override fun apply(value: Any): Any = when (value) {
            is Float -> value - (argument as Number).toFloat()
            is EnvColor -> {
                val sub = argument as EnvColor
                EnvColor(maxOf(value.r - sub.r, 0.0f), maxOf(value.g - sub.g, 0.0f), maxOf(value.b - sub.b, 0.0f), value.a)
            }
            else -> value
        }
    }

    data class Maximum(val argument: Float) : AttributeModifier {
        override fun apply(value: Any) = maxOf(value as Float, argument)
    }

    data class Minimum(val argument: Float) : AttributeModifier {
        override fun apply(value: Any) = minOf(value as Float, argument)
    }

    data class BlendToGray(val brightness: Float, val factor: Float) : AttributeModifier {
        override fun apply(value: Any) = (value as EnvColor).blendToGray(brightness, factor)
    }

    /** Lerps the destination toward the source color by the source alpha. */
    data class AlphaBlend(val source: EnvColor) : AttributeModifier {
        override fun apply(value: Any) = if (source.a == 0.0f) value else (value as EnvColor).lerpRgb(source.a, source)
    }

    data class FloatAlphaBlend(val argument: Float, val alpha: Float) : AttributeModifier {
        override fun apply(value: Any) = (value as Float) + alpha * (argument - value)
    }

    data class Or(val argument: Boolean) : AttributeModifier {
        override fun apply(value: Any) = (value as Boolean) || argument
    }

    data class And(val argument: Boolean) : AttributeModifier {
        override fun apply(value: Any) = (value as Boolean) && argument
    }

    data class Nand(val argument: Boolean) : AttributeModifier {
        override fun apply(value: Any) = !((value as Boolean) && argument)
    }

    data class Nor(val argument: Boolean) : AttributeModifier {
        override fun apply(value: Any) = !((value as Boolean) || argument)
    }

    data class Xor(val argument: Boolean) : AttributeModifier {
        override fun apply(value: Any) = (value as Boolean) xor argument
    }

    data class Xnor(val argument: Boolean) : AttributeModifier {
        override fun apply(value: Any) = !((value as Boolean) xor argument)
    }

    data class Append(val argument: List<*>) : AttributeModifier {
        override fun apply(value: Any) = (value as List<*>) + argument
    }

    companion object {
        private fun Any?.float() = (this as? Number)?.toFloat()
        private fun Any?.bool() = AttributeKind.Bool.parse(this)

        private fun fail(message: String): Nothing = throw IllegalArgumentException(message)

        private fun parseValue(attribute: EnvironmentAttribute<*>, value: Any?): Any {
            val parsed = attribute.kind.parse(value) ?: fail("Invalid value $value for ${attribute.identifier}")
            require(attribute.kind.valid(parsed)) { "Value $value out of range for ${attribute.identifier}" }
            return parsed
        }

        private fun parseFloat(value: Any?, field: String): Float = (value as? Number)?.toFloat() ?: fail("Expected number $field")

        /**
         * Strict network attribute modifier decode (data/synced-registries): an unknown modifier, a modifier
         * not valid for the attribute's kind or an invalid argument fails decode.
         */
        fun parseStrict(attribute: EnvironmentAttribute<*>, data: Any?): AttributeModifier {
            if (data !is Map<*, *> || "modifier" !in data) {
                val parsed = attribute.kind.parse(data) ?: fail("Invalid value $data for ${attribute.identifier}")
                require(attribute.kind.valid(parsed)) { "Value $data out of range for ${attribute.identifier}" }
                return Override(parsed)
            }
            val name = (data["modifier"] as? String ?: fail("Modifier must be a string")).removePrefix("minecraft:")
            val argument = data["argument"]
            val kind = attribute.kind
            fun color() = kind.parse(argument) ?: fail("Invalid color argument $argument for ${attribute.identifier}")
            fun number() = parseFloat(argument, "argument for ${attribute.identifier}")
            return when (name) {
                "override" -> Override(parseValue(attribute, argument))
                "multiply" -> when (kind) {
                    is AttributeKind.ColorKind -> Multiply(color())
                    is AttributeKind.FloatKind, AttributeKind.Angle -> Multiply(number())
                    else -> fail("Modifier multiply is not valid for ${attribute.identifier}")
                }

                "add" -> when (kind) {
                    is AttributeKind.ColorKind -> Add(color())
                    is AttributeKind.FloatKind, AttributeKind.Angle -> Add(number())
                    else -> fail("Modifier add is not valid for ${attribute.identifier}")
                }

                "subtract" -> when (kind) {
                    is AttributeKind.ColorKind -> Subtract(color())
                    is AttributeKind.FloatKind, AttributeKind.Angle -> Subtract(number())
                    else -> fail("Modifier subtract is not valid for ${attribute.identifier}")
                }

                "maximum" -> when (kind) {
                    is AttributeKind.FloatKind, AttributeKind.Angle -> Maximum(number())
                    else -> fail("Modifier maximum is not valid for ${attribute.identifier}")
                }

                "minimum" -> when (kind) {
                    is AttributeKind.FloatKind, AttributeKind.Angle -> Minimum(number())
                    else -> fail("Modifier minimum is not valid for ${attribute.identifier}")
                }

                "or", "and", "nand", "nor", "xor", "xnor" -> {
                    require(kind === AttributeKind.Bool) { "Modifier $name is not valid for ${attribute.identifier}" }
                    val bool = argument.bool() ?: fail("Invalid boolean argument $argument")
                    when (name) {
                        "or" -> Or(bool)
                        "and" -> And(bool)
                        "nand" -> Nand(bool)
                        "nor" -> Nor(bool)
                        "xor" -> Xor(bool)
                        else -> Xnor(bool)
                    }
                }

                "append" -> {
                    val list = kind.parse(argument) as? List<*> ?: fail("Modifier append is not valid for ${attribute.identifier}")
                    Append(list)
                }

                "blend_to_gray" -> {
                    require(kind is AttributeKind.ColorKind) { "Modifier blend_to_gray is not valid for ${attribute.identifier}" }
                    val map = argument as? Map<*, *> ?: fail("Invalid blend_to_gray argument $argument")
                    val brightness = map["brightness"]?.let { parseFloat(it, "brightness") } ?: 1.0f
                    val factor = map["factor"]?.let { parseFloat(it, "factor") } ?: 0.0f
                    BlendToGray(brightness, factor)
                }

                "alpha_blend" -> when (kind) {
                    is AttributeKind.ColorKind -> {
                        val source = AttributeKind.ColorKind(true).parse(argument) ?: fail("Invalid alpha_blend argument $argument")
                        AlphaBlend(source)
                    }

                    is AttributeKind.FloatKind, AttributeKind.Angle -> {
                        if (argument is Number) return FloatAlphaBlend(argument.toFloat(), 1.0f)
                        val map = argument as? Map<*, *> ?: fail("Invalid alpha_blend argument $argument")
                        val value = map["value"]?.let { parseFloat(it, "value") } ?: 0.0f
                        val alpha = map["alpha"]?.let { parseFloat(it, "alpha") } ?: 1.0f
                        FloatAlphaBlend(value, alpha)
                    }

                    else -> fail("Modifier alpha_blend is not valid for ${attribute.identifier}")
                }

                else -> fail("Unknown attribute modifier $name for ${attribute.identifier}")
            }
        }

        fun parse(attribute: EnvironmentAttribute<*>, data: Any?): AttributeModifier? = try {
            parseStrict(attribute, data)
        } catch (_: IllegalArgumentException) {
            null
        }

        /** The network environment attribute map: validates every entry, including non-syncable ones, then drops non-syncable attributes. */
        fun parseMap(data: Map<*, *>?): Map<EnvironmentAttribute<*>, AttributeModifier> {
            if (data == null) return emptyMap()
            val result = LinkedHashMap<EnvironmentAttribute<*>, AttributeModifier>()
            for ((key, value) in data) {
                val id = try {
                    ResourceLocationUtil.identifier(key.toString())
                } catch (error: IllegalArgumentException) {
                    throw IllegalArgumentException("Invalid attribute id $key", error)
                }
                val attribute = EnvironmentAttributes[id] ?: throw IllegalArgumentException("Unknown environment attribute $id")
                val modifier = parseStrict(attribute, value)
                if (attribute.syncable) result[attribute] = modifier
            }
            return result
        }
    }
}
