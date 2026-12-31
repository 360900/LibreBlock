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

package org.libreblock.data.entities.entities.properties

import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.observer.set.SetObserver.Companion.observedSet
import org.libreblock.data.entities.Poses
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.Mob
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import java.util.*

class EntityAttachment(
    private val entity: Entity,
) {
    private val passengerSet: MutableSet<Entity> = Collections.synchronizedSet(LinkedHashSet())

    /** Direct passengers in mount order (entity/interpolation-tracking 19). */
    val passengers: MutableSet<Entity> by observedSet(passengerSet)

    private var _vehicle: Entity? = null // previous vehicle (used for detaching entities)
    var vehicle: Entity? by observed(null)

    var attached: Entity? by observed(null) // TODO: Not changeable for e.g. FireworkRocketEntity

    /** Leash holder id from a leash link packet, cleared once it resolves (entity/client-entities 56). */
    var leashHolderId = 0

    var boardingCooldown = 0

    fun link(holder: Int) {
        leashHolderId = holder
        attached = null
        entity.onLeashData()
    }

    val leashHolder: Entity?
        get() {
            if (leashHolderId != 0) entity.session.world.entities[leashHolderId]?.let {
                attached = it
                leashHolderId = 0
            }
            return attached
        }


    init {
        this::vehicle.observe(this) {
            val previous = _vehicle
            previous?.attachment?.passengers?.remove(entity)
            it?.attachment?.passengers?.add(entity)
            _vehicle = it
            if (previous != null && it == null) entity.onDismount(previous)
        }
    }

    fun hasPassenger(target: Entity): Boolean = synchronized(passengerSet) { target in passengerSet }

    fun hasIndirectPassenger(target: Entity): Boolean {
        var current: Entity? = target.attachment.vehicle
        while (current != null) {
            if (current === entity) return true
            current = current.attachment.vehicle
        }
        return false
    }

    fun getRootVehicle(): Entity? {
        var vehicle = this.vehicle ?: return null
        while (true) {
            vehicle = vehicle.attachment.vehicle ?: break
        }
        return vehicle
    }

    val passengerList: List<Entity> get() = synchronized(passengerSet) { passengerSet.toList() }

    val firstPassenger: Entity? get() = synchronized(passengerSet) { passengerSet.firstOrNull() }

    fun indexOf(passenger: Entity) = synchronized(passengerSet) { passengerSet.indexOf(passenger) }

    fun dismount() {
        vehicle = null
    }

    /** Ejects the direct passengers, last first (entity/interpolation-tracking 19b). */
    fun eject() {
        for (passenger in passengerList.asReversed()) {
            passenger.attachment.dismount()
            passenger.attachment.boardingCooldown = if (passenger is LocalPlayerEntity) 0 else BOARDING_COOLDOWN
        }
    }

    /** Forced client mount (entity/interpolation-tracking 19c); false when the vehicle is refused. */
    fun mount(vehicle: Entity): Boolean {
        val target = entity.redirectMount(vehicle)
        if (target === this.vehicle) return false
        if (!target.acceptsPassengers || target === entity || target.isPassengerOf(entity)) return false
        entity.data[Entity.POSE_DATA] = Poses.STANDING
        dismount()
        if (entity is Mob) link(0)
        this.vehicle = target
        target.onPassengerMount(entity)
        entity.onMount(target)
        return true
    }

    companion object {
        const val BOARDING_COOLDOWN = 60
    }
}
