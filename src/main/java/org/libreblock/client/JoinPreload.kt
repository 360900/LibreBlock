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

package org.libreblock.client

import org.libreblock.client.resourcepack.PackService
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.SessionPreload
import org.libreblock.protocol.versions.Version

/**
 * What every join needs whatever the server is, loaded while a menu is open. The next session takes it over, so a session that plays holds nothing twice.
 * It only fits the settings and the packs it was made with, which [packs] reads.
 */
class JoinPreload(private val packs: (ResourcesProfile) -> Any = PackService::state, private val create: (SelectedProfiles, Version) -> SessionPreload) {
    private class Idle(val key: Key, val preload: SessionPreload)

    @Volatile
    private var idle: Idle? = null
    private var stopped = false

    /** Loads for the next join, unless that is done already. */
    fun prepare(profiles: SelectedProfiles, version: Version) {
        val key = key(profiles, version)
        synchronized(this) {
            if (stopped || idle?.key == key) return
            clear()
            idle = Idle(key, create(profiles, version))
        }
    }

    /** Loads for the next join and waits for what the packs can break; the reason if they did, and nothing is kept then. */
    fun check(profiles: SelectedProfiles, version: Version): Throwable? {
        prepare(profiles, version)
        val preload = synchronized(this) { idle?.preload } ?: return null
        val failure = preload.packFailure() ?: return null
        synchronized(this) { if (idle?.preload === preload) clear() }
        return failure
    }

    /**
     * The preload of a join that starts now, which owns it: the one of [prepare] if it still fits, else a new one that loads while the connection is made.
     * What could not be downloaded is tried again with every join, so one that lacks something is not handed out; a new one just tried.
     */
    fun take(profiles: SelectedProfiles, version: Version): SessionPreload {
        val key = key(profiles, version)
        synchronized(this) {
            val idle = this.idle
            if (idle != null && idle.key == key && !idle.preload.incomplete) {
                this.idle = null
                return idle.preload
            }
            clear()
            return create(profiles, version)
        }
    }

    /** The atlases of the next join, which stay here; without the lock, which is held while they are started. */
    fun earlyAtlases() = idle?.preload?.earlyAtlases()

    /** Gives the memory back. */
    @Synchronized
    fun clear() {
        idle?.preload?.close()
        idle = null
    }

    /** Gives the memory back at once: also what a build of the atlases that still runs holds. */
    fun release() {
        val dropped = synchronized(this) { idle?.preload.also { clear() } }
        dropped?.awaitBuild()
    }

    /** Nothing is loaded ahead any more; a join still gets its own with [take]. */
    @Synchronized
    fun stop() {
        stopped = true
        clear()
    }

    private fun key(profiles: SelectedProfiles, version: Version) = Key(profiles.resources, version, packs(profiles.resources))

    /** The settings and packs the assets are created with. */
    private data class Key(val profile: Any, val version: Version, val settings: List<Any?>, val packs: Any) {
        constructor(profile: ResourcesProfile, version: Version, packs: Any) : this(Identity(profile), version, profile.assets.let {
            listOf(profile.verify, it.disableJarAssets, it.disableIndexAssets, it.defaultResourcePack, it.defaultSounds, it.vanillaSounds, it.indexAssetsTypes.toSet(), it.packFormat)
        }, packs)
    }

    private class Identity(private val value: Any) {
        override fun equals(other: Any?) = other is Identity && other.value === value
        override fun hashCode() = System.identityHashCode(value)
    }

    companion object {

        /** The session [create] makes with a preload of [preloads], which is closed when that fails */
        inline fun join(preloads: JoinPreload?, profiles: SelectedProfiles, version: Version, create: (SessionPreload?) -> PlaySession): PlaySession {
            val preload = preloads?.take(profiles, version)
            try {
                return create(preload)
            } catch (error: Throwable) {
                preload?.close()
                throw error
            }
        }
    }
}
