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

/** Client rain level and thunder attribute; the thunder level is the attribute times the rain level (rendering/sky, rule 47). */
data class WorldWeather(
    val rain: Float = 0.0f,
    val thunder: Float = 0.0f,
) {
    val raining: Boolean get() = rain > 0.0f
    val thunderLevel: Float get() = thunder * rain

    fun withRain(rain: Float) = copy(rain = rain.coerceIn(0.0f, 1.0f))
    fun withThunder(thunder: Float) = copy(thunder = thunder.coerceIn(0.0f, 1.0f))

    companion object {
        val SUNNY = WorldWeather(0.0f, 0.0f)
    }
}
