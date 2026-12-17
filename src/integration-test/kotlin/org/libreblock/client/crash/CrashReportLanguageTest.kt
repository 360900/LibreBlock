/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.client.crash

import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.LibreBlockSIT
import org.libreblock.assets.AssetsLoader
import org.libreblock.client.Client
import org.libreblock.client.ClientStates
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.properties.LibreBlockPropertiesLoader
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager
import org.testng.Assert.assertEquals
import org.testng.annotations.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

/** The crash report's `Current Language` follows the language selected for the active session. */
@Test(groups = ["rendering"], singleThreaded = true)
class CrashReportLanguageTest {
    fun `crash report current language is session-backed`() {
        LibreBlockSIT.setup()
        LibreBlockPropertiesLoader.load()
        IntegratedLanguage.load("en_us")
        val profiles = createProfiles()
        profiles.eros.general.language = "en_us"
        profiles.session.language = "de_de"
        val client = Client(profiles)
        try {
            client.start(audio = false, assets = false)
            val session = createSession()
            PlaySession::class.java.getDeclaredField("profiles").apply { isAccessible = true }.set(session, profiles)
            PlaySession::class.java.getDeclaredField("settingsManager").apply { isAccessible = true }.set(session, ClientSettingsManager(session))
            session::assets.forceSet(AssetsLoader.create(profiles.resources, session.version))
            session.assets.load()
            session::error.forceSet(DataObserver(null))
            session.features = setOf(minecraft("vanilla"))
            session.state = PlaySessionStates.LOADING
            client.connect({ session }, starter = {})
            session.state = PlaySessionStates.PLAYING
            awaitState(client, ClientStates.PLAYING)

            val section = CrashReportSection("System Details")
            ClientCrashes.clientDetails(section, client)
            assertEquals(section["Current Language"], "de_de")

            profiles.session.language = null
            val fallback = CrashReportSection("System Details")
            ClientCrashes.clientDetails(fallback, client)
            assertEquals(fallback["Current Language"], "en_us")
        } finally {
            client.stop()
        }
    }

    private fun awaitState(client: Client, state: ClientStates) {
        val timeout = TimeSource.Monotonic.markNow() + 30.seconds
        while (client.state != state) {
            check(!timeout.hasPassedNow()) { "Timed out waiting for $state, got ${client.state}" }
            Thread.sleep(20)
        }
    }
}
