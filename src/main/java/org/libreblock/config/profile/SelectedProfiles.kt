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

import de.bixilon.kutil.observer.DataObserver.Companion.observed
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
    var account: AccountProfile by observed(account)
        private set
    var particle: ParticleProfile by observed(particle)
        private set
    var audio: AudioProfile by observed(audio)
        private set
    var entity: EntityProfile by observed(entity)
        private set
    var resources: ResourcesProfile by observed(resources)
        private set
    var rendering: RenderingProfile by observed(rendering)
        private set
    var block: BlockProfile by observed(block)
        private set
    var session: SessionProfile by observed(session)
        private set
    var gui: GUIProfile by observed(gui)
        private set
    var controls: ControlsProfile by observed(controls)
        private set
    var other: OtherProfile by observed(other)
        private set

    init {
        if (overrides.isNotEmpty()) synchronized(PINNED) { PINNED += this }
    }

    fun overriding(overrides: Map<ProfileType<*>, String>): SelectedProfiles = SelectedProfiles(
        overrides = overrides,
        eros = eros,
        account = overrides[AccountProfile]?.let { AccountProfileManager[it] } ?: account,
        particle = overrides[ParticleProfile]?.let { ParticleProfileManager[it] } ?: particle,
        audio = overrides[AudioProfile]?.let { AudioProfileManager[it] } ?: audio,
        entity = overrides[EntityProfile]?.let { EntityProfileManager[it] } ?: entity,
        resources = overrides[ResourcesProfile]?.let { ResourcesProfileManager[it] } ?: resources,
        rendering = overrides[RenderingProfile]?.let { RenderingProfileManager[it] } ?: rendering,
        block = overrides[BlockProfile]?.let { BlockProfileManager[it] } ?: block,
        session = overrides[SessionProfile]?.let { SessionProfileManager[it] } ?: session,
        gui = overrides[GUIProfile]?.let { GUIProfileManager[it] } ?: gui,
        controls = overrides[ControlsProfile]?.let { ControlsProfileManager[it] } ?: controls,
        other = overrides[OtherProfile]?.let { OtherProfileManager[it] } ?: other,
    )

    /** Takes the profile that has the pinned name of [manager] now. */
    private fun resolve(manager: StorageProfileManager<*>) {
        when (val profile = manager[overrides[manager.type] ?: return] ?: return) {
            is AccountProfile -> account = profile
            is ParticleProfile -> particle = profile
            is AudioProfile -> audio = profile
            is EntityProfile -> entity = profile
            is ResourcesProfile -> resources = profile
            is RenderingProfile -> rendering = profile
            is BlockProfile -> block = profile
            is SessionProfile -> session = profile
            is GUIProfile -> gui = profile
            is ControlsProfile -> controls = profile
            is OtherProfile -> other = profile
        }
    }

    companion object {
        /** Those with overrides, as long as something uses them. */
        private val PINNED: MutableSet<SelectedProfiles> = Collections.newSetFromMap(WeakHashMap())

        /** Two profiles of [manager] changed places: what is pinned to a name follows the name, not the object. */
        fun resolve(manager: StorageProfileManager<*>) {
            for (profiles in synchronized(PINNED) { PINNED.toList() }) profiles.resolve(manager)
        }
    }
}
