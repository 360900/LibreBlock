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

package org.libreblock.gui.rendering.gui.hud.elements.other.debug

import org.libreblock.camera.target.targets.BlockTarget
import org.libreblock.camera.target.targets.EntityTarget
import org.libreblock.config.key.KeyActions
import org.libreblock.config.key.KeyBinding
import org.libreblock.config.key.KeyCodes
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.profile.ProfileOptions
import org.libreblock.data.chat.message.internal.DebugChatMessage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.gui.eros.crash.ErosCrashReport.Companion.crash
import org.libreblock.gui.rendering.RenderContext
import org.libreblock.gui.rendering.gui.GUIRenderer
import org.libreblock.gui.rendering.gui.gui.LayoutedGUIElement
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerGUIManager
import org.libreblock.gui.rendering.gui.gui.screen.container.ContainerScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.DebugOptionsScreen
import org.libreblock.gui.rendering.gui.gui.screen.menu.debug.GameModeSwitcherScreen
import org.libreblock.gui.rendering.gui.hud.elements.chat.ChatElement
import org.libreblock.gui.rendering.gui.input.ModifierKeys
import org.libreblock.gui.rendering.input.key.DebugKeyBindings
import org.libreblock.gui.rendering.input.key.KeyDisplayNames
import org.libreblock.gui.rendering.reload.ResourceReloadManager
import org.libreblock.input.controls.DebugActions
import org.libreblock.modding.event.events.chat.ChatMessageEvent
import org.libreblock.protocol.packets.c2s.play.block.BlockNbtC2SP
import org.libreblock.protocol.packets.c2s.play.entity.EntityNbtC2SP
import org.libreblock.protocol.packets.c2s.play.entity.player.ChangeGameModeC2SP
import org.libreblock.terminal.RunConfiguration
import org.libreblock.util.json.Jackson
import org.libreblock.util.system.SystemUtil
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Hold-to-crash timer of spec ui/debug-overlay, Behavior 6.3. */
class DebugCrashHold {
    private var start = -1L
    private var printed = 0

    sealed interface Action {
        data object Warning : Action
        data class Countdown(val seconds: Long) : Action
        data object Crash : Action
    }

    fun press(now: Long) {
        start = now
        printed = 0
    }

    fun release() {
        start = -1L
    }

    fun suppressing(now: Long) = start >= 0 && now - start > 100

    fun tick(now: Long): Action? {
        if (start < 0) return null
        val elapsed = now - start
        if (elapsed > 10000) return Action.Crash.also { release() }
        if (elapsed < 1000L * (printed + 1)) return null
        printed = (elapsed / 1000).toInt()
        if (printed == 1) return Action.Warning
        return Action.Countdown((10000 - elapsed + 999) / 1000)
    }
}

/** Rebound modifier vs overlay toggle key semantics of spec ui/debug-overlay, Behavior 6.1 and 6.2. */
class DebugOverlayToggle(
    var modifierKey: KeyCodes? = KeyCodes.KEY_F3,
    var toggleKey: KeyCodes? = KeyCodes.KEY_F3,
) {
    private var chordFired = false

    fun markChord() {
        chordFired = true
    }

    fun onKey(code: KeyCodes, pressed: Boolean): Boolean {
        val toggle = toggleKey ?: return false
        if (code != toggle) return false
        if (modifierKey == toggle) {
            if (pressed) {
                chordFired = false
                return false
            }
            val shouldToggle = !chordFired
            chordFired = false
            return shouldToggle
        }
        return pressed
    }
}

/** Debug chords of spec ui/debug-overlay, Behavior 6. */
class DebugShortcuts(private val context: RenderContext) {
    private val session = context.requireSession()
    val crash = DebugCrashHold()
    @Volatile var profiling = false
        private set
    private var profilingStart = 0L
    private val profilingFrames = mutableListOf<Map<String, Long>>()

    fun crashSuppressing() = crash.suppressing(now())

    fun register() {
        chord("debug_copy_location", KeyCodes.KEY_C) {
            crash.press(now())
            if (blocked()) return@chord
            val physics = session.player.physics
            val position = physics.position
            SystemUtil.api?.setClipboard(DebugFormat.copyLocation(session.world.name.toString(), position.x, position.y, position.z, physics.rotation.yaw, physics.rotation.pitch))
            feedback("debug.copy_location.message")
        }
        chord("debug_advanced_tooltips", KeyCodes.KEY_H) {
            ContainerGUIManager.advancedTooltips = !ContainerGUIManager.advancedTooltips
            feedback(if (ContainerGUIManager.advancedTooltips) "debug.advanced_tooltips.on" else "debug.advanced_tooltips.off")
        }
        chord("debug_inspect", KeyCodes.KEY_I) { inspect() }
        chord("debug_profiling", KeyCodes.KEY_L) { toggleProfiling() }
        chord("debug_spectate", KeyCodes.KEY_N) {
            if (session.player.permissionLevel < GameModeSwitcherScreen.GAME_MASTER) return@chord feedback("debug.creative_spectator.error")
            session.connection.send(ChangeGameModeC2SP(DebugActions.spectatorSwitch(session.player.gamemode, session.player.previousGamemode)))
        }
        chord("debug_focus_pause", KeyCodes.KEY_P) {
            val controls = context.environment.profiles.controls
            controls.pauseOnLostFocus = !controls.pauseOnLostFocus
            context.environment.profiles.gui.hud.pauseOnLostFocus = controls.pauseOnLostFocus
            GameOptionsManager.save()
            feedback(if (controls.pauseOnLostFocus) "debug.pause_focus.on" else "debug.pause_focus.off")
        }
        chord("debug_dump_textures", KeyCodes.KEY_S) { dumpTextures() }
        chord("debug_reload_resources", KeyCodes.KEY_T) {
            feedback("debug.reload_resourcepacks.message")
            context.renderer[GUIRenderer]?.reloadAtlas()
            context.reloadManager.requestReload(ResourceReloadManager.ReloadReason.MANUAL)
        }
        chord("debug_version", KeyCodes.KEY_V) {
            feedback("debug.version.header")
            message("${RunConfiguration.APPLICATION_NAME} ${session.version.name} (protocol ${session.version.protocolId})")
        }
        chord("debug_oit", KeyCodes.KEY_X) {
            val option = GameOptionsManager.options.improvedTransparency
            option.set(!option.value)
            GameOptionsManager.save()
            feedback(if (option.value) "debug.improvedTransparency.on" else "debug.improvedTransparency.off")
        }
        chord("debug_gamemode_switcher", KeyCodes.KEY_F4) {
            val renderer = context.renderer[GUIRenderer] ?: return@chord
            if (renderer.gui.elementOrder.isNotEmpty()) return@chord
            if (session.player.permissionLevel < GameModeSwitcherScreen.GAME_MASTER) return@chord feedback("debug.gamemodes.error")
            renderer.gui.push(GameModeSwitcherScreen(renderer))
        }
        chord("debug_options", KeyCodes.KEY_F6, ignoreConsumer = true) {
            val gui = context.renderer[GUIRenderer]?.gui ?: return@chord
            val top = gui.elementOrder.firstOrNull()
            if (top is LayoutedGUIElement<*> && top.element is DebugOptionsScreen) return@chord gui.pop()
            if (top != null && !top.canPop && (top as? LayoutedGUIElement<*>)?.layout !is ContainerScreen<*>) return@chord
            gui.open(DebugOptionsScreen)
        }
        chord("debug_environment_attributes", KeyCodes.KEY_5) {
            if (!context.debug.restricted || blocked()) return@chord
            message("Environment attributes debug screen unavailable")
        }
    }

    private fun inspect() {
        if (blocked()) return
        val target = session.camera.target.target ?: return
        val shift = context.input.isKeyDown(ModifierKeys.SHIFT)
        val hasPermission = session.player.permissionLevel >= 2
        when (target) {
            is BlockTarget -> {
                val pos = target.blockPosition
                val id = target.state.block.identifier.toString()
                val props = target.state.properties.entries.sortedBy { it.key.name }.associate { (k, v) ->
                    k.name to if (v is Enum<*>) v.name.lowercase() else v.toString()
                }
                if (hasPermission && !shift && target.entity != null) {
                    val tx = session.debugSubscriber.registerTagQuery { nbt ->
                        val tag = (nbt as? Map<*, *>)?.let { Jackson.MAPPER.writeValueAsString(it) }
                        SystemUtil.api?.setClipboard(DebugFormat.setblockCommand(pos.x, pos.y, pos.z, id, props, tag))
                        feedback("debug.inspect.server.block")
                    }
                    session.connection.send(BlockNbtC2SP(tx, pos))
                } else {
                    SystemUtil.api?.setClipboard(DebugFormat.setblockCommand(pos.x, pos.y, pos.z, id, props))
                    feedback("debug.inspect.client.block")
                }
            }

            is EntityTarget -> {
                val entity = target.entity
                val id = entity.type.identifier.toString()
                val pos = entity.physics.position
                val entityId = entity.id
                if (hasPermission && !shift && entityId != null) {
                    val tx = session.debugSubscriber.registerTagQuery { nbt ->
                        @Suppress("UNCHECKED_CAST")
                        val stripped = (nbt as? Map<String, Any?>)?.let { DebugFormat.stripEntityNbt(it) }
                        val tag = stripped?.takeIf { it.isNotEmpty() }?.let { Jackson.MAPPER.writeValueAsString(it) }
                        SystemUtil.api?.setClipboard(DebugFormat.summonCommand(id, pos.x, pos.y, pos.z, tag))
                        feedback("debug.inspect.server.entity")
                    }
                    session.connection.send(EntityNbtC2SP(tx, entityId))
                } else {
                    SystemUtil.api?.setClipboard(DebugFormat.summonCommand(id, pos.x, pos.y, pos.z))
                    feedback("debug.inspect.client.entity")
                }
            }
        }
    }

    private fun toggleProfiling() {
        if (profiling) {
            finishProfiling()
            return
        }
        synchronized(profilingFrames) { profilingFrames.clear() }
        profilingStart = now()
        profiling = true
        feedback("debug.profiling.start", PROFILING_DURATION_MS / 1000, KeyDisplayNames.of(context, KeyCodes.KEY_F3), KeyDisplayNames.of(context, KeyCodes.KEY_L))
    }

    fun recordProfilerFrame(snapshot: Map<String, Long>) {
        if (!profiling) return
        synchronized(profilingFrames) { profilingFrames += snapshot }
    }

    private fun finishProfiling() {
        profiling = false
        val frames = synchronized(profilingFrames) { profilingFrames.toList().also { profilingFrames.clear() } }
        val dir = File(ProfileOptions.path.toFile(), "debug")
        dir.mkdirs()
        val stamp = SimpleDateFormat("yyyy-MM-dd_HH.mm.ss", Locale.ROOT).format(Date())
        val archive = File(dir, "profile-$stamp.zip")
        try {
            ZipOutputStream(FileOutputStream(archive)).use { zip ->
                zip.putNextEntry(ZipEntry("client/profile.txt"))
                val lines = frames.flatMap { it.entries.map { (k, v) -> "$k $v" } }.joinToString("\n")
                zip.write(lines.toByteArray())
                zip.closeEntry()
            }
            feedback("debug.profiling.stop", archive.absolutePath)
        } catch (error: Throwable) {
            message("Failed to save profiling archive: $error")
        }
    }

    private fun dumpTextures() {
        val dir = File(ProfileOptions.path.toFile(), "screenshots/debug")
        dir.mkdirs()
        feedback("debug.dump_dynamic_textures", TextComponent(dir.absolutePath).underline().clickEvent(OpenFileClickEvent(dir.absolutePath)))
    }

    private fun blocked() = context.reducedDebugInfo

    private fun now() = System.nanoTime() / 1_000_000

    private fun chord(name: String, key: KeyCodes, ignoreConsumer: Boolean = false, action: () -> Unit) {
        context.input.bindings.register(libreblock(name), KeyBinding(KeyActions.MODIFIER to setOf(KeyCodes.KEY_F3), KeyActions.PRESS to setOf(key), ignoreConsumer = ignoreConsumer)) {
            if (key != KeyCodes.KEY_C && crash.suppressing(now())) return@register
            action()
        }
    }

    fun tick() {
        if (profiling && now() - profilingStart >= PROFILING_DURATION_MS) {
            finishProfiling()
        }
        val input = context.input
        if (!input.isKeyDown(KeyCodes.KEY_F3) || !input.isKeyDown(KeyCodes.KEY_C)) {
            crash.release()
            return
        }
        when (val action = crash.tick(now())) {
            DebugCrashHold.Action.Warning -> feedback("debug.crash.message", KeyDisplayNames.of(context, KeyCodes.KEY_F3), KeyDisplayNames.of(context, KeyCodes.KEY_C))
            is DebugCrashHold.Action.Countdown -> feedback("debug.crash.warning", action.seconds, warning = true)
            DebugCrashHold.Action.Crash -> {
                val error = IllegalStateException("Manually triggered debug crash")
                if (input.isKeyDown(ModifierKeys.CONTROL)) throw error else error.crash()
            }
            null -> Unit
        }
    }

    /** A chat line with the bold `debug.prefix`, yellow for feedback and red for warnings (ui/controls statement 60). */
    private fun feedback(key: String, vararg data: Any?, warning: Boolean = false) = with(DebugKeyBindings) { session.debugFeedback(key, warning, *data) }

    private fun message(text: Any, warning: Boolean = false) {
        session.events.fire(ChatMessageEvent(session, DebugChatMessage(ChatComponent.of(text, translator = session.language), warning)))
    }

    private companion object {
        const val PROFILING_DURATION_MS = 10_000L
    }
}
