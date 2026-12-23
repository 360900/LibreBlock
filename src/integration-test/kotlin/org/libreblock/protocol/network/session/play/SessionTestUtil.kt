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

package org.libreblock.protocol.network.session.play

import de.bixilon.kmath.number.IntUtil.pow
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.libreblock.advancements.ClientAdvancements
import org.libreblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.libreblock.assets.properties.manager.AssetsManagerProperties
import org.libreblock.assets.properties.manager.pack.PackProperties
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.camera.SessionCamera
import org.libreblock.config.profile.ProfileTestUtil.createProfiles
import org.libreblock.data.accounts.types.test.TestAccount
import org.libreblock.data.bossbar.BossbarManager
import org.libreblock.data.chat.SessionChat
import org.libreblock.data.chat.signature.SecureChat
import org.libreblock.data.debug.DebugSamples
import org.libreblock.data.debug.DebugSubscriber
import org.libreblock.data.builtin.CorePackTable
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.local.SignatureKeyManagement
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.data.social.SocialManager
import org.libreblock.data.social.SocialSession
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.language.translate.DynamicTranslator
import org.libreblock.data.registries.dimension.DimensionProperties
import org.libreblock.data.registries.fallback.FallbackRegistries
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.scoreboard.ScoreboardManager
import org.libreblock.data.world.WorldTestUtil.createWorld
import org.libreblock.data.world.WorldTestUtil.initialize
import org.libreblock.data.world.time.ClockManager
import org.libreblock.data.world.waypoint.WaypointManager
import org.libreblock.modding.event.master.EventMaster
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.CookieStorage
import org.libreblock.protocol.network.session.play.load.ClientLoad
import org.libreblock.protocol.network.session.play.tick.DeferredPackets
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.versions.Versions
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.tags.TagManager
import org.libreblock.telemetry.TelemetryManager
import org.libreblock.telemetry.WorldTelemetrySession
import org.libreblock.test.IT
import org.libreblock.test.IT.FALLBACK_TAGS
import org.libreblock.test.ITUtil
import org.libreblock.test.ITUtil.allocate
import org.libreblock.util.KUtil.startInit


object SessionTestUtil {

    /** The core pack's dialog entries, as a server sends them. */
    fun PlaySession.coreDialogs() = apply { dialogs.entries = CorePackTable.entries("dialog").map { (path, data) -> minecraft(path) to data } }
    private val profiles = createProfiles()

    private val LANGUAGE = PlaySession::language.field
    private val LANGUAGE_VIEW = PlaySession::languageView.field
    private val ACCOUNT = PlaySession::account.field
    private val VERSION = PlaySession::version.field
    private val REGISTRIES = PlaySession::registries.field
    private val WORLD = PlaySession::world.field
    private val RANDOM = PlaySession::random.field
    private val CLOCKS = PlaySession::clocks.field
    private val PLAYER = PlaySession::player.field
    private val CONNECTION = PlaySession::connection.field
    private val EVENTS = PlaySession::events.field
    private val PROFILES = PlaySession::profiles.field
    private val ASSETS_MANAGER = PlaySession::assets.field
    private val STATE = PlaySession::state.field
    private val TAGS = PlaySession::tags.field
    private val CONFIGURATION = PlaySession::configuration.field
    private val LEGACY_TAGS = PlaySession::legacyTags.field
    private val CAMERA = PlaySession::camera.field
    private val SCOREBOARD = PlaySession::scoreboard.field
    private val TICKER = PlaySession::ticker.field
    private val SERVER_INFO = PlaySession::serverInfo.field
    private val TELEMETRY = PlaySession::telemetry.field
    private val TAB_LIST = PlaySession::tabList.field
    private val SOCIAL = PlaySession::social.field
    private val WAYPOINTS = PlaySession::waypoints.field
    private val DEBUG_SAMPLES = PlaySession::debugSamples.field
    private val DEBUG_SUBSCRIBER = PlaySession::debugSubscriber.field
    private val BOSSBARS = PlaySession::bossbarManager.field
    private val CHAT = PlaySession::chat.field
    private val SECURE_CHAT = PlaySession::secureChat.field
    private val COOKIES = PlaySession::cookies.field
    private val DEFERRED = PlaySession::deferred.field
    private val DIALOGS = PlaySession::dialogs.field
    private val SERVER_LINKS = PlaySession::serverLinks.field
    private val REPORT_DETAILS = PlaySession::reportDetails.field
    private val LOAD = PlaySession::load.field
    private val CONNECT_STATUS = PlaySession::connectStatus.field
    private val TRANSFER = PlaySession::transfer.field
    private val ERROR = PlaySession::error.field
    private val ADVANCEMENTS = PlaySession::advancements.field

    private val language = LanguageManager()


    fun setDeferred(session: PlaySession, deferred: DeferredPackets) {
        DEFERRED.set(session, deferred)
    }

    fun createSession(worldSize: Int = 0, light: Boolean = false, version: String? = null, dimension: DimensionProperties? = null): PlaySession {
        // TODO: Init with local world
        val session = PlaySession::class.java.allocate()
        LANGUAGE.set(session, language)
        LANGUAGE_VIEW.set(session, DynamicTranslator { session.language })
        val version = if (version == null) IT.VERSION else Versions[version] ?: throw IllegalArgumentException("Can not find version: $version")
        ACCOUNT.set(session, TestAccount)
        VERSION.set(session, version)
        REGISTRIES.set(session, Registries(version = version))
        val parent = ITUtil.loadRegistries(version)
        parent.messageType.parent = FallbackRegistries.MESSAGE_TYPES.forVersion(version)
        session.registries.parent = parent
        CLOCKS.set(session, ClockManager())
        WORLD.set(session, createWorld(session, light, (worldSize * 2 + 1).pow(2), dimension))
        RANDOM.set(session, java.util.Random())
        EVENTS.set(session, EventMaster())
        PLAYER.set(session, LocalPlayerEntity(session.account, session, SignatureKeyManagement(session, session.account)))
        session.player.startInit()
        CONNECTION.set(session, TestNetwork(session))
        PROFILES.set(session, profiles)
        ASSETS_MANAGER.set(session, SessionAssetsManager(AssetsManagerProperties(PackProperties(version.packFormat))))
        STATE.set(session, DataObserver(PlaySessionStates.PLAYING))
        TAGS.set(session, TagManager())
        CONFIGURATION.set(session, SyncedRegistryCollector())
        LEGACY_TAGS.set(session, FALLBACK_TAGS)
        CAMERA.set(session, SessionCamera(session))
        SCOREBOARD.set(session, ScoreboardManager(session))
        TICKER.set(session, SessionTicker(session))
        SERVER_INFO.set(session, ServerInfo())
        TELEMETRY.set(session, WorldTelemetrySession(TelemetryManager()))
        TAB_LIST.set(session, TabList())
        SOCIAL.set(session, SocialSession(SocialManager(), { SingleplayerSessions.online(session) }, { SingleplayerSessions.manager(session) }))
        WAYPOINTS.set(session, WaypointManager())
        DEBUG_SAMPLES.set(session, DebugSamples())
        DEBUG_SUBSCRIBER.set(session, DebugSubscriber())
        BOSSBARS.set(session, BossbarManager())
        CHAT.set(session, SessionChat(session))
        SECURE_CHAT.set(session, SecureChat(session, {}, {}))
        COOKIES.set(session, CookieStorage())
        DEFERRED.set(session, DeferredPackets { session.connection.send(it) })
        DIALOGS.set(session, DialogRegistry { tag, lookup -> DialogCodec.decode(tag, session.registries, session.languageView, lookup) })
        SERVER_LINKS.set(session, emptyList<ServerLink>())
        REPORT_DETAILS.set(session, emptyMap<String, String>())
        LOAD.set(session, ClientLoad(session))
        session.features = setOf(minecraft("vanilla"))
        CONNECT_STATUS.set(session, DataObserver<String?>(null))
        TRANSFER.set(session, DataObserver(TransferStates.NONE))
        ERROR.set(session, DataObserver<Throwable?>(null))
        ADVANCEMENTS.set(session, ClientAdvancements { session.connection.send(it) })

        session.camera.init()
        if (worldSize > 0) {
            session.world.initialize(worldSize)
        }
        return session
    }
}
