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

import org.libreblock.data.world.environment.AttributeModifier.AlphaBlend
import org.libreblock.data.world.environment.AttributeModifier.BlendToGray
import org.libreblock.data.world.environment.AttributeModifier.FloatAlphaBlend
import org.libreblock.data.world.environment.AttributeModifier.Multiply
import org.libreblock.data.world.environment.AttributeModifier.Override
import org.libreblock.data.world.environment.EnvironmentAttributes as A

/** The rain and thunder passes and the client lightning-flash layer (rendering/sky, rules 5 and 6). */
object WeatherLayers {
    private fun scale(red: Int, green: Int, blue: Int, alpha: Int = 255) = EnvColor(red / 255.0f, green / 255.0f, blue / 255.0f, alpha / 255.0f)
    private val SKY_LIGHT_TARGET = scale(122, 122, 255)

    val RAIN: Map<EnvironmentAttribute<*>, AttributeModifier> = mapOf(
        A.SKY_COLOR to BlendToGray(0.6f, 0.75f),
        A.FOG_COLOR to Multiply(scale(127, 127, 153)),
        A.CLOUD_COLOR to BlendToGray(0.24f, 0.5f),
        A.SKY_LIGHT_LEVEL to FloatAlphaBlend(4.0f, 0.3125f),
        A.SKY_LIGHT_COLOR to AlphaBlend(SKY_LIGHT_TARGET.copy(a = 79 / 255.0f)),
        A.SKY_LIGHT_FACTOR to FloatAlphaBlend(0.24f, 0.3125f),
        A.STAR_BRIGHTNESS to Override(0.0f),
        A.SUNRISE_SUNSET_COLOR to Multiply(scale(127, 127, 153)),
        A.BEES_STAY_IN_HIVE to Override(true),
    )

    val THUNDER: Map<EnvironmentAttribute<*>, AttributeModifier> = mapOf(
        A.SKY_COLOR to BlendToGray(0.24f, 0.94f),
        A.FOG_COLOR to Multiply(scale(63, 63, 76)),
        A.CLOUD_COLOR to BlendToGray(0.095f, 0.94f),
        A.SKY_LIGHT_LEVEL to FloatAlphaBlend(4.0f, 0.52734375f),
        A.SKY_LIGHT_COLOR to AlphaBlend(SKY_LIGHT_TARGET.copy(a = 134 / 255.0f)),
        A.SKY_LIGHT_FACTOR to FloatAlphaBlend(0.24f, 0.52734375f),
        A.STAR_BRIGHTNESS to Override(0.0f),
        A.SUNRISE_SUNSET_COLOR to Multiply(scale(63, 63, 76)),
        A.BEES_STAY_IN_HIVE to Override(true),
    )

    /** The rain pass, then the thunder pass */
    val PASSES = arrayOf(RAIN, THUNDER)

    private val FLASH_SKY = EnvColor(0.8f, 0.8f, 1.0f)

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> weather(
        attribute: EnvironmentAttribute<T>,
        value: T,
        rain: Float,
        thunder: Float,
        /** Asked for each pass that knows the attribute, in order */
        enabled: (() -> Boolean)? = null,
        record: ((String, AttributeModifier, Any) -> Unit)? = null,
    ): T {
        var result = value
        for (map in PASSES) {
            val weight = if (map === RAIN) rain - thunder else thunder
            val modifier = map[attribute] ?: continue
            if (enabled?.invoke() == false || weight <= 0.0f) continue
            val modified = modifier.apply(result) as T
            result = if (attribute.kind.interpolates) attribute.kind.lerp(weight, result, modified) else modified
            record?.invoke(if (map === RAIN) "rain" else "thunder", modifier, result)
        }
        return result
    }

    fun flashes(attribute: EnvironmentAttribute<*>) = attribute == A.SKY_COLOR || attribute == A.SKY_LIGHT_FACTOR

    @Suppress("UNCHECKED_CAST")
    fun <T : Any> flash(attribute: EnvironmentAttribute<T>, value: T): T = when (attribute) {
        A.SKY_COLOR -> (value as EnvColor).lerp(0.22f, FLASH_SKY) as T
        A.SKY_LIGHT_FACTOR -> 1.0f as T
        else -> value
    }
}
