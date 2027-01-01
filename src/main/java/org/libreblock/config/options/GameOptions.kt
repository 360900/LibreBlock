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

import de.bixilon.kutil.os.OSTypes
import de.bixilon.kutil.os.PlatformInfo
import org.libreblock.config.KeptFiles
import org.libreblock.config.ParseErrors
import org.libreblock.config.SaveQueue
import org.libreblock.config.SettingsNotices
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.util.*

/** The vanilla option set persisted in `options.txt` (ui/options-video). */
class GameOptions(
    val file: Path? = null,
    maxHeap: Long = Runtime.getRuntime().maxMemory(),
    locale: Locale = Locale.getDefault(),
    windows: Boolean = PlatformInfo.OS == OSTypes.WINDOWS,
) {
    private val ordered = ArrayList<GameOption<*>>()
    /** Values the active lookup keeps for bindings read before an abort. */
    private var keysBeforeAbortedLoad = emptyMap<String, String>()
    var applyingPreset = false
        private set

    /** The last disk load could not read the file, so [save] must not replace it. */
    internal var fileReadFailed = false
        private set

    /** The last disk load found no file. */
    internal var absent = false
        private set

    private var fileFromNewerVersion = false

    /** The load left out a line or a value, which the next save would lose. */
    internal var dropped = false

    /** The upgraded lines behind the one that aborted the load, by key, until their option changes; null after a complete load. */
    private var unread: MutableMap<String, String>? = null

    /** Whether an option changed since the load. */
    private var changed = false

    /** Called after any option changed through [GameOption.set]. */
    var onChange: (GameOption<*>) -> Unit = {}

    /** Current maximum GUI scale (the auto scale while a window exists). */
    var maxGuiScale: () -> Int = { Int.MAX_VALUE - 1 }

    val maxDistance = OptionsSpec.maxDistance(maxHeap)

    private fun <O : GameOption<*>> add(option: O, preset: Boolean = false) = option.also { it.owner = this; it.presetControlled = preset; ordered += it }
    private fun bool(key: String, initial: Boolean, preset: Boolean = false) = add(BoolOption(key, initial), preset)
    private fun unit(key: String, initial: Double) = add(UnitOption(key, initial))
    private fun int(key: String, initial: Int, min: Int, max: Int, preset: Boolean = false) = add(IntOption(key, initial, min, max), preset)
    private fun mod(key: String, initial: Int, size: Int, preset: Boolean = false) = add(ModIntOption(key, initial, size), preset)
    private fun enum(key: String, initial: String, vararg values: String) = add(EnumOption(key, initial, values.toList()))
    private fun rawBool(key: String, initial: Boolean) = add(RawBoolOption(key, initial))

    val ao = bool("ao", true, true)
    val biomeBlendRadius = int("biomeBlendRadius", 2, 0, 7, true)
    val chunkSectionFadeInTime = add(SteppedOption.linear("chunkSectionFadeInTime", 0.75, 0, 40, 20.0))
    val cutoutLeaves = bool("cutoutLeaves", true, true)
    val enableVsync = bool("enableVsync", true)
    val entityDistanceScaling = add(SteppedOption.linear("entityDistanceScaling", 1.0, 2, 20, 4.0), true)
    val entityShadows = bool("entityShadows", true, true)
    val forceUnicodeFont = bool("forceUnicodeFont", false)
    val japaneseGlyphVariants = bool("japaneseGlyphVariants", locale.language.equals("ja", ignoreCase = true))
    val fov = add(FovOption("fov", 70))
    val fovEffectScale = add(DoubleOption("fovEffectScale", 1.0, 0.0, 1.0))
    val darknessEffectScale = add(SquaredUnitOption("darknessEffectScale", 1.0))
    val glintSpeed = unit("glintSpeed", 0.5)
    val glintStrength = unit("glintStrength", 0.75)
    val preferredGraphicsBackend = enum("preferredGraphicsBackend", "default", "default", "opengl", "vulkan")
    private val preferDXGIPresent = bool("preferDXGIPresent", false) // only kept in the file
    val graphicsPreset = enum("graphicsPreset", FANCY, FAST, FANCY, FABULOUS, CUSTOM)
    val prioritizeChunkUpdates = mod("prioritizeChunkUpdates", 0, 3, true)
    val fullscreen = bool("fullscreen", false)
    val exclusiveFullscreen = bool("exclusiveFullscreen", false)
    private val macFullscreenMenuVisibility = bool("macFullscreenMenuVisibility", false) // only kept in the file
    val gamma = unit("gamma", 0.5)
    val guiScale = add(ClampedIntOption("guiScale", 0, 0) { maxGuiScale() })
    val debugGuiScale = add(ClampedIntOption("debugGuiScale", 0, -1) { maxGuiScale() })
    val maxAnisotropyBit = int("maxAnisotropyBit", 2, 1, 3, true)
    val textureFiltering = mod("textureFiltering", 0, 3, true)
    val maxFps = add(SteppedIntOption("maxFps", 120, 10, OptionsSpec.UNLIMITED_FPS, 10))
    val improvedFog = bool("improvedFog", true, true)
    val improvedTransparency = bool("improvedTransparency", false, true)
    val inactivityFpsLimit = enum("inactivityFpsLimit", AFK, "minimized", AFK)
    val mipmapLevels = int("mipmapLevels", 4, 0, 4, true)
    val narrator = mod("narrator", 0, 4)
    val particles = mod("particles", 0, 3, true)
    val reducedDebugInfo = bool("reducedDebugInfo", false)
    val renderClouds = add(CloudsOption("renderClouds", "true"), true)
    val cloudRange = int("cloudRange", 128, 2, 128, true)
    val renderDistance = int("renderDistance", 12, 2, maxDistance, true)
    val simulationDistance = int("simulationDistance", 12, OptionsSpec.simulationMinDistance(), maxDistance, true)
    val screenEffectScale = unit("screenEffectScale", 1.0)
    val soundDevice = add(StringOption("soundDevice", ""))
    val vignette = bool("vignette", true)
    val weatherRadius = int("weatherRadius", 10, 3, 10, true)

    val autoJump = bool("autoJump", false)
    val rotateWithMinecart = bool("rotateWithMinecart", false)
    val operatorItemsTab = bool("operatorItemsTab", false)
    val autoSuggestions = bool("autoSuggestions", true)
    val chatColors = bool("chatColors", true)
    val chatLinks = bool("chatLinks", true)
    val chatLinksPrompt = bool("chatLinksPrompt", true)
    val discreteMouseScroll = bool("discrete_mouse_scroll", false)
    val invertXMouse = bool("invertXMouse", false)
    val invertYMouse = bool("invertYMouse", false)
    val realmsNotifications = bool("realmsNotifications", true)
    val showSubtitles = bool("showSubtitles", false)
    val directionalAudio = bool("directionalAudio", false)
    val bobView = bool("bobView", true)
    val toggleCrouch = bool("toggleCrouch", false)
    val toggleSprint = bool("toggleSprint", false)
    val toggleAttack = bool("toggleAttack", false)
    val toggleUse = bool("toggleUse", false)
    val sprintWindow = int("sprintWindow", 7, 0, 10)
    val darkMojangStudiosBackground = bool("darkMojangStudiosBackground", false)
    val hideLightningFlashes = bool("hideLightningFlashes", false)
    val hideSplashTexts = bool("hideSplashTexts", false)
    val mouseSensitivity = unit("mouseSensitivity", 0.5)
    val damageTiltStrength = unit("damageTiltStrength", 1.0)
    val highContrast = bool("highContrast", false)
    val highContrastBlockOutline = bool("highContrastBlockOutline", false)
    val narratorHotkey = bool("narratorHotkey", true)
    val resourcePacks = add(StringListOption("resourcePacks"))
    val incompatibleResourcePacks = add(StringListOption("incompatibleResourcePacks"))
    val lastServer = add(RawStringOption("lastServer", ""))
    val lang = add(RawStringOption("lang", "en_us"))
    val chatVisibility = mod("chatVisibility", 0, 3)
    val chatOpacity = unit("chatOpacity", 1.0)
    val chatLineSpacing = unit("chatLineSpacing", 0.0)
    val textBackgroundOpacity = unit("textBackgroundOpacity", 0.5)
    val backgroundForChatOnly = bool("backgroundForChatOnly", true)
    val hideServerAddress = rawBool("hideServerAddress", false)
    val advancedItemTooltips = rawBool("advancedItemTooltips", false)
    val pauseOnLostFocus = rawBool("pauseOnLostFocus", true)
    val overrideWidth = add(RawIntOption("overrideWidth", 0))
    val overrideHeight = add(RawIntOption("overrideHeight", 0))
    val chatHeightFocused = unit("chatHeightFocused", 1.0)
    val chatDelay = add(SteppedOption.linear("chatDelay", 0.0, 0, 60, 10.0))
    val chatHeightUnfocused = unit("chatHeightUnfocused", 70.0 / 160.0)
    val chatScale = unit("chatScale", 1.0)
    val chatWidth = unit("chatWidth", 1.0)
    val notificationDisplayTime = add(SteppedOption.linear("notificationDisplayTime", 1.0, 5, 100, 10.0))
    val useNativeTransport = rawBool("useNativeTransport", true)
    val mainHand = enum("mainHand", "right", "left", "right")
    val attackIndicator = mod("attackIndicator", 1, 3)
    val tutorialStep = add(TutorialStepOption("tutorialStep"))
    val mouseWheelSensitivity = add(SteppedOption.logarithmic("mouseWheelSensitivity", 1.0, -200, 100))
    val allowCursorChanges = bool("allowCursorChanges", true)
    val quitShortcuts = bool("quitShortcuts", true)
    val ctrlClickEmulatesRightClick = bool("ctrlClickEmulatesRightClick", false)
    val glDebugVerbosity = add(RawIntOption("glDebugVerbosity", 1))
    val skipMultiplayerWarning = rawBool("skipMultiplayerWarning", false)
    val hideMatchedNames = bool("hideMatchedNames", true)
    val joinedFirstServer = rawBool("joinedFirstServer", false)
    val syncChunkWrites = rawBool("syncChunkWrites", windows)
    val showAutosaveIndicator = bool("showAutosaveIndicator", true)
    val allowServerListing = bool("allowServerListing", true)
    private val inGameNotification = add(RawStringOption("inGameNotification", "false")) // only kept in the file
    private val sharePresence = add(RawStringOption("sharePresence", "\"all\"")) // only kept in the file
    val onlyShowSecureChat = bool("onlyShowSecureChat", false)
    val saveChatDrafts = bool("saveChatDrafts", false)
    val panoramaScrollSpeed = unit("panoramaScrollSpeed", 1.0)
    val telemetryOptInExtra = bool("telemetryOptInExtra", false)
    val onboardAccessibility = rawBool("onboardAccessibility", true)
    val menuBackgroundBlurriness = int("menuBackgroundBlurriness", 5, 0, 10, true)
    val startedCleanly = rawBool("startedCleanly", true)
    val musicToast = enum("musicToast", "never", "never", "pause", "pause_and_toast")
    val musicFrequency = enum("musicFrequency", "DEFAULT", "DEFAULT", "FREQUENT", "CONSTANT")

    val keys: Map<String, KeyOption> = KEYS.associate { (id, name) -> id to add(KeyOption(id, name)) }
    private val friendsKey = add(RawStringOption("key_key.friends", "key.keyboard.o")) // only kept in the file
    /** The controls profile the key lines belong to, empty when unknown. */
    val controlsProfile = add(RawStringOption("controlsProfile", ""))
    val sounds: Map<String, UnitOption> = SOUND_CATEGORIES.associateWith { add(UnitOption("soundCategory_$it", 1.0)) }
    val skinParts: Map<String, RawBoolOption> = SKIN_PARTS.associateWith { rawBool("modelPart_$it", true) }
    val fullscreenResolution = add(FullscreenResolutionOption("fullscreenResolution"))

    val options: List<GameOption<*>> get() = ordered

    operator fun get(key: String) = ordered.find { it.key == key }

    internal fun keyForBinding(option: KeyOption) = keysBeforeAbortedLoad[option.id] ?: option.value

    internal fun setBinding(id: String, name: String) {
        keysBeforeAbortedLoad = keysBeforeAbortedLoad - id
        val option = keys[id] ?: return
        unread?.remove(option.key)
        option.set(name)
    }

    internal fun isUnread(option: GameOption<*>) = unread?.containsKey(option.key) == true

    /** The saved key names by binding id, without the unread ones that name no key. */
    internal fun keyNames(): Map<String, String> {
        val names = LinkedHashMap<String, String>()
        for ((id, option) in keys) {
            names[id] = try {
                unread?.get(option.key)?.let(KeyNames::resolve) ?: option.value
            } catch (_: IndexOutOfBoundsException) {
                continue
            }
        }
        return names
    }

    internal fun changed(option: GameOption<*>) {
        changed = true
        unread?.remove(option.key)
        if (option.presetControlled && !applyingPreset) {
            graphicsPreset.value = CUSTOM
            unread?.remove(graphicsPreset.key)
        }
        onChange(option)
    }

    /** Selects [preset] and overwrites the 18 preset-controlled options with its values, without saving; `custom` changes nothing else. */
    fun applyPreset(preset: String = graphicsPreset.value, anisotropyQuirk: Boolean) {
        applyingPreset = true
        try {
            graphicsPreset.set(preset)
            val values = OptionsSpec.preset(preset, anisotropyQuirk) ?: return
            biomeBlendRadius.set(values.biomeBlendRadius)
            renderDistance.set(values.renderDistance)
            prioritizeChunkUpdates.set(values.prioritizeChunkUpdates)
            simulationDistance.set(values.simulationDistance)
            ao.set(values.smoothLighting)
            renderClouds.set(values.clouds)
            particles.set(values.particles)
            mipmapLevels.set(values.mipmapLevels)
            entityShadows.set(values.entityShadows)
            entityDistanceScaling.set(values.entityDistanceScaling)
            menuBackgroundBlurriness.set(values.menuBackgroundBlurriness)
            cloudRange.set(values.cloudRange)
            cutoutLeaves.set(values.cutoutLeaves)
            improvedFog.set(values.improvedFog)
            improvedTransparency.set(values.improvedTransparency)
            weatherRadius.set(values.weatherRadius)
            maxAnisotropyBit.set(values.maxAnisotropyBit)
            textureFiltering.set(values.textureFiltering)
        } finally {
            applyingPreset = false
        }
    }

    /** Reads `options.txt` lines; returns false when loading aborts. */
    fun load(lines: List<String>): Boolean = load(lines, fromDisk = false)

    private fun load(lines: List<String>, fromDisk: Boolean): Boolean {
        val raw = LinkedHashMap<String, String>()
        dropped = false
        var bad = 0
        for ((index, line) in lines.withIndex()) {
            val colon = line.indexOf(':')
            if (colon < 0) {
                if (line.isNotBlank()) dropped = true
                if (++bad <= MAX_REPORTED) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Skipping bad option in line ${index + 1}" }
                continue
            }
            raw[line.substring(0, colon)] = line.substring(colon + 1)
        }
        if (bad > MAX_REPORTED) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Skipping ${bad - MAX_REPORTED} more bad options" }
        unread = null
        changed = false
        val version = OptionsFixer.version(raw)
        if (fromDisk) fileFromNewerVersion = version > DATA_VERSION
        try {
            OptionsFixer.upgrade(raw, version)
        } catch (exception: Exception) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Failed to upgrade options: ${ParseErrors.describe(exception)}" }
            dropped = true
            return false
        }
        val previousKeys = keys.mapValues { (_, option) -> keyForBinding(option) }
        var current = 0
        try {
            for ((index, option) in ordered.withIndex()) {
                current = index
                option.read(raw[option.key] ?: continue)
            }
        } catch (exception: Exception) {
            if (exception !is OptionsSyntaxException && exception !is IndexOutOfBoundsException) throw exception
            keysBeforeAbortedLoad = previousKeys.filter { (id, name) -> keys.getValue(id).value != name }
            val unread = ordered.drop(current + 1).mapNotNull { option -> raw[option.key]?.let { option.key to it } }.toMap(HashMap())
            // startup keeps the line that aborts the load, so these lines behind it must count at every start
            if (fromDisk) for (option in listOf(startedCleanly, controlsProfile)) unread.remove(option.key)?.let { option.read(it) }
            this.unread = unread
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Failed to load options: ${(exception as? OptionsSyntaxException)?.message ?: ParseErrors.describe(exception)} in ${ordered[current].key}" }
            if (fromDisk) SettingsNotices += SettingsNotices.Notice(SettingsNotices.PARTIAL, file?.fileName.toString())
            return false
        }
        keysBeforeAbortedLoad = emptyMap()
        return true
    }

    /** The options of a profiling capture's `client/options.txt` (spec other/gaps-9, Data and identifiers), sorted by name. */
    fun profilingDump(): List<Pair<String, String>> {
        val dumped = ordered.take(REPORTED) + listOf(fullscreenResolution, glDebugVerbosity, overrideHeight, overrideWidth, syncChunkWrites, useNativeTransport)
        val entries = dumped.map { it.key to if (it === fullscreenResolution) fullscreenResolution.value.toString() else it.write() }
        return (entries + (resourcePacks.key to resourcePacks.value.joinToString(", ", "[", "]"))).sortedBy { it.first }
    }

    fun lines(): List<String> {
        val lines = ArrayList<String>(ordered.size + 1)
        lines += "$VERSION:$DATA_VERSION"
        for (option in ordered) lines += line(option) ?: continue
        return lines
    }

    private fun line(option: GameOption<*>) = if (option === fullscreenResolution && !isUnread(option) && fullscreenResolution.mode() == null) null else savedLine(option)

    /** Reads `options.txt`; a read failure blocks [save] until a later load reads it or finds it absent. */
    @Synchronized
    fun load(): Boolean {
        val file = file ?: return true
        val bytes: ByteArray?
        val lines = try {
            // A dangling link is unreadable, not absent.
            bytes = SaveQueue.instance.waiting(file) ?: KeptFiles.readable(file).let { if (Files.notExists(it, LinkOption.NOFOLLOW_LINKS)) null else Files.readAllBytes(it) }
            bytes?.let { splitLines(decode(it)) }
        } catch (exception: IOException) {
            fileReadFailed = true
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Failed to load options, saving disabled until reload: $exception" }
            SettingsNotices += SettingsNotices.Notice(SettingsNotices.UNREADABLE, file.fileName.toString())
            return false
        }
        fileReadFailed = false
        absent = bytes == null
        content = bytes ?: text(lines()).toByteArray(Charsets.UTF_8) // another client may create it before this one saves
        if (lines != null) return load(lines, fromDisk = true).also {
            if (!fullscreenResolution.value.isNullOrBlank() && fullscreenResolution.mode() == null) {
                Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not read the fullscreen resolution ${fullscreenResolution.value}, using the mode of the desktop" }
            }
            if (dropped || unread != null) keep(file)
            if (version(decode(bytes!!)) < DATA_VERSION) content = text(lines()).toByteArray(Charsets.UTF_8) // another client upgrades it as well
        }
        unread = null
        fileFromNewerVersion = false
        return true
    }

    /**
     * Takes the values of older settings that are not in the file yet by [pull], in place of the defaults, and then [lines] by key, which may hold a default the player chose.
     * The preset gives its values to the options it controls that were never changed, and none if one was. Another client that does the same finds no change made here.
     */
    @Synchronized
    internal fun carry(lines: Map<String, String>, pull: () -> Unit) {
        pull()
        for (option in ordered) try {
            option.read(lines[option.key] ?: continue)
        } catch (error: RuntimeException) {
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not take over the option ${option.key}: ${ParseErrors.describe(error)}" }
        }
        val chosen = ordered.filter { it.presetControlled && (it.value != it.initial || it.key in lines) }
        if (chosen.isNotEmpty()) {
            val values = chosen.map { it to it.write() }
            val onChange = onChange
            this.onChange = {}
            applyPreset(FANCY, anisotropyQuirk = false)
            this.onChange = onChange
            for ((option, value) in values) option.read(value)
            graphicsPreset.value = CUSTOM
        }
        content = text(lines()).toByteArray(Charsets.UTF_8)
    }

    /** Called once the file has the options, after each save. */
    internal var onSaved: () -> Unit = {}

    /** The file as this client read or saved it last: only the lines that are different by now are changes made here. */
    private var content: ByteArray? = null

    /** [other] with the lines that are different in [own] than in [base]: all others may have been changed by another client since. */
    private fun merged(file: Path, base: ByteArray?, own: ByteArray, other: ByteArray?): ByteArray {
        if (base == null || other == null) return own
        val text = try {
            decode(other)
        } catch (_: IOException) {
            val kept = KeptFiles.copy(file, ".corrupt")
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "The options were damaged since they were loaded, the file was kept as $kept" }
            SettingsNotices += SettingsNotices.Notice(SettingsNotices.DROPPED, kept.fileName.toString())
            return own
        }
        val version = version(text)
        val before = when {
            version == version(base.toString(Charsets.UTF_8)) -> byKey(base)
            version > DATA_VERSION -> emptyMap() // its values may mean something else: only the lines this client does not know stay
            else -> return own
        }
        val mine = byKey(own)
        val left = LinkedHashMap(mine)
        val lines = ArrayList<String>()
        for (line in splitLines(text)) {
            val key = line.substringBefore(':')
            val changed = ':' in line && key != VERSION && mine[key] != before[key]
            left -= key
            lines += if (changed) mine[key] ?: continue else line
        }
        for ((key, line) in left) if (line != before[key] || key != fullscreenResolution.key && key != controlsProfile.key) lines += line // those two have no line without a value
        return text(lines, if ("\r\n" in text) "\r\n" else "\n").toByteArray(Charsets.UTF_8)
    }

    private fun byKey(bytes: ByteArray) = splitLines(bytes.toString(Charsets.UTF_8)).filter { ':' in it }.associateBy { it.substringBefore(':') }

    private fun version(text: String) = OptionsFixer.version(text.lineSequence().filter { it.startsWith("$VERSION:") }.associate { VERSION to it.substringAfter(':') })

    private fun splitLines(text: String) = text.lines().let { if (it.last().isEmpty()) it.dropLast(1) else it }

    private fun text(lines: List<String>, separator: String = System.lineSeparator()) = lines.joinToString(separator, postfix = separator)

    /** Fails on bytes that are no text. */
    private fun decode(bytes: ByteArray) = Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString()

    /** Copies the damaged [file] before a save drops what could not be read; [save] leaves it alone where that fails. */
    private fun keep(file: Path) {
        val kept = try {
            KeptFiles.copy(file, ".corrupt")
        } catch (exception: IOException) {
            fileReadFailed = true
            Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Can not keep a copy of the damaged options, saving disabled until reload: $exception" }
            SettingsNotices += SettingsNotices.Notice(SettingsNotices.UNREADABLE, file.fileName.toString())
            return
        }
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "The damaged options were kept as $kept" }
        if (unread == null) SettingsNotices += SettingsNotices.Notice(SettingsNotices.DROPPED, kept.fileName.toString()) // else told as partial
    }

    /**
     * Writes all options; a file from a newer version keeps its version and the lines this client does not know.
     * A file whose load aborted stays as it is until an option changes, and then keeps its unread lines.
     * Returns false if the file could not be written; the client writes it in the background, and calls [written] once that is done.
     */
    @Synchronized
    fun save(written: () -> Unit = {}): Boolean {
        if (unread == null || changed) return save(ordered, written)
        written()
        return true
    }

    /** Writes the lines of [changed] into a file from a newer version or one whose load aborted, or all options into any other. */
    private fun save(changed: List<GameOption<*>>, written: () -> Unit = {}): Boolean {
        val file = file ?: return true
        if (fileReadFailed) return false
        try {
            file.parent?.let { Files.createDirectories(it) }
            val newer = readNewer(file)
            fileFromNewerVersion = newer != null
            val kept = newer ?: if (unread != null && changed !== ordered) decode(SaveQueue.instance.read(file)) else null
            val bytes = (if (kept != null) update(kept, changed) else text(lines())).toByteArray(Charsets.UTF_8)
            SaveQueue.instance.save(file, bytes, content, { base, own, other -> merged(file, base, own, other) }, done = { saved(file, it); if (it == null) written() })
            content = bytes
        } catch (exception: Exception) {
            saved(file, exception)
            return false
        }
        return true
    }

    private fun saved(file: Path, error: Throwable?) {
        if (error != null) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Failed to save options: $error" }
        SettingsNotices.saved(file, error)
        if (error == null) onSaved()
    }

    /** The text of [file] if a newer version wrote it. */
    private fun readNewer(file: Path): String? {
        if (SaveQueue.instance.waiting(file) == null && Files.notExists(KeptFiles.readable(file))) return null
        val text = try {
            decode(SaveQueue.instance.read(file))
        } catch (exception: IOException) {
            if (fileFromNewerVersion) throw exception
            return null
        }
        return if (version(text) > DATA_VERSION) text else null
    }

    /** [text] with the lines of [changed] replaced in place, or added at the end; all other lines stay as they are. */
    private fun update(text: String, changed: List<GameOption<*>>): String {
        val separator = if ("\r\n" in text) "\r\n" else "\n"
        val missing = changed.associateByTo(LinkedHashMap()) { it.key }
        val options = missing.toMap()
        val next = ArrayList<String>()
        for (line in splitLines(text)) {
            val option = if (':' in line) options[line.substringBefore(':')] else null
            if (option == null) {
                next += line
                continue
            }
            missing -= option.key
            next += savedLine(option) ?: continue
        }
        for (option in missing.values) next += savedLine(option) ?: continue
        return text(next, separator)
    }

    private fun savedLine(option: GameOption<*>): String? {
        unread?.get(option.key)?.let { return "${option.key}:$it" }
        if (option === fullscreenResolution && fullscreenResolution.value == null) return null
        if (option === controlsProfile && controlsProfile.value.isEmpty()) return null
        return "${option.key}:${option.write()}"
    }

    /** Clean-boot guard run right after loading at startup; returns the previous clean-startup flag. */
    @Synchronized
    fun beginStartup(): Boolean {
        val clean = startedCleanly.value
        startedCleanly.value = false
        if (!clean) {
            fullscreen.value = false
            fullscreenResolution.value = null
            unread?.keys?.removeAll(setOf(fullscreen.key, fullscreenResolution.key))
        }
        save(if (clean) listOf(startedCleanly) else listOf(startedCleanly, fullscreen, fullscreenResolution))
        return clean
    }

    @Synchronized
    fun finishStartup() {
        startedCleanly.value = true
        save(listOf(startedCleanly))
    }

    companion object {
        const val VERSION = "version"
        const val REPORTED = 42
        const val MAX_REPORTED = 10
        const val DATA_VERSION = 5136
        const val FAST = "fast"
        const val FANCY = "fancy"
        const val FABULOUS = "fabulous"
        const val CUSTOM = "custom"
        const val AFK = "afk"

        val SOUND_CATEGORIES = listOf("master", "music", "record", "weather", "block", "hostile", "neutral", "player", "ambient", "voice", "ui")
        val SKIN_PARTS = listOf("cape", "jacket", "left_sleeve", "right_sleeve", "left_pants_leg", "right_pants_leg", "hat")

        val KEYS = listOf(
            "key.attack" to "key.mouse.left", "key.use" to "key.mouse.right", "key.forward" to "key.keyboard.w", "key.left" to "key.keyboard.a",
            "key.back" to "key.keyboard.s", "key.right" to "key.keyboard.d", "key.jump" to "key.keyboard.space", "key.sneak" to "key.keyboard.left.shift",
            "key.sprint" to "key.keyboard.left.control", "key.drop" to "key.keyboard.q", "key.inventory" to "key.keyboard.e", "key.chat" to "key.keyboard.t",
            "key.playerlist" to "key.keyboard.tab", "key.pickItem" to "key.mouse.middle", "key.command" to "key.keyboard.slash",
            "key.otherPlayers" to "key.keyboard.p", "key.toggleGui" to "key.keyboard.f1", "key.toggleSpectatorShaderEffects" to "key.keyboard.f4", "key.screenshot" to "key.keyboard.f2",
            "key.togglePerspective" to "key.keyboard.f5", "key.smoothCamera" to KeyNames.UNKNOWN, "key.fullscreen" to "key.keyboard.f11", "key.spectatorOutlines" to KeyNames.UNKNOWN,
            "key.spectatorHotbar" to "key.mouse.middle", "key.swapOffhand" to "key.keyboard.f", "key.repeatRecipeOrTrade" to "key.keyboard.r", "key.saveToolbarActivator" to "key.keyboard.c",
            "key.loadToolbarActivator" to "key.keyboard.x", "key.advancements" to "key.keyboard.l", "key.quickActions" to "key.keyboard.g",
            "key.debug.overlay" to "key.keyboard.f3", "key.debug.modifier" to "key.keyboard.f3",
        ) + (1..9).map { "key.hotbar.$it" to "key.keyboard.$it" } + listOf(
            "key.debug.reloadChunk" to "key.keyboard.a", "key.debug.showHitboxes" to "key.keyboard.b", "key.debug.clearChat" to "key.keyboard.d", "key.debug.crash" to "key.keyboard.c",
            "key.debug.showChunkBorders" to "key.keyboard.g", "key.debug.showAdvancedTooltips" to "key.keyboard.h", "key.debug.copyRecreateCommand" to "key.keyboard.i",
            "key.debug.spectate" to "key.keyboard.n", "key.debug.switchGameMode" to "key.keyboard.f4", "key.debug.debugOptions" to "key.keyboard.f6", "key.debug.focusPause" to "key.keyboard.p",
            "key.debug.dumpDynamicTextures" to "key.keyboard.s", "key.debug.reloadResourcePacks" to "key.keyboard.t", "key.debug.profiling" to "key.keyboard.l",
            "key.debug.copyLocation" to "key.keyboard.c", "key.debug.dumpVersion" to "key.keyboard.v", "key.debug.profilingChart" to "key.keyboard.1", "key.debug.fpsCharts" to "key.keyboard.2",
            "key.debug.networkCharts" to "key.keyboard.3", "key.debug.lightmapTexture" to "key.keyboard.4", "key.debug.improvedTransparency" to "key.keyboard.x",
            "key.debug.environmentAttributeOptions" to "key.keyboard.5",
        ) + listOf("key.zoom" to "key.keyboard.c") // LibreBlock's own bindings come after the game's
    }
}
