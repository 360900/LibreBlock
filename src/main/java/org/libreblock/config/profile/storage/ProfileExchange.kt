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

package org.libreblock.config.profile.storage

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.collections.map.LockMap
import de.bixilon.kutil.observer.list.ListObserver
import de.bixilon.kutil.observer.map.MapObserver
import de.bixilon.kutil.observer.set.SetObserver
import org.libreblock.config.profile.delegate.AbstractProfileDelegate
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.lang.reflect.Modifier

/** Swaps the values of two profiles of one type: what holds or observes one of them sees the other's settings as changes. */
object ProfileExchange {
    private const val PACKAGE = "org.libreblock.config.profile."

    /** A value in a list or map of a profile that saves the profile it is in when it changes. */
    interface Member {
        fun moveTo(profile: Profile)
    }

    fun exchange(a: Profile, b: Profile) {
        val changes: MutableList<() -> Unit> = mutableListOf()
        collect(a, b, changes)
        for (change in changes) try { // values that follow others are read before one of them changes
            change()
        } catch (error: Throwable) { // the others still change places
            Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "Can not exchange a value of $a and $b: $error" }
        }
    }

    private fun collect(a: Any, b: Any, changes: MutableList<() -> Unit>) {
        check(a.javaClass === b.javaClass) { "Can not exchange ${a.javaClass} with ${b.javaClass}" }
        var type: Class<*>? = a.javaClass
        while (type != null && type != Any::class.java) {
            for (field in type.declaredFields) {
                if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive || field.type.isEnum) continue
                if (!field.type.name.startsWith(PACKAGE)) continue
                field.isAccessible = true
                val first = field[a] ?: continue
                val second = field[b] ?: continue
                when (first) {
                    is Profile, is ProfileStorage -> continue
                    is AbstractProfileDelegate<*> -> delegate(first.unsafeCast(), second.unsafeCast(), changes)
                    else -> collect(first, second, changes)
                }
            }
            type = type.superclass
        }
    }

    private fun delegate(a: AbstractProfileDelegate<Any?>, b: AbstractProfileDelegate<Any?>, changes: MutableList<() -> Unit>) {
        val first = value(a, b.profile)
        val second = value(b, a.profile)
        changes += { move(second, a.profile); a.set(second) }
        changes += { move(first, b.profile); b.set(first) }
    }

    /** The value of [delegate] for the profile [next]; a container is copied, as setting it replaces what is in the observed one. */
    private fun value(delegate: AbstractProfileDelegate<Any?>, next: Profile): Any? {
        val value = delegate.get()
        return when (delegate) {
            is MapObserver<*, *> -> LockMap(LinkedHashMap(value.unsafeCast<Map<Any?, Any?>>()), next.lock)
            is ListObserver<*> -> ArrayList(value.unsafeCast<List<Any?>>())
            is SetObserver<*> -> LinkedHashSet(value.unsafeCast<Set<Any?>>())
            else -> value
        }
    }

    private fun move(value: Any?, profile: Profile) {
        when (value) {
            is Member -> value.moveTo(profile)
            is Map<*, *> -> for (member in value.values) if (member is Member) member.moveTo(profile)
            is Collection<*> -> for (member in value) if (member is Member) member.moveTo(profile)
        }
    }
}
