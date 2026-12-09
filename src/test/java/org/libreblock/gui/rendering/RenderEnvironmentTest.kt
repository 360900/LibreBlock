/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering

import de.bixilon.kutil.reflection.ReflectionUtil.field
import de.bixilon.kutil.unsafe.UnsafeUtil
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.profiles.account.AccountProfile
import org.libreblock.config.profile.profiles.audio.AudioProfile
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.entity.EntityProfile
import org.libreblock.config.profile.profiles.eros.ErosProfile
import org.libreblock.config.profile.profiles.gui.GUIProfile
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.session.play.PlaySession
import kotlin.test.Test
import kotlin.test.assertSame

class RenderEnvironmentTest {

    @Test
    fun `reads values from session`() {
        val profiles = SelectedProfiles(
            eros = ErosProfile(),
            account = AccountProfile(),
            particle = ParticleProfile(),
            audio = AudioProfile(),
            entity = EntityProfile(),
            resources = ResourcesProfile(),
            rendering = RenderingProfile(),
            block = BlockProfile(),
            session = SessionProfile(),
            gui = GUIProfile(),
            controls = ControlsProfile(),
            other = OtherProfile(),
        )
        val assets = SessionAssetsManager(AssetsManagerProperties(PackProperties(5)))
        val account = OfflineAccount("test", null)
        val events = EventMaster()

        val session = UnsafeUtil.UNSAFE.allocateInstance(PlaySession::class.java) as PlaySession
        PlaySession::profiles.field.set(session, profiles)
        PlaySession::assets.field.set(session, assets)
        PlaySession::account.field.set(session, account)
        PlaySession::events.field.set(session, events)

        val environment = RenderEnvironment.from(session)

        assertSame(profiles, environment.profiles)
        assertSame(assets, environment.assets)
        assertSame(account, environment.account)
        assertSame(events, environment.events)
    }
}
