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

import com.viaversion.viaversion.api.protocol.version.ProtocolVersion
import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.cast.CastUtil.unsafeNull
import de.bixilon.kutil.collections.CollectionUtil.synchronizedSetOf
import de.bixilon.kutil.collections.CollectionUtil.toSynchronizedSet
import de.bixilon.kutil.concurrent.worker.unconditional.UnconditionalWorker
import de.bixilon.kutil.exception.Broken
import de.bixilon.kutil.latch.AbstractLatch
import de.bixilon.kutil.latch.AbstractLatch.Companion.child
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.DataObserver.Companion.observed
import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.advancements.ClientAdvancements
import org.libreblock.assets.AssetsLoader
import org.libreblock.assets.session.SessionAssetsManager
import org.libreblock.camera.SessionCamera
import org.libreblock.client.Client
import org.libreblock.client.DisconnectMessages
import org.libreblock.client.server.ServerData
import org.libreblock.client.server.ServerList
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandParseContext
import org.libreblock.commands.arguments.CustomChatCompletions
import org.libreblock.commands.arguments.ServerSuggestionManager
import org.libreblock.commands.arguments.SessionCommandContexts
import org.libreblock.commands.nodes.SessionNode
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.data.accounts.Account
import org.libreblock.data.bossbar.BossbarManager
import org.libreblock.data.chat.ChatTextPositions
import org.libreblock.data.chat.SessionChat
import org.libreblock.data.chat.signature.SecureChat
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.player.local.SignatureKeyManagement
import org.libreblock.data.entities.entities.player.tab.TabList
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.LanguageUtil
import org.libreblock.data.language.manager.Language
import org.libreblock.data.language.translate.LanguageView
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.fallback.tags.FallbackTags
import org.libreblock.data.registries.fixer.RegistriesFixer
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedRegistryCollector
import org.libreblock.data.scoreboard.ScoreboardManager
import org.libreblock.data.social.SocialManager
import org.libreblock.data.social.SocialSession
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.debug.DebugSamples
import org.libreblock.data.debug.DebugSubscriber
import org.libreblock.data.dialog.DialogCodec
import org.libreblock.data.dialog.DialogRegistry
import org.libreblock.data.world.World
import org.libreblock.data.world.time.ClockManager
import org.libreblock.data.world.waypoint.WaypointManager
import org.libreblock.gui.rendering.gui.gui.screen.menu.confirmation.SignChatScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.options.LanguageErrorMenu
import org.libreblock.modding.event.events.KickEvent
import org.libreblock.modding.event.events.LanguageChangeEvent
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.modding.event.events.loading.RegistriesLoadEvent
import org.libreblock.modding.event.events.session.play.PlaySessionCreateEvent
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import org.libreblock.modding.event.master.GlobalEventMaster
import org.libreblock.modding.loader.phase.DefaultModPhases
import org.libreblock.protocol.ServerConnection
import org.libreblock.protocol.address.AddressBuilder
import org.libreblock.protocol.network.NetworkConnection
import org.libreblock.protocol.network.network.client.netty.exceptions.PacketHandleException
import org.libreblock.protocol.network.session.CookieStorage
import org.libreblock.protocol.network.session.Session
import org.libreblock.protocol.network.session.play.load.ClientLoad
import org.libreblock.protocol.network.session.play.PlaySessionStates.Companion.disconnected
import org.libreblock.protocol.network.session.play.channel.DefaultChannelHandlers
import org.libreblock.protocol.network.session.play.channel.SessionChannelHandler
import org.libreblock.protocol.network.session.play.settings.ClientSettingsManager
import org.libreblock.protocol.network.session.play.tick.DeferredPackets
import org.libreblock.protocol.network.session.play.tick.SessionTicker
import org.libreblock.protocol.network.session.play.util.SessionUtil
import org.libreblock.protocol.packets.c2s.handshake.HandshakeC2SP
import org.libreblock.protocol.packets.c2s.login.StartC2SP
import org.libreblock.protocol.packets.c2s.play.DebugSubscriptionRequestC2SP
import org.libreblock.protocol.packets.c2s.play.chat.CommandSuggestionsC2SP
import org.libreblock.protocol.protocol.ProtocolStates
import org.libreblock.protocol.versions.Version
import org.libreblock.protocol.via.ViaTranslation
import org.libreblock.singleplayer.SingleplayerSessions
import org.libreblock.tags.TagManager
import org.libreblock.telemetry.TelemetryManager
import org.libreblock.telemetry.WorldTelemetrySession
import org.libreblock.terminal.cli.CLI
import org.libreblock.util.KUtil
import org.libreblock.util.KUtil.startInit
import org.libreblock.util.MonotonicClock
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.util.Collections
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater
import java.util.WeakHashMap


class PlaySession(
    val connection: ServerConnection,
    val account: Account,
    override val version: Version,
    val profiles: SelectedProfiles = SelectedProfiles(),
    val cookies: CookieStorage = CookieStorage(),
    private val preload: SessionPreload? = null,
) : Session() {
    val sessionId = KUtil.secureRandomUUID()
    val settingsManager = ClientSettingsManager(this)
    private val syncedDataErrorLock = Any()
    val registries = Registries(version = version).apply {
        onSyncedDataError = {
            synchronized(syncedDataErrorLock) { if (this@PlaySession.error == null) this@PlaySession.error = PacketHandleException(it) }
            connection.disconnect()
        }
    }
    var clocks = ClockManager()
    val world = World(this)
    /** The connection's own random source (other/gaps-7 statement 24.3). */
    val random = java.util.Random()
    @Volatile
    var onlineMode = false
    val tabList = TabList()
    val social = SocialSession(SocialManager.CLIENT, { SingleplayerSessions.online(this) }, { SingleplayerSessions.manager(this) })
    val scoreboard = ScoreboardManager(this)
    val bossbarManager = BossbarManager()
    val waypoints = WaypointManager()
    val debugSamples = DebugSamples()
    val debugSubscriber = DebugSubscriber()

    fun requestDebugSubscription(id: Int, active: Boolean) {
        val subscriptions = debugSubscriber.subscription(id, active) ?: return
        connection.send(DebugSubscriptionRequestC2SP(subscriptions))
    }
    val util = SessionUtil(this)
    val secureChat: SecureChat = SecureChat(this, prompt = { SignChatScreen.open(secureChat::choose) }, save = { ServerList.saveSingle(it) })
    val ticker = SessionTicker(this)
    val channels = SessionChannelHandler(this)
    val serverInfo = ServerInfo()
    val predictions get() = world.predictions
    val deferred = DeferredPackets { connection.send(it) }
    val dialogs = DialogRegistry { tag, lookup -> DialogCodec.decode(tag, registries, languageView, lookup, registryAccess = true) }
    val advancements = ClientAdvancements { if (connection.active) connection.send(it) }
    val telemetry = WorldTelemetrySession(
        TelemetryManager(
            sessionUuid = sessionId,
            gameVersion = version.name,
            extraTelemetryOptIn = { GameOptionsManager.options.telemetryOptInExtra.value },
        )
    ).apply { advancements.completed = { if (world.loaded) onAdvancementCompleted(it.id, it.advancement.sendsTelemetryEvent, world.time.age) } }


    lateinit var assets: SessionAssetsManager
        private set
    val assetsOrNull: SessionAssetsManager? get() = if (this::assets.isInitialized) assets else null

    val languageView = LanguageView(UNLOADED_LANGUAGE)
    var language: Translator
        get() = languageView.language
        set(value) {
            languageView.language = value
            events.fire(LanguageChangeEvent(this))
        }
    val languageOrNull: Translator? get() = language.takeUnless { it === UNLOADED_LANGUAGE }


    @Volatile
    var player: LocalPlayerEntity = unsafeNull()
    private var playerChangeListeners: java.util.concurrent.CopyOnWriteArrayList<() -> Unit>? = null
    fun onPlayerChanged(listener: () -> Unit) = (playerChangeListeners ?: java.util.concurrent.CopyOnWriteArrayList<() -> Unit>().also { playerChangeListeners = it }).add(listener)
    fun notifyPlayerChanged() { playerChangeListeners?.forEach { it() } }

    val camera = SessionCamera(this)
    val load = ClientLoad(this)

    var retry = true
    var transferHandler: ((String, Int, Map<String, String>) -> Unit)? = null
    var server: ServerData? = null
    var connectStatus: String? by observed(null)
    var codeOfConduct = false

    /** Gets the answer to a finished configuration and sends it, now or once the world can be drawn; sent at once without. */
    var worldPreparation: ((finish: () -> Unit) -> Unit)? = null

    /** The server transfer of this session, see [TransferStates]. */
    var transfer: TransferStates by observed(TransferStates.NONE)
        private set
    val transferring get() = transfer.transferring
    val handedOff get() = transfer == TransferStates.HANDED_OFF

    @Volatile
    var serverLinks: List<ServerLink> = emptyList()

    @Volatile
    var reportDetails: Map<String, String> = emptyMap()

    @Volatile
    var loggedIn = false
        private set

    @Volatile
    var closed = false
        private set

    /** [RELEASED] and [CLAIMED] bits; a plain int, so sessions allocated without a constructor work too. */
    @Volatile
    private var assetFlags = 0

    var state by observed(PlaySessionStates.WAITING)

    var commands: SessionNode? = null
    val chat = SessionChat(this)
    var commandDispatcher: CommandDispatcher = CommandDispatcher()
    val serverSuggestions: ServerSuggestionManager = ServerSuggestionManager({ ViaTranslation.older(connection, ProtocolVersion.v1_13) }) { id, input ->
        connection.send(CommandSuggestionsC2SP(id, input))
    }
    val customChatCompletions = CustomChatCompletions()
    var knownDimensions: List<ResourceLocation> = emptyList()

    fun createCommandContext(restricted: Boolean = false): CommandParseContext =
        SessionCommandContexts.create(this, restricted)

    var tags: TagManager = TagManager()
    var features: Set<ResourceLocation> = setOf(minecraft("vanilla"))
    var configuration = SyncedRegistryCollector()
    val legacyTags: TagManager = unsafeNull()


    init {
        var errored = false
        this::error.observe(this) {
            if (it == null) return@observe
            val address = (connection as? NetworkConnection)?.address?.let { address -> " to $address" } ?: ""
            val unreachable = if (connection.active) null else DisconnectMessages.unreachable(it)
            val expected = DisconnectMessages.expected(it, connection = (connection as? NetworkConnection)?.failure === it)
            when {
                unreachable != null -> Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Can not connect$address: $unreachable" }
                expected != null -> Log.log(LogMessageType.NETWORK, LogLevels.WARN) { "Connection$address lost: $expected" }
                else -> Log.log(LogMessageType.GENERAL, LogLevels.FATAL) { it }
            }
            if (errored) return@observe
            ERRORED_CONNECTIONS += this
            cleanupErrors()
            state = PlaySessionStates.ERROR
            errored = true
            unselect()
        }
        RegistriesFixer.register(this)
        DefaultChannelHandlers.register(this)

        connection::active.observe(this) {
            if (it) {
                ACTIVE_CONNECTIONS += this
                ERRORED_CONNECTIONS -= this

                if (connection is NetworkConnection) {
                    state = PlaySessionStates.HANDSHAKING
                    val address = connection.unsafeCast<NetworkConnection>().address
                    val handshake = if (connection.transfer) {
                        AddressBuilder.transfer(connection.serverAddress, connection.transferPort, connection.transferProperties, address.reportedHostname, address.port)
                    } else {
                        AddressBuilder.typed(connection.serverAddress, address.reportedHostname, address.port)
                    }
                    connection.send(HandshakeC2SP(handshake.host, handshake.port, if (connection.transfer) HandshakeC2SP.Actions.TRANSFER else HandshakeC2SP.Actions.PLAY, version.protocolId))
                    // after sending it, switch to next state
                    connection.state = ProtocolStates.LOGIN
                }
            } else {
                established = true
                world.maps.clearAll()
                telemetry.onDisconnect(MonotonicClock.millis)
                debugSamples.disconnect()
                releaseAssets()
                state = PlaySessionStates.DISCONNECTED
                ACTIVE_CONNECTIONS -= this
                unselect()
            }
        }
        if (connection is NetworkConnection) {
            connection::state.observe(this) { state ->
                when (state) {
                    ProtocolStates.STATUS -> Broken("Invalid state!")
                    ProtocolStates.LOGIN -> {
                        if (rejectLongUsername()) return@observe
                        this.state = PlaySessionStates.LOGGING_IN
                        connection.send(StartC2SP(this.player, this.sessionId))
                    }

                    ProtocolStates.CONFIGURATION -> loggedIn = true
                    ProtocolStates.PLAY -> this.state = PlaySessionStates.JOINING
                    else -> Unit
                }
            }
        }
        ticker.init()

        GlobalEventMaster.fire(PlaySessionCreateEvent(this))

        events.listen<ChatMessageEvent> {
            val additionalPrefix = when (it.message.type.position) {
                ChatTextPositions.SYSTEM -> "[SYSTEM] "
                ChatTextPositions.HOTBAR -> "[HOTBAR] "
                else -> ""
            }
            Log.log(LogMessageType.CHAT_IN, level = if (it.message.type.position == ChatTextPositions.HOTBAR) LogLevels.VERBOSE else LogLevels.INFO, prefix = ChatComponent.of(additionalPrefix)) { it.message.text }
        }
        if (CLI.session == null && !closed && !state.disconnected) {
            CLI.session = this
        }
    }

    /** However the session ended, also before its connection was open: the shell would keep all of it and never select a later one. */
    private fun unselect() {
        if (CLI.session === this) CLI.session = null
    }

    private fun rejectLongUsername(): Boolean {
        if (account.username.length <= StartC2SP.MAX_NAME_LENGTH) return false
        val reason = IntegratedLanguage.LANGUAGE.forceTranslate(libreblock("disconnect.name_too_long"))
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Cannot join as ${account.username}: ${reason.message}" }
        events.fire(KickEvent(this, reason))
        terminate()
        return true
    }

    fun connect(latch: AbstractLatch? = null) {
        check(!established) { "Session was already connected!" }
        if (closed) {
            latch?.dec()
            return
        }
        if (rejectLongUsername()) {
            latch?.dec()
            return
        }
        try {
            state = PlaySessionStates.WAITING_MODS
            DefaultModPhases.BOOT.await()
            if (closed) {
                this.preload?.close()
                establish(latch)
                return
            }
            val preload = this.preload?.takeIf { it.version == version && it.profiles.resources === profiles.resources } ?: run { this.preload?.close(); null }

            state = PlaySessionStates.LOADING_ASSETS
            var error: Throwable? = null
            val worker = UnconditionalWorker(errorHandler = { exception -> if (error == null) error = exception })
            worker += registries@{
                events.fire(RegistriesLoadEvent(this, registries, RegistriesLoadEvent.States.PRE))
                registries.parent = preload?.registries() ?: if (closed) return@registries else version.load(profiles.resources, latch.child(0))
                registries.fluid.updateWaterLava()
                events.fire(RegistriesLoadEvent(this, registries, RegistriesLoadEvent.States.POST))
                this::legacyTags.forceSet(FallbackTags.map(registries))
            }

            worker += assets@{
                Log.log(LogMessageType.ASSETS, LogLevels.INFO) { "Downloading and verifying assets. This might take a while..." }
                val preloaded = preload?.assets()
                if (preloaded == null && closed) return@assets // closing the session closed the preload too
                assets = preloaded ?: AssetsLoader.create(profiles.resources, version)
                if (preloaded == null) assets.load(latch)
                Log.log(LogMessageType.ASSETS, LogLevels.INFO) { "Assets verified!" }
            }

            (connection as? NetworkConnection)?.serverProtocol?.takeIf { ViaTranslation.supports(it) }?.let { protocol -> worker += { ViaTranslation.prepare(protocol) } }

            val keyManagement = SignatureKeyManagement(this, account)
            if (connection is NetworkConnection) keyManagement.prepare()

            worker.work(latch)
            error?.let { throw it }

            if (closed) {
                establish(latch)
                return
            }

            state = PlaySessionStates.LOADING

            val languageCode = SessionPreload.languageCode(profiles)
            language = preload?.takeLanguage(languageCode, assets) ?: LanguageUtil.reload(languageCode, assets) { missing ->
                val shown = languageOrNull ?: LanguageUtil.loadBuiltin(assets)
                Client.active?.openScreen { LanguageErrorMenu.open(it, shown, missing) }
            } ?: LanguageUtil.loadBuiltin(assets)

            this::player.forceSet(LocalPlayerEntity(account, this, keyManagement))
            world.entities.add(null, null, player)
            player.startInit()

            camera.init()

            establish(latch)
        } catch (exception: Throwable) {
            Log.log(LogMessageType.LOADING, level = LogLevels.FATAL) { exception }
            if (this::assets.isInitialized) releaseAssets()
            error = exception
            retry = false
        }
    }

    private fun establish(latch: AbstractLatch?) {
        latch?.dec() // remove initial value
        if (closed) {
            if (this::assets.isInitialized) releaseAssets()
            return
        }
        state = PlaySessionStates.ESTABLISHING
        connection.connect(this)
    }

    /** The texture atlases loaded ahead of this session, for one caller. */
    fun takeAtlases() = preload?.takeAtlases()

    /** Those of [takeAtlases] before they are taken, for the texts drawn while joining. */
    fun earlyAtlases() = preload?.earlyAtlases()

    /** Claim before the first read, through preparation and drawing. A disconnect that won the race is final. */
    internal fun claimAssets(): Boolean {
        val old = ASSET_FLAGS.getAndUpdate(this) { if (it and RELEASED != 0) it else it or CLAIMED }
        if (old and RELEASED != 0) return false
        check(old and CLAIMED == 0) { "Session assets are already claimed" }
        return true
    }

    /** The connection ended: the last owner unloads the assets, never under a renderer that still reads them. */
    fun releaseAssets() {
        if (ASSET_FLAGS.getAndUpdate(this) { it or RELEASED } == 0) assetsOrNull?.unload()
    }

    /** Rollback or detach. A still connected session can be attached again. */
    fun onDetached() {
        if (ASSET_FLAGS.getAndUpdate(this) { it and CLAIMED.inv() } == CLAIMED or RELEASED) assetsOrNull?.unload()
    }

    /** A transfer packet was accepted on arrival; false once the session ended some other way. */
    fun markTransfer(): Boolean = synchronized(this) {
        when (transfer) {
            TransferStates.NONE -> transfer = TransferStates.PENDING
            TransferStates.PENDING -> Unit
            else -> return false
        }
        true
    }

    /** The transfer runs: no other end of the session can cancel it any more. False when one already did. */
    fun handOff(): Boolean = synchronized(this) {
        if (transfer == TransferStates.CANCELLED) return false
        transfer = TransferStates.HANDED_OFF
        true
    }

    /** Anything but a transfer ends the session: no later transfer runs, and one still waiting drops the cookies it would have carried. */
    fun cancelTransfer() {
        val waiting = synchronized(this) {
            if (transfer == TransferStates.HANDED_OFF || transfer == TransferStates.CANCELLED) return
            val waiting = transfer == TransferStates.PENDING
            transfer = TransferStates.CANCELLED
            waiting
        }
        if (waiting) cookies.clear()
    }

    override fun terminate() {
        closed = true
        preload?.close()
        cancelTransfer()
        world.maps.clearAll()
        telemetry.onDisconnect(MonotonicClock.millis)
        debugSamples.disconnect()
        connection.disconnect()
        state = PlaySessionStates.DISCONNECTED
        unselect()
    }

    companion object {
        private const val RELEASED = 1
        private const val CLAIMED = 2
        private val ASSET_FLAGS = AtomicIntegerFieldUpdater.newUpdater(PlaySession::class.java, "assetFlags")
        private val UNLOADED_LANGUAGE = Language(emptyArray())
        val ACTIVE_CONNECTIONS: MutableSet<PlaySession> = synchronizedSetOf()

        /** Errored sessions for crash reports, held weakly: a strong set kept each one's whole world alive after it ended. */
        val ERRORED_CONNECTIONS: MutableSet<PlaySession> = Collections.synchronizedSet(Collections.newSetFromMap(WeakHashMap()))

        fun collectSessions(): Array<PlaySession> {
            val result = ACTIVE_CONNECTIONS.toSynchronizedSet()
            result += ERRORED_CONNECTIONS.toSynchronizedSet()

            return result.toTypedArray()
        }

        private fun cleanupErrors() = synchronized(ERRORED_CONNECTIONS) {
            val iterator = ERRORED_CONNECTIONS.iterator()
            while (ERRORED_CONNECTIONS.size > 5 && iterator.hasNext()) {
                // we just keep 5 connections here, they are for crash reports
                iterator.next()
                iterator.remove()
            }
        }
    }
}
