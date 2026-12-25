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

package org.libreblock.terminal.arguments.connect

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.parse
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import org.libreblock.LibreBlockSIT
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
import org.libreblock.config.profile.profiles.particle.ParticleProfile
import org.libreblock.config.profile.profiles.particle.ParticleProfileManager
import org.libreblock.config.profile.profiles.rendering.RenderingProfile
import org.libreblock.config.profile.profiles.rendering.RenderingProfileManager
import org.libreblock.config.profile.profiles.resources.ResourcesProfile
import org.libreblock.config.profile.profiles.resources.ResourcesProfileManager
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.config.profile.profiles.session.SessionProfileManager
import org.libreblock.config.profile.profiles.other.OtherProfile
import org.libreblock.config.profile.profiles.other.OtherProfileManager
import org.libreblock.data.accounts.types.offline.OfflineAccount
import org.libreblock.modding.event.events.session.status.StatusSessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.versions.VersionLoader
import org.libreblock.protocol.versions.Versions
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertTrue
import org.testng.Assert.expectThrows
import org.testng.annotations.BeforeMethod
import org.testng.annotations.Test
import java.net.ConnectException
import java.net.InetAddress
import java.net.ServerSocket
import java.nio.channels.ClosedChannelException

@Test(groups = ["network"])
class ConnectArgumentTest {

    @BeforeMethod
    fun setup() {
        LibreBlockSIT.setup()
        selectProfiles()
    }

    private class Command : CliktCommand() {
        val connect by ConnectArgument()
        override fun run() = Unit
    }

    /** The error of a join to [port] when the listeners of the failed ping are slow. */
    private fun failure(port: Int): Throwable {
        val address = "127.0.0.1:$port"
        val listener = GlobalEventMaster.listen<StatusSessionCreateEvent> {
            if (it.session.hostname == address) it.session::error.observe(this) { error -> if (error != null) Thread.sleep(300) }
        }
        try {
            val command = Command().apply { parse(listOf("--address", address)) }
            return expectThrows(Throwable::class.java) { command.connect.create(Versions.AUTOMATIC, OfflineAccount("Tester", null)) }
        } finally {
            GlobalEventMaster.unregister(listener)
        }
    }

    fun `a server that closes the version ping is reported as closed`() {
        ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { socket ->
            val thread = Thread({ runCatching { socket.accept().use { it.getInputStream().read() } } }, "Fake closing server").apply { isDaemon = true; start() }
            val error = failure(socket.localPort)
            assertTrue(error is ClosedChannelException || error.cause is ClosedChannelException, "$error")
            thread.join(1000)
        }
    }

    fun `a server that refuses the version ping is reported as refused`() {
        val port = ServerSocket(0, 50, InetAddress.getLoopbackAddress()).use { it.localPort }
        val error = failure(port)
        assertTrue(generateSequence(error) { it.cause }.any { it is ConnectException }, "$error")
    }

    fun `a release chosen by hand is joined through the translation`() {
        val command = Command().apply { parse(listOf("--address", "127.0.0.1:25999")) }
        for ((name, protocol) in mapOf("1.8.9" to 47, "1.20.4" to 765, VersionLoader.VANILLA to 778)) {
            val session = command.connect.create(command.connect.version(name)!!, OfflineAccount("Tester", null))
            assertEquals((session.connection as NetworkConnection).serverProtocol, protocol, name)
            assertEquals(session.version.name, VersionLoader.VANILLA)
            assertEquals(session.server!!.protocol, protocol)
        }
        assertNull(command.connect.version("1.7.10"))
        assertNull(command.connect.version("nope"))
    }

    companion object {

        /** A join by address takes every selected profile. */
        fun selectProfiles() {
            OtherProfileManager.selected = OtherProfile()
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
        }
    }
}
