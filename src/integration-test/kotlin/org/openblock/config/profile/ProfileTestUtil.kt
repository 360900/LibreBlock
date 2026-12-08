/*
 * OpenBlock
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

package org.openblock.config.profile

import org.openblock.assets.minecraft.index.IndexAssetsType
import org.openblock.config.profile.profiles.account.AccountProfile
import org.openblock.config.profile.profiles.audio.AudioProfile
import org.openblock.config.profile.profiles.block.BlockProfile
import org.openblock.config.profile.profiles.controls.ControlsProfile
import org.openblock.config.profile.profiles.entity.EntityProfile
import org.openblock.config.profile.profiles.eros.ErosProfile
import org.openblock.config.profile.profiles.gui.GUIProfile
import org.openblock.config.profile.profiles.other.OtherProfile
import org.openblock.config.profile.profiles.particle.ParticleProfile
import org.openblock.config.profile.profiles.rendering.RenderingProfile
import org.openblock.config.profile.profiles.resources.ResourcesProfile
import org.openblock.config.profile.profiles.session.SessionProfile

object ProfileTestUtil {

    private fun createResources(): ResourcesProfile {
        val profile = ResourcesProfile()
        profile.assets.indexAssetsTypes -= IndexAssetsType.SOUNDS // we can't play them anyways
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
}
