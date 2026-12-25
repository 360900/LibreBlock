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

package org.libreblock.protocol.network.session.play

import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.local.LocalConnection
import org.libreblock.modding.event.events.loading.RegistriesLoadEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.loader.ModOptions
import org.libreblock.protocol.versions.Versions
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.annotations.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

@Test(groups = ["session"])
class SessionWithoutAssetsTest {

    fun `a session given up before it loaded its assets has none to release`() {
        PlaySession::class.java.allocate().releaseAssets()
        PlaySession::class.java.allocate().apply { releaseAssets() }.onDetached()
    }

    fun `a session that ends while it loads does not load everything itself`() {
        LibreBlockSIT.setup()
        val profiles = createProfiles()
        val version = Versions["26.4"]!!
        val ended = CountDownLatch(1)
        val loadAssets = {
            check(ended.await(30, TimeUnit.SECONDS)) { "The session did not end" }
            AssetsLoader.createIntegrated(profiles.resources, version)
        }
        val preload = SessionPreload(profiles, version, { throw UnsupportedOperationException() }, loadAssets).start()
        val session = PlaySession(LocalConnection({ error("unexpected connect") }, { error("unexpected connect") }), TestAccount, version, profiles, preload = preload)
        session.events.listen<RegistriesLoadEvent> {
            if (it.state != RegistriesLoadEvent.States.PRE) return@listen
            session.terminate()
            ended.countDown()
        }
        val disabled = ModOptions.disabled
        ModOptions.disabled = true // nothing loads mods here, which the session would wait for
        try {
            session.connect()
        } finally {
            ModOptions.disabled = disabled
        }
        assertTrue(session.closed)
        assertNull(session.error)
        assertNull(session.registries.parent)
        assertNull(session.assetsOrNull)
    }
}
