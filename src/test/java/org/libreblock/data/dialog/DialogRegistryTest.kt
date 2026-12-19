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
package org.libreblock.data.dialog

import org.junit.jupiter.api.Test
import org.libreblock.commands.CommandCheck
import org.libreblock.commands.arguments.CommandDispatcher
import org.libreblock.commands.arguments.CommandNode26
import org.libreblock.commands.arguments.CommandParseContext
import org.libreblock.commands.arguments.MessageArgumentType
import org.libreblock.commands.arguments.WordArgumentType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.ChatComponent
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The synced dialog registry, the pause screen button, the quick actions key and command checks (spec ui/dialogs statements 32, 42, 43). */
class DialogRegistryTest {
    private val decoded = ArrayList<String>()

    private fun registry(vararg ids: String, tags: Map<String, IntArray> = emptyMap()): DialogRegistry {
        val registry = DialogRegistry { tag, _ ->
            decoded += tag as String
            Dialog(DialogType.Notice(DialogButton(ChatComponent.of("ok"), null, null, 150)), ChatComponent.of(tag), null, true, true, DialogAfterAction.CLOSE, emptyList(), emptyList())
        }
        registry.entries = ids.map { ResourceLocation.of(it) to it }
        registry.tags = tags.mapKeys { ResourceLocation.of(it.key) }
        return registry
    }

    @Test
    fun `entries decode lazily by id and index`() {
        val registry = registry("minecraft:a", "minecraft:b")
        assertEquals(emptyList(), decoded)
        assertEquals(minecraft("b"), registry.id(1))
        assertNull(registry.id(2))
        assertEquals("minecraft:b", registry[minecraft("b")]!!.title.message)
        registry[minecraft("b")]
        assertEquals(listOf("minecraft:b"), decoded)
        assertNull(registry[minecraft("c")])
    }

    @Test
    fun `pause screen button`() {
        val builtIn = arrayOf("minecraft:server_links", "minecraft:custom_options", "minecraft:quick_actions", "minecraft:x", "minecraft:y")
        assertEquals(minecraft("x"), registry(*builtIn, tags = mapOf("minecraft:pause_screen_additions" to intArrayOf(3))).pauseScreenDialog(false))
        assertEquals(minecraft("custom_options"), registry(*builtIn, tags = mapOf("minecraft:pause_screen_additions" to intArrayOf(3, 4))).pauseScreenDialog(true))
        assertNull(registry("minecraft:x", "minecraft:y", tags = mapOf("minecraft:pause_screen_additions" to intArrayOf(0, 1))).pauseScreenDialog(true))
        assertEquals(minecraft("server_links"), registry(*builtIn, tags = mapOf("minecraft:pause_screen_additions" to intArrayOf())).pauseScreenDialog(true))
        assertNull(registry(*builtIn).pauseScreenDialog(false))
        assertNull(registry("minecraft:x").pauseScreenDialog(true))
    }

    @Test
    fun `quick actions key`() {
        val builtIn = arrayOf("minecraft:server_links", "minecraft:custom_options", "minecraft:quick_actions", "minecraft:x", "minecraft:y")
        assertNull(registry(*builtIn).quickActionsDialog())
        assertNull(registry(*builtIn, tags = mapOf("minecraft:quick_actions" to intArrayOf())).quickActionsDialog())
        assertEquals(minecraft("y"), registry(*builtIn, tags = mapOf("minecraft:quick_actions" to intArrayOf(4))).quickActionsDialog())
        assertEquals(minecraft("quick_actions"), registry(*builtIn, tags = mapOf("minecraft:quick_actions" to intArrayOf(3, 4))).quickActionsDialog())
        assertNull(registry("minecraft:x", "minecraft:y", tags = mapOf("minecraft:quick_actions" to intArrayOf(0, 1))).quickActionsDialog())
        assertNull(registry("minecraft:x")[minecraft("quick_actions")])
    }

    @Test
    fun `dialog sets resolve tags and direct lists`() {
        val registry = registry("minecraft:x", "minecraft:y", tags = mapOf("minecraft:t" to intArrayOf(1, 0)))
        assertEquals(listOf("minecraft:y", "minecraft:x"), registry.resolve(DialogSet.Tag(minecraft("t"))).map { it.title.message })
        assertEquals(emptyList(), registry.resolve(DialogSet.Tag(minecraft("missing"))))
        assertEquals(listOf("minecraft:x"), registry.resolve(DialogSet.Direct(listOf(DialogHolder.Reference(minecraft("x")), DialogHolder.Reference(minecraft("z"))))).map { it.title.message })
    }

    @Test
    fun `command checks`() {
        val root = CommandNode26.Root()
        root.addChild(CommandNode26.Literal("gamemode", restricted = true).addChild(CommandNode26.Argument("mode", WordArgumentType, executable = true)))
        root.addChild(CommandNode26.Literal("say").addChild(CommandNode26.Argument("message", MessageArgumentType, executable = true)))
        root.addChild(CommandNode26.Literal("spawn", executable = true))
        val dispatcher = CommandDispatcher(root)
        val context = CommandParseContext.normal(playerPermissionLevel = { 0 })
        assertEquals(CommandCheck.Results.NO_ISSUES, CommandCheck.check(dispatcher, "spawn", context))
        assertEquals(CommandCheck.Results.PERMISSIONS_REQUIRED, CommandCheck.check(dispatcher, "gamemode creative", context))
        assertEquals(CommandCheck.Results.SIGNATURE_REQUIRED, CommandCheck.check(dispatcher, "say hi", context))
        assertEquals(CommandCheck.Results.PARSE_ERRORS, CommandCheck.check(dispatcher, "gamemode", context))
        assertEquals(CommandCheck.Results.PARSE_ERRORS, CommandCheck.check(dispatcher, "spawn now", context))
        assertEquals(CommandCheck.Results.PARSE_ERRORS, CommandCheck.check(dispatcher, "unknown", context))
        assertEquals(CommandCheck.Results.PARSE_ERRORS, CommandCheck.check(CommandDispatcher(), "spawn", context))
    }
}
