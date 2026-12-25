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

object ProfileTestUtil {

    private fun createResources(): ResourcesProfile {
        val profile = ResourcesProfile()
        profile.assets.defaultResourcePack = false // a download: the tests must not depend on it
        profile.verify = false  // this just slows down the process, the pipeline will fail no matter what if anything is corrupted
        return profile
    }

    fun createProfiles(): SelectedProfiles {
        return SelectedProfiles(
            eros = ErosProfile(),
            account = AccountProfile(),
            particle = ParticleProfile(),
            audio = AudioProfile(),
            entity = EntityProfile(),
            resources = createResources(),
            rendering = RenderingProfile(),
            block = BlockProfile(),
            session = SessionProfile(),
            gui = GUIProfile(),
            controls = ControlsProfile(),
            other = OtherProfile(),
        )
    }

    /** Selects new profiles, as the boot does: something that joins without a client takes these. */
    fun select() {
        ErosProfileManager.selected = ErosProfile()
        AccountProfileManager.selected = AccountProfile()
        ParticleProfileManager.selected = ParticleProfile()
        AudioProfileManager.selected = AudioProfile()
        EntityProfileManager.selected = EntityProfile()
        ResourcesProfileManager.selected = ResourcesProfile()
        RenderingProfileManager.selected = RenderingProfile()
        BlockProfileManager.selected = BlockProfile()
        SessionProfileManager.selected = SessionProfile()
        GUIProfileManager.selected = GUIProfile()
        ControlsProfileManager.selected = ControlsProfile()
        OtherProfileManager.selected = OtherProfile()
    }
}
