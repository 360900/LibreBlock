/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.weather

/** Client rain and thunder levels with their previous values, set together by `minecraft:game_event` (world/time-weather-sync, rules 26 to 29). */
data class WorldWeather(
    val rain: Float = 0.0f,
    val thunder: Float = 0.0f,
    val previousRain: Float = rain,
    val previousThunder: Float = thunder,
) {
    /** The effective thunder level, the stored thunder level times the rain level (rendering/sky, rule 47). */
    val thunderLevel: Float get() = thunder(1.0f)

    fun rain(partial: Float) = previousRain + partial * (rain - previousRain)
    fun thunder(partial: Float) = (previousThunder + partial * (thunder - previousThunder)) * rain(partial)

    fun withRain(rain: Float) = rain.coerceIn(0.0f, 1.0f).let { copy(rain = it, previousRain = it) }
    fun withThunder(thunder: Float) = thunder.coerceIn(0.0f, 1.0f).let { copy(thunder = it, previousThunder = it) }

    companion object {
        val SUNNY = WorldWeather(0.0f, 0.0f)
    }
}
