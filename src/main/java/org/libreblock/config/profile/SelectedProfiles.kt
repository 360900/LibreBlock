/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.config.profile

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.observer.DataObserver
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.account.AccountProfileManager
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.config.profile.profiles.audio.AudioProfileManager
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.block.BlockProfileManager
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfileManager
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.config.profile.profiles.entity.EntityProfileManager
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.eros.ErosProfileManager
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.gui.GUIProfileManager
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfileManager
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfileManager
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfileManager
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.config.profile.profiles.session.SessionProfileManager
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.Collections
import java.util.WeakHashMap

/** The profiles something uses, those that [overrides] pins to a name in place of the selected ones. */
class SelectedProfiles(
    private val overrides: Map<ProfileType<*>, String> = emptyMap(),
    val eros: ErosProfile = ErosProfileManager.selected,
    account: AccountProfile = overrides[AccountProfile]?.let { AccountProfileManager[it] } ?: AccountProfileManager.selected,
    particle: ParticleProfile = overrides[ParticleProfile]?.let { ParticleProfileManager[it] } ?: ParticleProfileManager.selected,
    audio: AudioProfile = overrides[AudioProfile]?.let { AudioProfileManager[it] } ?: AudioProfileManager.selected,
    entity: EntityProfile = overrides[EntityProfile]?.let { EntityProfileManager[it] } ?: EntityProfileManager.selected,
    resources: ResourcesProfile = overrides[ResourcesProfile]?.let { ResourcesProfileManager[it] } ?: ResourcesProfileManager.selected,
    rendering: RenderingProfile = overrides[RenderingProfile]?.let { RenderingProfileManager[it] } ?: RenderingProfileManager.selected,
    block: BlockProfile = overrides[BlockProfile]?.let { BlockProfileManager[it] } ?: BlockProfileManager.selected,
    session: SessionProfile = overrides[SessionProfile]?.let { SessionProfileManager[it] } ?: SessionProfileManager.selected,
    gui: GUIProfile = overrides[GUIProfile]?.let { GUIProfileManager[it] } ?: GUIProfileManager.selected,
    controls: ControlsProfile = overrides[ControlsProfile]?.let { ControlsProfileManager[it] } ?: ControlsProfileManager.selected,
    other: OtherProfile = overrides[OtherProfile]?.let { OtherProfileManager[it] } ?: OtherProfileManager.selected,
) {
    private val pins: MutableMap<ProfileType<*>, Pin<*>> = HashMap()

    val account: AccountProfile by pin(AccountProfile, account)
    val particle: ParticleProfile by pin(ParticleProfile, particle)
    val audio: AudioProfile by pin(AudioProfile, audio)
    val entity: EntityProfile by pin(EntityProfile, entity)
    val resources: ResourcesProfile by pin(ResourcesProfile, resources)
    val rendering: RenderingProfile by pin(RenderingProfile, rendering)
    val block: BlockProfile by pin(BlockProfile, block)
    val session: SessionProfile by pin(SessionProfile, session)
    val gui: GUIProfile by pin(GUIProfile, gui)
    val controls: ControlsProfile by pin(ControlsProfile, controls)
    val other: OtherProfile by pin(OtherProfile, other)

    val all: List<Profile> get() = listOf(eros, account, particle, audio, entity, resources, rendering, block, session, gui, controls, other)

    init {
        if (overrides.isNotEmpty()) synchronized(PINNED) { PINNED += this }
    }

    fun overriding(overrides: Map<ProfileType<*>, String>): SelectedProfiles = SelectedProfiles(
        overrides = overrides,
        eros = eros,
        account = overridden(overrides, AccountProfileManager) ?: account,
        particle = overridden(overrides, ParticleProfileManager) ?: particle,
        audio = overridden(overrides, AudioProfileManager) ?: audio,
        entity = overridden(overrides, EntityProfileManager) ?: entity,
        resources = overridden(overrides, ResourcesProfileManager) ?: resources,
        rendering = overridden(overrides, RenderingProfileManager) ?: rendering,
        block = overridden(overrides, BlockProfileManager) ?: block,
        session = overridden(overrides, SessionProfileManager) ?: session,
        gui = overridden(overrides, GUIProfileManager) ?: gui,
        controls = overridden(overrides, ControlsProfileManager) ?: controls,
        other = overridden(overrides, OtherProfileManager) ?: other,
    )

    private fun <P : Profile> overridden(overrides: Map<ProfileType<*>, String>, manager: StorageProfileManager<P>): P? {
        val name = overrides[manager.type] ?: return null
        manager[name]?.let { return it }
        Log.log(LogMessageType.PROFILES, LogLevels.WARN) { "The ${manager.identifier.path} profile $name for connections does not exist, using the selected one" }
        return null
    }

    private fun <P : Profile> pin(type: ProfileType<P>, profile: P) = Pin(profile).also { pins[type] = it }

    /** Points at the profile that has the pinned name of [manager] once [a] and [b] changed places. */
    private fun <P : Profile> move(manager: StorageProfileManager<P>, a: P, b: P): Pin<P>? {
        val profile = when (val named = manager[overrides[manager.type] ?: return null] ?: return null) {
            a -> b
            b -> a
            else -> named
        }
        return pins[manager.type]?.unsafeCast<Pin<P>>()?.takeIf { it.move(profile) }
    }

    /** A profile that can be replaced before its observers hear of it. */
    private class Pin<P : Profile>(profile: P) : DataObserver<P>(profile) {
        fun move(profile: P): Boolean {
            if (value === profile) return false
            value = profile
            return true
        }

        fun fire() {
            lock.lock()
            try {
                unsafeSet(value)
            } finally {
                lock.unlock()
            }
        }
    }

    companion object {
        /** Those with overrides, as long as something uses them. */
        private val PINNED: MutableSet<SelectedProfiles> = Collections.newSetFromMap(WeakHashMap())

        /**
         * Runs [exchange], in which [a] and [b] of [manager] change places: what is pinned to a name follows the name, not the object.
         * It points at the other object before the first value changes, and its observers hear of it once, when all have.
         */
        fun <P : Profile> exchange(manager: StorageProfileManager<P>, a: P, b: P, exchange: () -> Unit) {
            val moved = synchronized(PINNED) { PINNED.toList() }.mapNotNull { it.move(manager, a, b) }
            try {
                exchange()
            } finally {
                for (pin in moved) pin.fire()
            }
        }
    }
}
