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

package org.libreblock.protocol.network.session.play.channel.vanila

import de.bixilon.kutil.unsafe.UnsafeUtil
import org.junit.jupiter.api.Test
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
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.channel.vanila.BrandHandler.clientBrand
import kotlin.test.assertEquals

internal class BrandHandlerTest {

    private fun session(): Pair<PlaySession, SelectedProfiles> {
        val session = UnsafeUtil.UNSAFE.allocateInstance(PlaySession::class.java) as PlaySession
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
        PlaySession::class.java.getDeclaredField("profiles").apply { isAccessible = true }.set(session, profiles)
        return session to profiles
    }

    @Test
    fun `the default client brand is libreblock and fake brand reports vanilla`() {
        val (session, profiles) = session()
        assertEquals(BrandHandler.LIBREBLOCK, session.clientBrand)
        profiles.session.fakeBrand = true
        assertEquals(BrandHandler.VANILLA, session.clientBrand)
    }
}
