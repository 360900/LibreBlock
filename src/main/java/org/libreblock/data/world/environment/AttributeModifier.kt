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

import org.libreblock.util.KUtil.toResourceLocation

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

    data class Add(val argument: Float) : AttributeModifier {
        override fun apply(value: Any) = (value as Float) + argument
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
        override fun apply(value: Any) = (value as EnvColor).lerpRgb(source.a, source)
    }

    data class FloatAlphaBlend(val argument: Float, val alpha: Float) : AttributeModifier {
        override fun apply(value: Any) = (value as Float) + alpha * (argument - value)
    }

    companion object {
        private fun Any?.float() = (this as? Number)?.toFloat() ?: this?.toString()?.toFloatOrNull()

        fun parse(attribute: EnvironmentAttribute<*>, data: Any?): AttributeModifier? {
            if (data !is Map<*, *> || "modifier" !in data) return attribute.kind.parse(data)?.let { Override(it) }
            val argument = data["argument"]
            return when (data["modifier"].toString().toResourceLocation().path) {
                "override" -> attribute.kind.parse(argument)?.let { Override(it) }
                "multiply" -> (if (attribute.kind is AttributeKind.ColorKind) attribute.kind.parse(argument) else argument.float())?.let { Multiply(it) }
                "add" -> argument.float()?.let { Add(it) }
                "maximum" -> argument.float()?.let { Maximum(it) }
                "minimum" -> argument.float()?.let { Minimum(it) }
                "blend_to_gray" -> (argument as? Map<*, *>)?.let { BlendToGray(it["brightness"].float() ?: 1.0f, it["factor"].float() ?: 0.0f) }
                "alpha_blend" -> when (attribute.kind) {
                    is AttributeKind.ColorKind -> AttributeKind.ColorKind(true).parse(argument)?.let { AlphaBlend(it) }
                    else -> (argument as? Map<*, *>)?.let { FloatAlphaBlend(it["value"].float() ?: 0.0f, it["alpha"].float() ?: 1.0f) }
                }

                else -> null
            }
        }

        fun parseMap(data: Map<*, *>?): Map<EnvironmentAttribute<*>, AttributeModifier> {
            if (data == null) return emptyMap()
            val result = LinkedHashMap<EnvironmentAttribute<*>, AttributeModifier>()
            for ((key, value) in data) {
                val attribute = EnvironmentAttributes[key.toString().toResourceLocation()] ?: continue
                result[attribute] = parse(attribute, value) ?: continue
            }
            return result
        }
    }
}
