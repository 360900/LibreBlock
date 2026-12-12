/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.world.view

import org.libreblock.config.options.OptionsSpec
import org.libreblock.protocol.network.session.play.PlaySession

open class WorldView(
    private val session: PlaySession,
) {
    private var clientViewDistance = session.profiles.block.viewDistance
    private var effectiveViewDistance = clientViewDistance

    var serverViewDistance = 0
        set(value) {
            if (field == value) return
            field = value
            val next = OptionsSpec.effectiveRenderDistance(clientViewDistance, value)
            if (effectiveViewDistance == next) return
            effectiveViewDistance = next
            session.events?.fire(ViewDistanceChangeEvent(session, next))
        }

    var viewDistance: Int
        get() = effectiveViewDistance
        set(value) {
            clientViewDistance = value
            val next = OptionsSpec.effectiveRenderDistance(value, serverViewDistance)
            if (effectiveViewDistance == next) return
            effectiveViewDistance = next
            session.events?.fire(ViewDistanceChangeEvent(session, next))
        }

    var serverSimulationDistance = Int.MAX_VALUE
        set(value) {
            field = value
            simulationDistance = minOf(value, session.profiles.block.simulationDistance)
        }
    var simulationDistance = session.profiles.block.simulationDistance
        set(value) {
            val realValue = minOf(value, serverSimulationDistance)
            if (field == realValue) {
                return
            }
            field = realValue
            session.events.fire(SimulationDistanceChangeEvent(session, realValue))
            particleViewDistance = minOf(realValue, session.profiles.particle.viewDistance)
        }

    var particleViewDistance = session.profiles.particle.viewDistance
        set(value) {
            val realValue = minOf(value, simulationDistance)
            if (field == realValue) {
                return
            }
            field = realValue
            session.events.fire(ParticleViewDistanceChangeEvent(session, realValue))
        }

    @Synchronized
    open fun updateServerDistance() = Unit
}
