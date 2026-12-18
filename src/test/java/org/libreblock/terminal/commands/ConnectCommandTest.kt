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

package org.libreblock.terminal.commands

import org.junit.jupiter.api.Test
import org.libreblock.commands.nodes.RootNode
import org.libreblock.commands.stack.CommandStack
import org.libreblock.commands.stack.print.StringPrintTarget
import org.libreblock.commands.util.CommandReader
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
import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.data.registries.fallback.FallbackRegistries
import org.libreblock.datafixer.DataFixer
import org.libreblock.gui.rendering.RenderingOptions
import org.libreblock.modding.event.events.session.play.PlaySessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.libreblock.terminal.cli.CLI
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ConnectCommandTest {

    @Test
    fun `connect keeps the typed address for the handshake`() {
        if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        if (Versions[VersionLoader.VANILLA] == null) {
            VersionLoader.load(null)
            FallbackRegistries.load()
        }
        DataFixer.load()
        val account = OfflineAccount("Tester", null)
        val profile = AccountProfile().apply {
            entries[account.id] = account
            selected = account
        }
        val previousSession = CLI.session
        val previousRendering = RenderingOptions.disabled
        ErosProfileManager.selected = ErosProfile()
        AccountProfileManager.selected = profile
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
        RenderingOptions.disabled = true
        val versionName = VersionLoader.VANILLA
        val typed = "id@127.0.0.1:25566?x=1"
        val created = CountDownLatch(1)
        var connection: NetworkConnection? = null
        val listener = GlobalEventMaster.listen<PlaySessionCreateEvent> { event ->
            val network = event.session.connection as? NetworkConnection ?: return@listen
            connection = network
            // Stop the starter before it loads assets or opens a socket.
            event.session.terminate()
            created.countDown()
        }
        try {
            val print = StringPrintTarget()
            RootNode().addChild(ConnectCommand.node).execute(CommandReader("connect \"$typed\" \"$versionName\""), CommandStack(print = print))
            assertTrue(created.await(30, TimeUnit.SECONDS), "connect command did not create a session")

            val network = connection!!
            assertEquals(typed, network.serverAddress)
            assertEquals("127.0.0.1", network.address.hostname)
            assertEquals(25566, network.address.port)
            assertEquals(778, network.serverProtocol)
            assertTrue(print.toString().contains("Connecting to "))
        } finally {
            GlobalEventMaster.unregister(listener)
            RenderingOptions.disabled = previousRendering
            CLI.session = previousSession
        }
    }
}
