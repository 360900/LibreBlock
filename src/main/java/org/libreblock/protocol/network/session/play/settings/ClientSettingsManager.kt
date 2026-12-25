/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.protocol.network.session.play.settings

import de.bixilon.kutil.cast.CastUtil.nullCast
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.client.Client
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.block.BlockProfile
import org.libreblock.config.profile.profiles.session.SessionProfile
import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.entities.entities.player.SkinParts
import org.libreblock.data.language.LanguageUtil
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import java.util.Collections
import java.util.IdentityHashMap

class ClientSettingsManager(
    private val session: PlaySession,
) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val profile get() = session.profiles.session
    /** The code of the language the session was told to use. */
    @Volatile
    var language = profile.language ?: session.profiles.eros.general.language
        private set

    @Volatile
    private var sent: Information? = null

    /** A pinned profile can come back. */
    private val observed: MutableSet<Profile> = Collections.synchronizedSet(Collections.newSetFromMap(IdentityHashMap()))

    data class Information(
        val locale: String,
        val viewDistance: Int,
        val chatMode: SettingsC2SP.ChatModes,
        val chatColors: Boolean,
        val skinParts: Int,
        val mainArm: Arms,
        val textFiltering: Boolean,
        val allowListing: Boolean,
        val particleStatus: SettingsC2SP.ParticleStatuses,
    ) {
        fun packet() = SettingsC2SP(locale, chatColors, viewDistance, chatMode, SkinParts.VALUES.filter { skinParts and it.bitmask != 0 }.toTypedArray(), mainArm, textFiltering, allowListing, particleStatus)
    }

    init {
        val profiles = session.profiles
        profiles::block.observe(this) { observe(it); session.world.view.viewDistance = it.viewDistance; session.world.view.simulationDistance = it.simulationDistance }
        observe(profiles.block)
        session.connection.nullCast<NetworkConnection>()?.let { connection ->
            connection::state.observe(this) { if (it == ProtocolStates.PLAY) reset() }
        }

        profiles::session.observe(this) { observe(it); sendLanguage() }
        observe(profiles.session)
        profiles.eros.general::language.observe(this) { sendLanguage() }
    }

    private fun observe(blocks: BlockProfile) {
        if (!observed.add(blocks)) return
        blocks::viewDistance.observe(this) { if (session.profiles.block === blocks) session.world.view.viewDistance = it }
        blocks::simulationDistance.observe(this) { if (session.profiles.block === blocks) session.world.view.simulationDistance = it }
    }

    private fun observe(profile: SessionProfile) {
        if (!observed.add(profile)) return
        profile::language.observe(this) { if (session.profiles.session === profile) sendLanguage() }
    }

    /** The profiles outlive the session and its observers last until it is collected: an ended session, whose assets are unloaded, ignores option changes */
    private fun ended() = session.state.disconnected

    @Synchronized
    private fun sendLanguage() {
        if (ended()) return
        val language = profile.language ?: session.profiles.eros.general.language
        if (this.language == language) {
            return
        }
        this.language = language
        LanguageUtil.reload(language, session.assets) { code -> Client.active?.queueScreen { LanguageErrorMenu.open(it, session.language, code) } }?.let { session.language = it }
    }

    fun information() = Information(
        locale = language,
        viewDistance = session.profiles.block.viewDistance.coerceIn(MIN_VIEW_DISTANCE, maxViewDistance()),
        chatMode = session.profiles.gui.chat.chatMode,
        chatColors = session.profiles.gui.chat.chatColors,
        skinParts = profile.skin.parts.fold(0) { mask, part -> mask or part.bitmask },
        mainArm = profile.mainArm,
        textFiltering = session.account.textFiltering,
        allowListing = profile.playerListing,
        particleStatus = session.profiles.particle.status,
    )

    /** A new play phase starts without a cached record, so its first options change always sends */
    fun reset() {
        sent = null
    }

    /** Sent once right after login, before configuration starts */
    fun sendInitial() {
        session.connection.send(information().packet())
    }

    /** Called whenever options are saved; only play sends, and only when the information differs from what this play phase last sent */
    fun sendClientSettings() {
        if (ended()) return
        val state = session.connection.nullCast<NetworkConnection>()?.state
        if (session.connection is NetworkConnection && state != ProtocolStates.PLAY) return
        val information = information()
        if (information == sent) return
        sent = information
        session.connection.send(information.packet())
    }

    companion object {
        const val MIN_VIEW_DISTANCE = 2

        fun maxViewDistance(heap: Long = Runtime.getRuntime().maxMemory()) = OptionsSpec.maxDistance(heap)
    }
}
