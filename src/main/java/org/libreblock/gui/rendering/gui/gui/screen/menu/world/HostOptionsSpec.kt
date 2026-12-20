/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.gui.gui.screen.menu.world

import org.libreblock.data.abilities.Gamemodes
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.gui.rendering.gui.gui.screen.spec.ScreenSpec
import org.libreblock.singleplayer.LanHost

/** The host part of the world options screen on a hosted world (spec ui/lan-host statements 10 and 16 to 33). */
object HostOptionsSpec {
    private const val W = "options.worldOptions"
    private const val M = "menu.multiplayerOptions"
    const val MULTIPLAYER_TITLE = "$W.multiplayer.title"
    const val DEFAULT_NAME = "$W.game_mode"
    const val DEFAULT_TOOLTIP = "$W.game_mode.tooltip"
    const val PERSONAL_NAME = "$W.personal_game_mode"
    const val PERSONAL_TOOLTIP = "$W.personal_game_mode.tooltip"
    const val GAME_MODE_HARDCORE = "$W.game_mode.disabled.tooltip"
    const val GAME_MODE_OPERATOR = "$W.game_mode.disabled.operator.tooltip"
    const val ALLOW_NAME = "selectWorld.allowCommands"
    const val ALLOW_TOOLTIP = "$W.allow_commands.tooltip"
    const val ALLOW_DISABLED = "$W.allow_commands.disabled.tooltip"
    const val ALLOW_DEMO = "$W.allow_commands.disabled.demo.tooltip"
    const val GAME_RULES_HARDCORE = "editGamerule.inGame.disabled.hardcore.tooltip"
    const val LAN_NAME = "$M.lan"
    const val LAN_TOOLTIP = "$M.network.lan.tooltip"
    const val OFF_TOOLTIP = "$M.network.off.tooltip"
    const val ACCESS_NAME = "$W.guest.command_access"
    const val ACCESS_TOOLTIP = "$W.guest.command_access.tooltip"
    const val ACCESS_SCOPE = "$W.guest.command_access.disabled.scope.tooltip"
    const val ACCESS_COMMANDS = "$W.guest.command_access.disabled.commands.tooltip"
    const val FORCE_NAME = "$W.guest.force_game_mode"
    const val FORCE_ON = "$W.guest.force_game_mode.on.tooltip"
    const val FORCE_OFF = "$W.guest.force_game_mode.off.tooltip"
    const val FORCE_SCOPE = "$W.guest.force_game_mode.off.scope.tooltip"
    const val FORCE_HARDCORE = "$W.guest.force_game_mode.off.hardcore.tooltip"
    const val FORCE_COMMANDS = "$W.guest.force_game_mode.off.commands.tooltip"
    const val PORT = "lanServer.port"
    const val PORT_INVALID = "lanServer.port.invalid"
    const val PORT_UNAVAILABLE = "lanServer.port.unavailable"
    const val STOPPED = "$M.publish.stopped"
    const val FAILED = "commands.publish.failed"
    const val STARTED = "$M.publish.started.lan"
    const val VALID_COLOR = 0xFFE0E0E0.toInt()
    const val INVALID_COLOR = ScreenSpec.WARNING_COLOR
    const val OPERATOR = 4

    fun gameModeKey(mode: Gamemodes) = "selectWorld.gameMode.${mode.name.lowercase()}"

    /** The game mode a press on a game mode button moves to from [mode], the previous one when [reverse]. */
    fun cycle(mode: Gamemodes, reverse: Boolean = false) = Gamemodes.VALUES[Math.floorMod(mode.ordinal + if (reverse) -1 else 1, Gamemodes.VALUES.size)]

    /** Statement 16: what the screen reads from the host when it is built; [port] is the published port, or any value when unpublished. */
    data class Initial(
        val defaultGameMode: Gamemodes,
        val personalGameMode: Gamemodes?,
        val allowCommands: Boolean,
        val published: Boolean,
        val port: Int,
        val commandAccess: Boolean,
        val forcedGameMode: Boolean,
        val hardcore: Boolean,
        val demo: Boolean = false,
    )

    /** A button's shown value, enabled state and tooltip key; a value change rebuilds the tooltip from [own] (statement 18). */
    class Control<T>(value: T, private val own: (T) -> String?) {
        var value = value
            private set
        var active = true
        var tooltip: String? = own(value)

        fun set(value: T) {
            this.value = value
            tooltip = own(value)
        }

        fun state(active: Boolean, tooltip: String?) {
            this.active = active
            this.tooltip = tooltip
        }
    }

    data class PortParse(val valid: Boolean, val error: String?, val port: Int)

    /** Statement 26 for [text], with the [current] and [initial] ports. */
    fun parsePort(text: String, current: Int, initial: Int, free: () -> Int, available: (Int) -> Boolean): PortParse {
        if (text.isBlank()) return PortParse(true, null, free())
        val value = try {
            Integer.parseInt(text)
        } catch (_: NumberFormatException) {
            return PortParse(false, PORT_INVALID, free())
        }
        if (value < LanHost.MIN_PORT || value > LanHost.MAX_PORT) return PortParse(false, PORT_INVALID, current)
        if (value != initial && !available(value)) return PortParse(false, PORT_UNAVAILABLE, current)
        return PortParse(true, null, value)
    }

    /** Statement 33: unpublish (when [wasPublished]), then publish on [port] when not null. */
    data class Scope(val wasPublished: Boolean, val port: Int?)

    /** Statement 32 step 1 handed to the host (statement 10), the step 3 values, each only when changed, and the step 4 scope change. */
    data class Changes(
        val allowCommands: Boolean? = null,
        val forcedGameMode: Boolean? = null,
        val defaultGameMode: Gamemodes? = null,
        val personalGameMode: Gamemodes? = null,
        val commandAccess: Boolean? = null,
        val scope: Scope? = null,
        val difficulty: Difficulties? = null,
        /** Forced game mode was set by hand, not only by the guest rules. */
        val forceChosen: Boolean = false,
    ) {
        val any get() = difficulty != null || allowCommands != null || forcedGameMode != null || defaultGameMode != null || personalGameMode != null || commandAccess != null || scope != null
    }

    /** Statement 30: [difficulty] differs, or the host part does; with a pending LAN scope the port box must be valid. */
    fun apply(difficulty: WorldOptionsSpec.State, host: State?): Boolean {
        val differs = difficulty.wantedDifficulty != difficulty.initialDifficulty || difficulty.wantedLock != difficulty.initialLock || host?.changes()?.any == true
        return differs && (host == null || !host.pendingLan || host.boxValid)
    }

    /** Pending values, initial values and control states; [hostAccess] and [hostForce] read the host's current values anew (statement 24). */
    class State(
        initial: Initial,
        permissionLevel: Int,
        private val hostAccess: () -> Boolean = { initial.commandAccess },
        private val hostForce: () -> Boolean = { initial.forcedGameMode },
        private val free: () -> Int = { LanHost.freePort() },
        private val available: (Int) -> Boolean = LanHost::available,
    ) {
        val hardcore = initial.hardcore
        var initialDefault = initial.defaultGameMode
            private set
        var pendingDefault = initialDefault
            private set
        val default = Control(initialDefault) { DEFAULT_TOOLTIP }
        var initialPersonal = initial.personalGameMode
            private set
        var pendingPersonal = initialPersonal
            private set
        val personal = initial.personalGameMode?.let { mode -> Control(mode) { PERSONAL_TOOLTIP } }
        val initialAllow = initial.allowCommands
        var pendingAllow = initialAllow
            private set
        val allow = Control(initialAllow) { ALLOW_TOOLTIP }
        val initialLan = initial.published
        var pendingLan = initialLan
            private set
        val lan = Control(initialLan) { if (it) LAN_TOOLTIP else OFF_TOOLTIP }
        var initialAccess = initial.commandAccess
            private set
        var pendingAccess = initialAccess
            private set
        val access = Control(initialAccess) { ACCESS_TOOLTIP }
        var initialForce = initial.forcedGameMode
            private set

        /** The pending forced game mode is the user's own choice, not one the guest rules made. */
        var forceChosen = false
            private set
        var pendingForce = initialForce
            private set
        val force = Control(initialForce) { if (it) FORCE_ON else FORCE_OFF }

        /** Statement 17: the published port, else 0. */
        val initialPort = if (initial.published) initial.port else 0
        var port = if (initial.published) initial.port else free()
            private set
        var boxText = ""
            private set
        var boxValid = true
            private set
        var boxError: String? = null
            private set
        var boxActive = true
            private set

        /** The box hint: the current port, or null for "Port Number" (statement 25). */
        var hint: Int? = null
            private set

        /** Set when statement 25 takes the focus away from the box; the screen clears it. */
        var unfocus = false

        var gameRulesActive = true
            private set
        var gameRulesTooltip: String? = null
            private set

        val portChanged get() = pendingLan && initialLan && port != initialPort

        init {
            if (initial.published) setText(initial.port.toString())
            gameModes(permissionLevel >= 2)
            when {
                initial.demo -> allow.state(false, ALLOW_DEMO)
                !hardcore || permissionLevel == OPERATOR -> allow.state(true, ALLOW_TOOLTIP)
                else -> allow.state(false, ALLOW_DISABLED)
            }
            gameRules(pendingAllow)
            guests()
            portBox()
        }

        /** Statement 19 with the commands test [test]. */
        private fun gameModes(test: Boolean) {
            for ((control, own) in listOfNotNull(default to DEFAULT_TOOLTIP, personal?.let { it to PERSONAL_TOOLTIP })) {
                when {
                    hardcore -> control.state(false, GAME_MODE_HARDCORE)
                    test -> control.state(true, own)
                    else -> control.state(false, GAME_MODE_OPERATOR)
                }
            }
        }

        /** Statement 10: Edit Game Rules on a hosted world. */
        private fun gameRules(test: Boolean) {
            gameRulesActive = !hardcore && test
            gameRulesTooltip = when {
                hardcore -> GAME_RULES_HARDCORE
                test -> null
                else -> WorldOptionsSpec.GAME_RULES_TOOLTIP
            }
        }

        /** Statement 22 with value [v]; a permission level [crossing] also refreshes Edit Game Rules. */
        fun refresh(v: Boolean, crossing: Boolean = false) {
            if (!v && personal != null) {
                pendingDefault = initialDefault
                default.set(initialDefault)
                pendingPersonal = pendingDefault
                personal.set(pendingDefault)
            }
            if (v) pendingPersonal?.let { personal?.set(it) }
            gameModes(v)
            if (crossing) gameRules(v)
        }

        /** Statement 24. */
        private fun guests() {
            val lan = pendingLan
            val commands = pendingAllow
            when {
                !lan -> pendingAccess = false
                !commands -> pendingAccess = false
                else -> pendingAccess = hostAccess()
            }
            access.set(pendingAccess)
            access.state(lan && commands, if (!lan) ACCESS_SCOPE else if (!commands) ACCESS_COMMANDS else ACCESS_TOOLTIP)
            forced()
        }

        private fun forced() {
            forceChosen = false
            val lan = pendingLan
            val guest = pendingAccess
            val tooltip = when {
                hardcore -> FORCE_HARDCORE.also { pendingForce = true }
                !lan -> FORCE_SCOPE.also { pendingForce = true }
                guest -> FORCE_COMMANDS.also { pendingForce = false }
                else -> {
                    pendingForce = hostForce()
                    if (pendingForce) FORCE_ON else FORCE_OFF
                }
            }
            force.set(pendingForce)
            force.state(lan && !guest && !hardcore, tooltip)
        }

        /** Statement 25. */
        private fun portBox() {
            val lan = pendingLan
            val wanted = if (lan && initialLan) initialPort.toString() else ""
            if (boxText != wanted) setText(wanted)
            boxActive = lan
            hint = if (lan) port else null
            if (!lan) {
                unfocus = true
                boxValid = true
                boxError = null
            }
        }

        private fun setText(text: String) {
            boxText = text
            parse()
        }

        /** Statement 26. */
        private fun parse() {
            val result = parsePort(boxText, port, initialPort, free, available)
            boxValid = result.valid
            boxError = result.error
            port = result.port
            hint = port
        }

        fun cycleDefault(reverse: Boolean) {
            pendingDefault = cycle(default.value, reverse)
            default.set(pendingDefault)
        }

        fun cyclePersonal(reverse: Boolean) {
            val personal = personal ?: return
            pendingPersonal = cycle(personal.value, reverse)
            personal.set(pendingPersonal!!)
        }

        /** Statement 21. */
        fun toggleAllow() {
            pendingAllow = !allow.value
            allow.set(pendingAllow)
            guests()
            refresh(pendingAllow)
        }

        /** Statement 23. */
        fun toggleLan() {
            pendingLan = !lan.value
            lan.set(pendingLan)
            guests()
            portBox()
        }

        /** Statement 24, last item. */
        fun toggleAccess() {
            pendingAccess = !access.value
            access.set(pendingAccess)
            forced()
        }

        fun toggleForce() {
            pendingForce = !force.value
            forceChosen = true
            force.set(pendingForce)
        }

        /** The host's guest command access and forced game mode read after the screen was built: they become the initial values and the guest rules run again. */
        fun hostGuests(access: Boolean, forced: Boolean) {
            initialAccess = access
            initialForce = forced
            guests()
        }

        /** The guest rules again with the host's values read anew after a change; [all] for a scope or allow commands change, else only Force Game Mode. */
        fun hostReread(all: Boolean) = if (all) guests() else forced()

        fun typed(text: String) {
            if (text == boxText) return
            setText(text)
        }

        /** Statement 28: the host changed the host player's game mode. */
        fun hostPersonal(mode: Gamemodes) {
            val personal = personal ?: return
            initialPersonal = mode
            personal.set(mode)
        }

        /** Statement 29: the host changed the world's default game mode. */
        fun hostDefault(mode: Gamemodes) {
            initialDefault = mode
            default.set(mode)
        }

        fun changes() = Changes(
            allowCommands = pendingAllow.takeIf { it != initialAllow },
            forcedGameMode = pendingForce.takeIf { it != initialForce },
            defaultGameMode = pendingDefault.takeIf { it != initialDefault },
            personalGameMode = pendingPersonal?.takeIf { it != initialPersonal },
            commandAccess = pendingAccess.takeIf { it != initialAccess },
            scope = if (pendingLan != initialLan || portChanged) Scope(initialLan, if (pendingLan) port else null) else null,
            forceChosen = forceChosen,
        )

    }
}
