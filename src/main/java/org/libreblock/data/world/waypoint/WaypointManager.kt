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

package org.libreblock.data.world.waypoint

import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.protocol.packets.s2c.play.world.WaypointS2CP
import java.util.concurrent.ConcurrentHashMap

/** Waypoints tracked for the locator bar, keyed by identity (spec world/waypoints statements 4 and 5). */
class WaypointManager {
    private val waypoints: MutableMap<Any, Waypoint> = ConcurrentHashMap()

    val empty get() = waypoints.isEmpty()

    operator fun get(identity: Any) = waypoints[identity]

    fun track(waypoint: Waypoint) {
        waypoints[waypoint.identity] = waypoint
    }

    fun untrack(identity: Any) {
        waypoints.remove(identity)
    }

    /** Replaces only the spatial data of a present waypoint of the same, non-empty kind. */
    fun update(identity: Any, data: WaypointS2CP.Data) {
        waypoints.computeIfPresent(identity) { _, waypoint ->
            if (waypoint.data == WaypointS2CP.Data.Empty || waypoint.data::class != data::class) waypoint else waypoint.copy(data = data)
        }
    }

    fun clear() = waypoints.clear()

    fun values(): List<Waypoint> = waypoints.values.toList()

    data class Waypoint(
        val identity: Any,
        val style: ResourceLocation,
        val color: Int?,
        val data: WaypointS2CP.Data,
    )
}
