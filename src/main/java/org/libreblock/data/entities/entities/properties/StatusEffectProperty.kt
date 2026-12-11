/*
 * LibreBlock
 * Copyright (C) 2020-2022 Moritz Zwerger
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

import de.bixilon.kutil.collections.CollectionUtil.lockMapOf
import de.bixilon.kutil.collections.map.LockMap
import org.libreblock.data.Tickable
import org.libreblock.data.entities.StatusEffectInstance
import org.libreblock.data.registries.effects.StatusEffectType

class StatusEffectProperty : Tickable {
    private val effects: LockMap<StatusEffectType, StatusEffectInstance> = lockMapOf()

    /** Countdown and blend update; entries are never removed here (entity/effects 9). */
    override fun tick() {
        effects.lock.acquire()
        for (instance in effects.unsafe.values) instance.tick()
        effects.lock.release()
    }

    /** Adds or replaces an entry; a replaced entry hands over its blend factor (entity/effects 6). */
    fun add(instance: StatusEffectInstance, blend: Boolean = false) {
        effects.lock.lock()
        instance.start(blend, effects.unsafe[instance.type])
        effects.unsafe[instance.type] = instance
        effects.lock.unlock()
    }

    operator fun plusAssign(instance: StatusEffectInstance) = add(instance)

    fun remove(effect: StatusEffectType): StatusEffectInstance? {
        return this.effects.remove(effect)
    }

    operator fun minusAssign(effect: StatusEffectType) {
        remove(effect)
    }

    fun clear() = effects.clear()

    fun values(): List<StatusEffectInstance> = effects.values.toList()

    operator fun get(effect: StatusEffectType?): StatusEffectInstance? {
        return effects[effect]
    }

    operator fun contains(effect: StatusEffectType?): Boolean {
        return effect in this.effects
    }
}
