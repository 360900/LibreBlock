/*
 * OpenBlock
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

package org.openblock.protocol.network.session.play

import de.bixilon.kmath.number.IntUtil.pow
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.reflection.ReflectionUtil.field
import org.openblock.assets.minecraft.MinecraftPackFormat.packFormat
import org.openblock.assets.properties.manager.AssetsManagerProperties
import org.openblock.assets.properties.manager.pack.PackProperties
import org.openblock.assets.session.SessionAssetsManager
import org.openblock.camera.SessionCamera
import org.openblock.config.profile.ProfileTestUtil.createProfiles
import org.openblock.data.accounts.types.test.TestAccount
import org.openblock.data.entities.entities.player.local.LocalPlayerEntity
import org.openblock.data.entities.entities.player.local.SignatureKeyManagement
import org.openblock.data.entities.entities.player.tab.TabList
import org.openblock.data.language.manager.LanguageManager
import org.openblock.data.registries.dimension.DimensionProperties
import org.openblock.data.registries.registries.Registries
import org.openblock.data.scoreboard.ScoreboardManager
import org.openblock.data.world.WorldTestUtil.createWorld
import org.openblock.data.world.WorldTestUtil.initialize
import org.openblock.modding.event.master.EventMaster
import org.openblock.protocol.network.network.client.test.TestNetwork
import org.openblock.protocol.network.session.play.tick.SessionTicker
import org.openblock.protocol.versions.Versions
import org.openblock.tags.TagManager
import org.openblock.test.IT
import org.openblock.test.IT.FALLBACK_TAGS
import org.openblock.test.ITUtil
import org.openblock.test.ITUtil.allocate
import org.openblock.util.KUtil.startInit
import java.util.concurrent.atomic.AtomicInteger


object SessionTestUtil {
    private val profiles = createProfiles()

    private val LANGUAGE = PlaySession::language.field
    private val SEQUENCE = PlaySession::sequence.field
    private val ACCOUNT = PlaySession::account.field
    private val VERSION = PlaySession::version.field
    private val REGISTRIES = PlaySession::registries.field
    private val WORLD = PlaySession::world.field
    private val PLAYER = PlaySession::player.field
    private val CONNECTION = PlaySession::connection.field
    private val EVENTS = PlaySession::events.field
    private val PROFILES = PlaySession::profiles.field
    private val ASSETS_MANAGER = PlaySession::assets.field
    private val STATE = PlaySession::state.field
    private val TAGS = PlaySession::tags.field
    private val LEGACY_TAGS = PlaySession::legacyTags.field
    private val CAMERA = PlaySession::camera.field
    private val SCOREBOARD = PlaySession::scoreboard.field
    private val TICKER = PlaySession::ticker.field
    private val SERVER_INFO = PlaySession::serverInfo.field
    private val TAB_LIST = PlaySession::tabList.field

    private val language = LanguageManager()
    private val signature = SignatureKeyManagement::class.java.allocate()


    fun createSession(worldSize: Int = 0, light: Boolean = false, version: String? = null, dimension: DimensionProperties? = null): PlaySession {
        // TODO: Init with local world
        val session = PlaySession::class.java.allocate()
        LANGUAGE.set(session, language)
        val version = if (version == null) IT.VERSION else Versions[version] ?: throw IllegalArgumentException("Can not find version: $version")
        SEQUENCE.set(session, AtomicInteger(1))
        ACCOUNT.set(session, TestAccount)
        VERSION.set(session, version)
        REGISTRIES.set(session, Registries(version = version))
        session.registries.parent = ITUtil.loadRegistries(version)
        WORLD.set(session, createWorld(session, light, (worldSize * 2 + 1).pow(2), dimension))
        PLAYER.set(session, LocalPlayerEntity(session.account, session, signature))
        session.player.startInit()
        CONNECTION.set(session, TestNetwork(session))
        EVENTS.set(session, EventMaster())
        PROFILES.set(session, profiles)
        ASSETS_MANAGER.set(session, SessionAssetsManager(AssetsManagerProperties(PackProperties(version.packFormat))))
        STATE.set(session, DataObserver(PlaySessionStates.PLAYING))
        TAGS.set(session, TagManager())
        LEGACY_TAGS.set(session, FALLBACK_TAGS)
        CAMERA.set(session, SessionCamera(session))
        SCOREBOARD.set(session, ScoreboardManager(session))
        TICKER.set(session, SessionTicker(session))
        SERVER_INFO.set(session, ServerInfo())
        TAB_LIST.set(session, TabList())

        session.camera.init()
        if (worldSize > 0) {
            session.world.initialize(worldSize)
        }
        return session
    }
}
