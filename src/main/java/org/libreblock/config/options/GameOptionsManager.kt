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

package org.libreblock.config.options

import de.bixilon.kutil.file.PathUtil.div
import de.bixilon.kutil.observer.DataObserver
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserveUtil.observer
import de.bixilon.kutil.observer.ObserverOwner
import de.bixilon.kutil.observer.list.ListChange
import de.bixilon.kutil.observer.list.ListObserver
import de.bixilon.kutil.observer.list.ListObserver.Companion.observeList
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.profile.SelectedProfiles
import org.libreblock.config.profile.manager.ProfileManagers
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.profiles.block.BlockProfileManager
import org.libreblock.config.profile.profiles.controls.ControlsProfile
import org.libreblock.config.profile.profiles.controls.ControlsProfileManager
import org.libreblock.config.profile.profiles.gui.chat.NarratorModes
import org.libreblock.config.profile.profiles.gui.hud.HudC
import org.libreblock.config.profile.profiles.rendering.textures.TextureFiltering
import org.libreblock.config.profile.storage.CarriedSettings
import org.libreblock.config.profile.storage.FileStorage
import org.libreblock.data.entities.entities.player.Arms
import org.libreblock.data.SoundCategories
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.world.audio.MusicFrequencies
import org.libreblock.data.world.audio.MusicToasts
import org.libreblock.gui.rendering.gui.hud.spec.HudSpec
import org.libreblock.protocol.packets.c2s.common.SettingsC2SP
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import kotlin.reflect.KMutableProperty0
import kotlin.reflect.KProperty0

/** Owns the client's `options.txt` and keeps the client profiles in step with it. */
object GameOptionsManager : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()

    /** Only the real client reads and writes `options.txt`; tests and tools leave it alone. */
    var enabled = false

    /** Whether the previous run finished its startup; false forces windowed mode. */
    var cleanStartup = true
        private set
    @Volatile
    var options = GameOptions()
        private set

    @Volatile
    private var startupBackend = "default"
    @Volatile
    private var startupDxgi = false

    /** Whether a graphics option differs from its startup value and needs a restart. */
    fun restartRequired() = options.preferredGraphicsBackend.value != startupBackend || options.preferDXGIPresent.value != startupDxgi

    /** Called after each save, for the client information broadcast. */
    @Volatile
    private var onSave: () -> Unit = {}

    /** Nesting depth of [holdSaves] on the current thread, whose cycle option changes then wait for the caller's save. */
    private val held = ThreadLocal.withInitial { 0 }

    /** Whether a cycle option changed while saves were held on the current thread. */
    private val heldBack = ThreadLocal.withInitial { false }

    /** Guards which of the two files holds the keys of a controls profile. */
    private val KEYS = Any()

    private val bindings = ArrayList<Binding>()
    private var syncing = false
    @Volatile
    private var profiles: SelectedProfiles? = null

    private class Binding(
        val option: GameOption<*>,
        val push: () -> Unit,
        val pull: () -> Unit,
        val detach: () -> Unit,
    )

    private fun <T> pull(option: GameOption<T>, value: T) {
        if (syncing) return
        syncing = true
        try {
            option.set(value)
        } finally {
            syncing = false
        }
    }

    /** Writes a profile value into the option without notifying observers or saving anything. */
    private fun <T> applyProfileValue(option: GameOption<T>, value: T) {
        val next = option.validate(value)
        if (option.value != next) option.value = next
    }

    private fun <T, P> bind(option: GameOption<T>, property: KMutableProperty0<P>, toProfile: (T) -> P, fromProfile: (P) -> T) {
        val callback: (P) -> Unit = { value -> pull(option, fromProfile(value)) }
        val id = property.observe(this, observer = callback)
        bindings += Binding(
            option,
            push = { property.set(toProfile(option.value)) },
            pull = { applyProfileValue(option, fromProfile(property.get())) },
            detach = {
                (property.observer as? DataObserver<*>)?.minusAssign(id)
                heldObservers.remove(callback)
            },
        )
    }

    /** The pack lists of data/resource-packs rule 23: the profile list the pack repository works on holds the option's ids. */
    private fun bind(option: GameOption<List<String>>, property: KProperty0<MutableList<String>>) {
        val callback: (ListChange<String>) -> Unit = { pull(option, property.get().toList()) }
        val id = property.observeList(this, observer = callback)
        bindings += Binding(
            option,
            push = { property.get().let { if (it != option.value) { it.clear(); it += option.value } } },
            pull = { applyProfileValue(option, property.get().toList()) },
            detach = {
                (property.observer as? ListObserver<*>)?.minusAssign(id)
                heldObservers.remove(callback)
            },
        )
    }

    private fun <T> bind(option: GameOption<T>, property: KMutableProperty0<T>) = bind(option, property, { it }, { it })

    /** The option takes the decimal the float is written as, 0.7 and not 0.699999988079071. */
    private fun bindFloat(option: GameOption<Double>, property: KMutableProperty0<Float>) = bind(option, property, { it.toFloat() }, { it.toString().toDouble() })

    /** Startup: loads `options.txt`, runs the clean-boot guard and applies the options to [profiles]. */
    fun boot(profiles: SelectedProfiles, onSave: () -> Unit = {}) {
        if (!enabled) return
        this.onSave = onSave
        val next = GameOptions(RunConfiguration.home / FILE)
        next.load()
        val older = carrying(profiles)
        if (older.isNotEmpty() && next.absent) carry(profiles, next)
        next.onSaved = { for (storage in older) CarriedSettings.done(storage, CarriedSettings.OPTIONS) }
        useKeys(profiles.controls, next)
        cleanStartup = next.beginStartup()
        attach(profiles, next)
    }

    /** The profile files of an older version whose values the options file did not take yet. */
    private fun carrying(profiles: SelectedProfiles): Set<FileStorage> {
        val all = ProfileManagers.flatMap { it.profiles.values } + profiles.all
        return all.mapNotNullTo(LinkedHashSet()) { profile -> (profile.storage as? FileStorage)?.takeIf { CarriedSettings.of(it, CarriedSettings.OPTIONS) != null } }
    }

    /** The settings of a version without an options file, or whose file was not written before the end of the process: the new file starts with them and not with the defaults. */
    private fun carry(profiles: SelectedProfiles, options: GameOptions) {
        for (block in BlockProfileManager.profiles.values.toSet() + profiles.block) {
            if (block.simulationDistance == BlockProfileManager.OLD_SIMULATION_DISTANCE) block.simulationDistance = options.simulationDistance.initial
        }
        val lines = HashMap<String, String>()
        for (profile in profiles.all) for ((key, line) in CarriedSettings.of(profile.storage, CarriedSettings.OPTIONS)?.properties() ?: continue) lines[key] = line.asText()
        for ((id, name) in OptionKeys.BINDINGS) lines[options.keys[id]?.key ?: continue] = OptionKeys.name(profiles.controls.bindings[name] ?: continue)
        options.carry(lines) { attach(profiles, options, pull = true) }
        Log.log(LogMessageType.GENERAL, LogLevels.INFO) { "The settings of an older version are in ${options.file} now" }
    }

    /**
     * The key lines belong to one controls profile. When [controls] is another one, they are kept in the old profile and those kept in [controls] take their place;
     * a profile without kept lines puts in the keys rebound in it, and the default ones for the others.
     */
    fun useKeys(controls: ControlsProfile, options: GameOptions = this.options): Unit = synchronized(KEYS) {
        if (!enabled || options.fileReadFailed) return
        val name = controls.storage?.name ?: return
        val owner = options.controlsProfile.value
        if (owner == name) return
        if (owner.isEmpty() && ControlsProfileManager.profiles.size == 1) {
            options.controlsProfile.value = name // a file of the only profile, or one from elsewhere: its keys win
            return
        }
        holdSaves {
            if (owner.isNotEmpty()) ControlsProfileManager[owner]?.keys?.let { it.clear(); it += options.keyNames() }
            for ((id, option) in options.keys) {
                val rebound = controls.bindings[OptionKeys.BINDINGS[id]]?.let { OptionKeys.name(it) }?.takeIf { it != option.initial }
                options.setBinding(id, controls.keys[id] ?: rebound ?: if (owner.isEmpty()) continue else option.initial)
            }
            options.controlsProfile.set(name)
        }
        if (owner.isEmpty() && controls.keys.isEmpty()) return
        options.save { // they must be in one of the two files
            synchronized(KEYS) { if (options.controlsProfile.value == name) controls.keys.clear() } // or they were kept again meanwhile
        }
    }

    fun attach(profiles: SelectedProfiles, options: GameOptions = this.options, pull: Boolean = false) {
        val previousOptions = this.options
        for (binding in bindings) binding.detach()
        bindings.clear()
        if (previousOptions !== options) previousOptions.onChange = {}
        this.options = options
        startupBackend = options.preferredGraphicsBackend.value
        startupDxgi = options.preferDXGIPresent.value
        this.profiles = profiles
        options.onChange = ::changed
        val rendering = profiles.rendering
        val gui = profiles.gui
        val chat = gui.chat
        val session = profiles.session
        with(options) {
            bind(ao, rendering.light::ambientOcclusion)
            bind(biomeBlendRadius, rendering.biome.blending::radius)
            bind(enableVsync, rendering.advanced::swapInterval, { if (it) 1 else 0 }, { it != 0 })
            bind(prioritizeChunkUpdates, rendering.performance::chunkUpdatePriority)
            bind(menuBackgroundBlurriness, gui::menuBackgroundBlur)
            bind(fov, rendering.camera::fov, { it.toFloat() }, { it.toInt() })
            bindFloat(fovEffectScale, rendering.camera::fovEffects)
            bindFloat(screenEffectScale, rendering.camera::screenEffects)
            bindFloat(damageTiltStrength, rendering.camera.shaking::damageTilt)
            bindFloat(darknessEffectScale, rendering.light::darknessScale)
            bindFloat(gamma, rendering.light::gamma)
            bind(guiScale, gui::scale, { it.toFloat() }, { it.toInt() })
            bind(debugGuiScale, gui.hud::debugScale)
            bind(forceUnicodeFont, gui::forceUnicodeFont)
            bind(japaneseGlyphVariants, gui::japaneseGlyphVariants)
            bind(improvedFog, rendering.fog::improved)
            bind(mipmapLevels, rendering.textures::mipmaps)
            bind(textureFiltering, rendering.textures::filtering, { TextureFiltering.VALUES[it] }, { it.ordinal })
            bind(maxAnisotropyBit, rendering.textures::anisotropy)
            bindFloat(glintSpeed, rendering.glint::speed)
            bindFloat(glintStrength, rendering.glint::strength)
            bind(cutoutLeaves, profiles.block.rendering::cutoutLeaves)
            bindFloat(chunkSectionFadeInTime, profiles.block.rendering::chunkFade)
            bind(highContrastBlockOutline, profiles.block.outline::highContrast)
            bindFloat(panoramaScrollSpeed, gui.accessibility::panoramaSpeed)
            bind(hideSplashTexts, gui.accessibility::hideSplashTexts)
            bind(darkMojangStudiosBackground, gui.accessibility::monochromeLogo)
            bind(narratorHotkey, gui.accessibility::narratorHotkey)
            bind(joinedFirstServer, gui.accessibility::joinedFirstServer)
            bind(particles, profiles.particle::status, { SettingsC2SP.ParticleStatuses.VALUES[it] }, { it.ordinal })
            bind(renderClouds, rendering.sky.clouds::enabled, { it != "false" }, { if (!it) "false" else if (rendering.sky.clouds.flat) "fast" else "true" })
            bind(renderClouds, rendering.sky.clouds::flat, { it == "fast" }, { if (!rendering.sky.clouds.enabled) "false" else if (it) "fast" else "true" })
            bind(cloudRange, rendering.sky.clouds::range)
            bind(renderDistance, profiles.block::viewDistance)
            bind(simulationDistance, profiles.block::simulationDistance)
            bind(vignette, rendering.overlay::vignette)
            bind(weatherRadius, rendering.overlay.weather::radius)
            bind(hideLightningFlashes, rendering.sky::hideLightningFlash)
            bind(bobView, rendering.camera.shaking::walking)
            bind(showSubtitles, gui.hud::subtitles)
            bind(reducedDebugInfo, gui.hud::reducedDebugInfo)
            bind(showAutosaveIndicator, gui.hud::autosaveIndicator)
            bind(attackIndicator, gui.hud::attackIndicator, { HudC.AttackIndicators.VALUES[it] }, { it.ordinal })
            bindFloat(notificationDisplayTime, gui.hud::notificationDisplayTime)
            bind(chatVisibility, chat::chatMode, { SettingsC2SP.ChatModes.VALUES[it] }, { it.ordinal })
            bind(chatColors, chat::chatColors)
            bind(autoSuggestions, chat::autoSuggestions)
            bind(chatLinks, chat::webLinks)
            bind(chatLinksPrompt, chat::promptLinks)
            bind(chatDelay, chat::delay)
            bind(narrator, chat::narrator, { NarratorModes.byId(it) }, { it.ordinal })
            bind(hideMatchedNames, chat::hideMatchedNames)
            bind(onlyShowSecureChat, chat::onlyShowSecureChat)
            bind(saveChatDrafts, chat::saveDrafts)
            bindFloat(chatOpacity, chat::opacity)
            bindFloat(chatLineSpacing, chat::lineSpacing)
            bindFloat(textBackgroundOpacity, chat::textBackgroundOpacity)
            bind(backgroundForChatOnly, chat::backgroundForChatOnly)
            bindFloat(chatScale, chat::scale)
            bind(chatWidth, chat::width, { HudSpec.chatWidth(it.toFloat()).toFloat() }, { ((it - 40.0) / 280.0).coerceIn(0.0, 1.0) })
            bind(chatHeightFocused, chat::height, { HudSpec.chatHeight(it.toFloat()).toFloat() }, { ((it - 20.0) / 160.0).coerceIn(0.0, 1.0) })
            bind(chatHeightUnfocused, chat::unfocusedHeight, { HudSpec.chatHeight(it.toFloat()).toFloat() }, { ((it - 20.0) / 160.0).coerceIn(0.0, 1.0) })
            bind(mouseSensitivity, profiles.controls.mouse::sensitivity)
            bind(mouseWheelSensitivity, profiles.controls.mouse::scrollSensitivity)
            bind(discreteMouseScroll, profiles.controls.mouse::discreteScroll)
            bind(invertXMouse, profiles.controls.mouse::invertX)
            bind(invertYMouse, profiles.controls.mouse::invertY)
            bind(toggleCrouch, profiles.controls.toggle::sneak)
            bind(toggleSprint, profiles.controls.toggle::sprint)
            bind(toggleAttack, profiles.controls.toggle::attack)
            bind(toggleUse, profiles.controls.toggle::use)
            bind(pauseOnLostFocus, profiles.controls::pauseOnLostFocus)
            bind(autoJump, profiles.controls::autoJump)
            bind(sprintWindow, profiles.controls::sprintWindow)
            bind(rotateWithMinecart, profiles.controls::rotateWithMinecart)
            bind(operatorItemsTab, profiles.controls.interaction::operatorItemsTab)
            bind(allowCursorChanges, gui::allowCursorChanges)
            bind(advancedItemTooltips, gui.hud::advancedItemTooltips)
            bind(improvedTransparency, gui.hud::oit)
            bind(mainHand, session::mainArm, { if (it == "left") Arms.LEFT else Arms.RIGHT }, { it.name.lowercase() })
            bind(allowServerListing, session::playerListing)
            bind(lang, profiles.eros.general::language, { it }, { it.lowercase() })
            bind(useNativeTransport, profiles.other::nativeNetwork)
            val servers = profiles.eros.server.list
            bind(lastServer, servers::lastServer)
            bind(hideServerAddress, servers::hideServerAddress)
            bind(skipMultiplayerWarning, servers::skipMultiplayerWarning)
            val assets = profiles.resources.assets
            bind(resourcePacks, assets::selectedPacks)
            bind(incompatibleResourcePacks, assets::incompatiblePacks)
            bind(highContrast, assets::highContrast)
            bind(directionalAudio, profiles.audio::directional)
            bind(soundDevice, profiles.audio::device)
            bind(musicFrequency, profiles.audio::musicFrequency, { MusicFrequencies.valueOf(it) }, { it.name })
            bind(musicToast, profiles.audio::musicToast, { MusicToasts.of(it) }, { it.option })
            for (category in SoundCategories.VALUES) {
                bindFloat(sounds[category.name.lowercase()] ?: continue, when (category) {
                    SoundCategories.MASTER -> profiles.audio.volume::master
                    SoundCategories.MUSIC -> profiles.audio.volume::music
                    SoundCategories.RECORD -> profiles.audio.volume::record
                    SoundCategories.WEATHER -> profiles.audio.volume::weather
                    SoundCategories.BLOCK -> profiles.audio.volume::block
                    SoundCategories.HOSTILE -> profiles.audio.volume::hostile
                    SoundCategories.NEUTRAL -> profiles.audio.volume::neutral
                    SoundCategories.PLAYER -> profiles.audio.volume::player
                    SoundCategories.AMBIENT -> profiles.audio.volume::ambient
                    SoundCategories.VOICE -> profiles.audio.volume::voice
                    SoundCategories.UI -> profiles.audio.volume::ui
                })
            }
            val skin = session.skin
            bind(skinParts["cape"]!!, skin::cape)
            bind(skinParts["jacket"]!!, skin::jacket)
            bind(skinParts["left_sleeve"]!!, skin::leftSleeve)
            bind(skinParts["right_sleeve"]!!, skin::rightSleeve)
            bind(skinParts["left_pants_leg"]!!, skin::leftPants)
            bind(skinParts["right_pants_leg"]!!, skin::rightPants)
            bind(skinParts["hat"]!!, skin::hat)
        }
        // Unreadable options and those behind a bad line keep the profile values: fallback defaults must not reach them.
        sync(pull = pull || options.fileReadFailed)
    }

    private fun sync(pull: Boolean = false, only: GameOption<*>? = null) {
        syncing = true
        try {
            for (binding in bindings) if (only == null || binding.option === only) try {
                if (pull || options.isUnread(binding.option)) binding.pull() else binding.push()
            } catch (exception: Exception) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not sync option ${binding.option.key}: $exception" }
            }
        } finally {
            syncing = false
        }
    }

    private fun changed(option: GameOption<*>) {
        if (!syncing) sync(only = option)
        if (!option.cycle || options.applyingPreset) return
        if (held.get() > 0) heldBack.set(true) else save()
    }

    /** Runs [changes] without the save each changed cycle option makes at once; the caller saves when it is done, so the client information goes out once. */
    fun <T> holdSaves(changes: () -> T): T {
        held.set(held.get() + 1)
        try {
            return changes()
        } finally {
            held.set(held.get() - 1)
        }
    }

    /**
     * A profile reloaded from its file changes the options as a whole. Their lines follow at once, or the older ones would win at the next start.
     * The information goes out once afterwards, if the reload changed a cycle option or a value the client information carries.
     */
    fun reloaded(profile: Profile, changes: () -> Unit) {
        val options = options
        val lines = if (enabled) options.lines() else emptyList()
        val before = clientInformation()
        heldBack.set(false)
        holdSaves { if (profile is ControlsProfile) reloadedKeys(profile, changes) else changes() }
        val cycled = heldBack.get()
        heldBack.set(false)
        when {
            cycled || clientInformation() != before -> save()
            enabled && options.lines() != lines -> options.save()
        }
    }

    private fun keyNames(controls: ControlsProfile): Map<String, String> {
        val names: MutableMap<String, String> = HashMap()
        for ((id, name) in OptionKeys.BINDINGS) names[id] = OptionKeys.name(controls.bindings[name] ?: continue)
        return names
    }

    /** The key lines follow the bindings that the reload changed. */
    private fun reloadedKeys(controls: ControlsProfile, changes: () -> Unit) {
        val before = keyNames(controls)
        changes()
        if (!enabled) return
        val changed = keyNames(controls).filter { (id, name) -> before[id] != name }
        if (changed.isEmpty()) return
        val owner = options.controlsProfile.value
        if (owner.isNotEmpty() && controls.storage?.name != owner) {
            for (id in changed.keys) controls.keys.remove(id) // the lines kept for it
            return
        }
        for ((id, name) in changed) options.setBinding(id, name)
    }

    /** The option values of the attached profiles that the client information carries. */
    private fun clientInformation(): List<Any?> {
        val profiles = profiles ?: return emptyList()
        val session = profiles.session
        return listOf(
            session.language ?: profiles.eros.general.language,
            profiles.block.viewDistance,
            profiles.gui.chat.chatMode,
            profiles.gui.chat.chatColors,
            session.skin.parts.toSet(),
            session.mainArm,
            session.playerListing,
            profiles.particle.status,
        )
    }

    /**
     * A binding was registered: its options file line sets its key, unless the line still holds the default,
     * in which case the binding (possibly changed in the profile) is written to the line (ui/controls statement 79).
     * Bindings of a [controls] profile that no longer owns the lines are left alone.
     */
    fun syncKey(name: ResourceLocation, binding: KeyBinding, controls: ControlsProfile? = null): Boolean {
        if (!ownsKeys(controls)) return false
        val option = options.keys[OptionKeys.id(name) ?: return false] ?: return false
        savedKey(option, controls)?.let { return OptionKeys.rebind(binding, it) }
        if (option.initial == option.value && !options.isUnread(option)) option.set(OptionKeys.name(binding))
        return false
    }

    private fun ownsKeys(controls: ControlsProfile?): Boolean {
        if (!enabled) return false
        val owner = options.controlsProfile.value
        return owner.isEmpty() || controls == null || controls.storage?.name == owner
    }

    /** The name of the key the line of [option] sets when its binding of [controls] is registered, the unbound key for one no key has; null when it leaves the binding as it is. */
    private fun savedKey(option: KeyOption, controls: ControlsProfile?): String? {
        if (!ownsKeys(controls)) return null
        return options.keyForBinding(option).takeIf { it != option.initial }?.let(OptionKeys::effective)
    }

    /** The saved name of the key [id] is on: that of its binding in [controls] once it is [registered], before that the one it is going to get. */
    fun key(id: String, controls: ControlsProfile, registered: Boolean): String {
        val option = options.keys[id] ?: return GameOptions.KEYS.first { it.first == id }.second
        val name = OptionKeys.BINDINGS[id] ?: return option.value // nothing registers it
        if (!registered) savedKey(option, controls)?.let { return it }
        controls.bindings[name]?.let { return OptionKeys.name(it) }
        return if (enabled && !ownsKeys(controls)) option.initial else OptionKeys.effective(option.value) // the lines of another profile set nothing here
    }

    /** After the window exists: apply the graphics preset (fast, fancy and fabulous overwrite the quality options). */
    fun afterWindow(anisotropyQuirk: Boolean = false) {
        if (!enabled) return
        if (options.fileReadFailed || options.isUnread(options.graphicsPreset)) return
        options.applyPreset(anisotropyQuirk = anisotropyQuirk)
    }

    /** Initial game and resource loading finished. */
    fun finishStartup() {
        if (!enabled) return
        options.finishStartup()
    }

    fun save() {
        if (!enabled) return
        options.save()
        onSave()
    }

    const val FILE = "options.txt"
}
