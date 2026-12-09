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

class SelectedProfiles(
    overrides: Map<ProfileType<*>, String> = emptyMap(),
    val eros: ErosProfile = ErosProfileManager.selected,
    val account: AccountProfile = overrides[AccountProfile]?.let { AccountProfileManager[it] } ?: AccountProfileManager.selected,
    val particle: ParticleProfile = overrides[ParticleProfile]?.let { ParticleProfileManager[it] } ?: ParticleProfileManager.selected,
    val audio: AudioProfile = overrides[AudioProfile]?.let { AudioProfileManager[it] } ?: AudioProfileManager.selected,
    val entity: EntityProfile = overrides[EntityProfile]?.let { EntityProfileManager[it] } ?: EntityProfileManager.selected,
    val resources: ResourcesProfile = overrides[ResourcesProfile]?.let { ResourcesProfileManager[it] } ?: ResourcesProfileManager.selected,
    val rendering: RenderingProfile = overrides[RenderingProfile]?.let { RenderingProfileManager[it] } ?: RenderingProfileManager.selected,
    val block: BlockProfile = overrides[BlockProfile]?.let { BlockProfileManager[it] } ?: BlockProfileManager.selected,
    val session: SessionProfile = overrides[SessionProfile]?.let { SessionProfileManager[it] } ?: SessionProfileManager.selected,
    val gui: GUIProfile = overrides[GUIProfile]?.let { GUIProfileManager[it] } ?: GUIProfileManager.selected,
    val controls: ControlsProfile = overrides[ControlsProfile]?.let { ControlsProfileManager[it] } ?: ControlsProfileManager.selected,
    val other: OtherProfile = overrides[OtherProfile]?.let { OtherProfileManager[it] } ?: OtherProfileManager.selected,
) {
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
}
