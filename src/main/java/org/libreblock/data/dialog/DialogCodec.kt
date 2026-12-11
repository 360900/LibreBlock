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

import org.libreblock.data.language.LanguageUtil.i18n
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import java.net.URI

object DialogCodec {
    private val IDENTIFIER = Regex("[a-z0-9_.-]+:[a-z0-9/._-]+")

    private val DIALOG_TYPES = setOf("minecraft:confirmation", "minecraft:dialog_list", "minecraft:multi_action", "minecraft:notice", "minecraft:server_links")
    private val BODY_TYPES = setOf("minecraft:item", "minecraft:plain_message")
    private val INPUT_TYPES = setOf("minecraft:boolean", "minecraft:text", "minecraft:single_option", "minecraft:number_range")
    private val ACTION_TYPES = setOf("minecraft:change_page", "minecraft:copy_to_clipboard", "minecraft:custom", "minecraft:dynamic/custom", "minecraft:dynamic/run_command", "minecraft:open_url", "minecraft:run_command", "minecraft:show_dialog", "minecraft:suggest_command")

    private const val MAX_REFERENCE_DEPTH = 32

    /** Resolves a registry id or #tag to the dialog definitions it stands for, or null when unknown */
    fun interface Lookup {
        fun resolve(reference: String): List<Any?>?
    }

    private class Context(val registries: Registries, val translator: Translator?, val lookup: Lookup?, val depth: Int = 0) {
        fun deeper() = Context(registries, translator, lookup, depth + 1).also { require(it.depth <= MAX_REFERENCE_DEPTH) { "Dialog references nest too deep" } }
    }

    fun decode(tag: Any?, registries: Registries, translator: Translator? = null, lookup: Lookup? = null): Dialog {
        return dialog(compound(tag, "dialog"), Context(registries, translator, lookup))
    }

    private fun references(node: Any?, context: Context): List<Dialog> {
        if (node !is String) return listOf(dialog(compound(node, "dialog"), context))
        val lookup = context.lookup ?: fail("Dialog registry references are not allowed here: $node")
        val tag = node.startsWith('#')
        val reference = if (tag) "#" + identifier(node.substring(1)) else identifier(node).toString()
        val entries = lookup.resolve(reference) ?: fail("Unknown dialog: $node")
        if (!tag) require(entries.size == 1) { "Unknown dialog: $node" }
        val deeper = context.deeper()
        return entries.map { dialog(compound(it, "dialog"), deeper) }
    }

    private fun dialog(node: Map<*, *>, context: Context): Dialog {
        val registries = context.registries
        val translator = context.translator
        val type = identifier(node["type"] ?: fail("Missing dialog type"))
        require(type.toString() in DIALOG_TYPES) { "Unknown dialog type: $type" }
        val title = text(node["title"] ?: fail("Missing dialog title"), registries, translator)
        val afterAction = string(node["after_action"]) ?: "close"
        require(afterAction in setOf("close", "none", "wait_for_response")) { "Invalid after_action: $afterAction" }
        val pause = boolean(node, "pause", true)
        require(!pause || afterAction != "none") { "Dialog with pause cannot use after_action none" }
        val externalTitle = node["external_title"]?.let { text(it, registries, translator) } ?: title
        val body = node["body"]?.let { values(it, compact = true).map { body(it, registries, translator) } } ?: emptyList()
        val canCloseWithEscape = boolean(node, "can_close_with_escape", true)
        var columns = 2
        var buttonWidth = 150
        var buttons: List<DialogButton> = emptyList()
        var choices: List<Dialog> = emptyList()
        var cancel: DialogButton? = null

        when (type.toString()) {
            "minecraft:notice" -> {
                buttons = listOf(node["action"]?.let { button(it, context) } ?: DialogButton(ChatComponent.of("gui.ok".i18n()), null, null, 150))
                cancel = buttons.first()
            }

            "minecraft:confirmation" -> {
                buttons = listOf(
                    button(node["yes"] ?: fail("Missing yes button"), context),
                    button(node["no"] ?: fail("Missing no button"), context),
                )
                cancel = buttons.last()
            }

            "minecraft:server_links" -> {
                buttonWidth = int(node, "button_width", 150, 1, 1024)
                columns = int(node, "columns", 2, 1, Int.MAX_VALUE)
                cancel = node["exit_action"]?.let { button(it, context) }
                buttons = listOfNotNull(cancel)
            }

            "minecraft:dialog_list" -> {
                buttonWidth = int(node, "button_width", 150, 1, 1024)
                columns = int(node, "columns", 2, 1, Int.MAX_VALUE)
                val dialogs = node["dialogs"] ?: fail("Missing dialogs")
                choices = if (dialogs is String) references(dialogs, context) else values(dialogs, compact = true).flatMap { references(it, context) }
                cancel = node["exit_action"]?.let { button(it, context) }
                buttons = listOfNotNull(cancel)
            }

            "minecraft:multi_action" -> {
                columns = int(node, "columns", 2, 1, Int.MAX_VALUE)
                val actions = values(node["actions"] ?: fail("Missing actions"), compact = false)
                require(actions.isNotEmpty()) { "Empty actions" }
                buttons = actions.map { button(it, context) }
                cancel = node["exit_action"]?.let { button(it, context) }
                buttons += listOfNotNull(cancel)
            }
        }

        val inputs = node["inputs"]?.let { values(it, compact = false).map { input(it, registries, translator) } } ?: emptyList()
        val after = when (afterAction) {
            "none" -> AfterAction.NONE
            "wait_for_response" -> AfterAction.WAIT_FOR_RESPONSE
            else -> AfterAction.CLOSE
        }
        return Dialog(type, title, externalTitle, body, buttons, choices, canCloseWithEscape, columns, pause, after, inputs, cancel, buttonWidth)
    }

    private fun body(node: Any?, registries: Registries, translator: Translator?): ChatComponent {
        val compound = compound(node, "body")
        return when (identifier(compound["type"] ?: fail("Missing body type")).toString()) {
            "minecraft:item" -> {
                templateItem(compound["item"] ?: fail("Missing item"), registries)
                int(compound, "height", 16, 1, 256)
                int(compound, "width", 16, 1, 256)
                boolean(compound, "show_decorations", true)
                boolean(compound, "show_tooltip", true)
                compound["description"]?.let { description(it, registries, translator) } ?: ChatComponent.EMPTY
            }

            "minecraft:plain_message" -> plainMessage(compound, registries, translator)
            else -> fail("Unknown body type")
        }
    }

    private fun description(node: Any?, registries: Registries, translator: Translator?): ChatComponent {
        return try {
            plainMessage(compound(node, "description"), registries, translator)
        } catch (_: IllegalArgumentException) {
            text(node, registries, translator)
        }
    }

    private fun plainMessage(node: Map<*, *>, registries: Registries, translator: Translator?): ChatComponent {
        val contents = text(node["contents"] ?: fail("Missing plain message contents"), registries, translator)
        int(node, "width", 200, 1, 1024)
        return contents
    }

    private fun templateItem(node: Any?, registries: Registries) {
        val id: String
        when (node) {
            is String -> id = node
            is Map<*, *> -> {
                id = string(node["id"] ?: fail("Missing template item id")) ?: fail("Missing template item id")
                int(node, "count", 1, 1, 99)
                val components = node["components"]
                if (components != null) {
                    NbtComponents.validate(mapOf("hover_event" to mapOf("action" to "show_item", "id" to id, "components" to components)), registries)
                }
            }

            else -> fail("Invalid template item")
        }
        val identifier = identifier(id)
        require(registries.item[identifier] != null) { "Unknown item: $identifier" }
        require(identifier.toString() != "minecraft:air") { "Template item is air" }
    }

    private fun input(node: Any?, registries: Registries, translator: Translator?): DialogInput {
        val compound = compound(node, "input")
        val key = string(compound["key"] ?: fail("Missing input key")) ?: fail("Missing input key")
        require(key.all { Character.isLetter(it) || Character.isDigit(it) || it == '_' }) { "Invalid input key: $key" }
        return when (identifier(compound["type"] ?: fail("Missing input type")).toString()) {
            "minecraft:boolean" -> {
                val label = text(compound["label"] ?: fail("Missing boolean label"), registries, translator)
                val initial = boolean(compound, "initial", false)
                val onFalse = string(compound["on_false"]) ?: "false"
                val onTrue = string(compound["on_true"]) ?: "true"
                DialogInput.Toggle(key, label, 200, initial, onTrue, onFalse)
            }

            "minecraft:text" -> {
                val label = text(compound["label"] ?: fail("Missing text label"), registries, translator)
                val initial = string(compound["initial"]) ?: ""
                val labelVisible = boolean(compound, "label_visible", true)
                val maxLength = int(compound, "max_length", 32, 1, Int.MAX_VALUE)
                require(initial.length <= maxLength) { "Initial text is longer than max_length" }
                val multiline = compound["multiline"]?.let { multiline ->
                    val value = compound(multiline, "multiline")
                    DialogInput.Text.Multiline(value["max_lines"]?.let { int(value, "max_lines", null, 1, Int.MAX_VALUE) }, value["height"]?.let { int(value, "height", null, 1, 512) })
                }
                DialogInput.Text(key, label, int(compound, "width", 200, 1, 1024), labelVisible, initial, maxLength, multiline)
            }

            "minecraft:single_option" -> {
                val label = text(compound["label"] ?: fail("Missing option label"), registries, translator)
                val values = values(compound["options"] ?: fail("Missing options"), compact = false)
                require(values.isNotEmpty()) { "Empty options" }
                val options = values.map { option ->
                    when (option) {
                        is String -> DialogInput.SingleOption.Option(option, null, false)
                        is Map<*, *> -> DialogInput.SingleOption.Option(
                            string(option["id"] ?: fail("Missing option id")) ?: fail("Missing option id"),
                            option["display"]?.let { text(it, registries, translator) },
                            boolean(option, "initial", false),
                        )

                        else -> fail("Invalid option")
                    }
                }
                require(options.count { it.initial } <= 1) { "More than one initial option" }
                val labelVisible = boolean(compound, "label_visible", true)
                DialogInput.SingleOption(key, label, int(compound, "width", 200, 1, 1024), labelVisible, options)
            }

            "minecraft:number_range" -> {
                val end = float(compound["end"] ?: fail("Missing range end"), "end")
                val label = text(compound["label"] ?: fail("Missing range label"), registries, translator)
                val start = float(compound["start"] ?: fail("Missing range start"), "start")
                val initial = compound["initial"]?.let {
                    val initial = float(it, "initial")
                    val min = minOf(start, end)
                    val max = maxOf(start, end)
                    require(!(initial < min || initial > max)) { "Initial value outside range" }
                    initial
                }
                val format = string(compound["label_format"]) ?: "options.generic_value"
                val step = compound["step"]?.let {
                    val step = float(it, "step")
                    require(step > 0 && step.isFinite()) { "Invalid step" }
                    step
                }
                DialogInput.NumberRange(key, label, int(compound, "width", 200, 1, 1024), format, start, end, initial, step)
            }

            else -> fail("Unknown input type")
        }
    }

    private fun button(node: Any?, context: Context): DialogButton {
        val compound = compound(node, "button")
        val label = text(compound["label"] ?: fail("Missing button label"), context.registries, context.translator)
        val action = compound["action"]?.let { action(it, context) }
        val tooltip = compound["tooltip"]?.let { text(it, context.registries, context.translator) }
        val width = int(compound, "width", 150, 1, 1024)
        return DialogButton(label, action, tooltip, width)
    }

    private fun action(node: Any?, context: Context): DialogAction {
        val compound = compound(node, "action")
        val type = identifier(compound["type"] ?: fail("Missing action type"))
        require(type.toString() in ACTION_TYPES) { "Unknown action type: $type" }
        return when (type.toString()) {
            "minecraft:change_page" -> DialogAction.ChangePage(int(compound, "page", null, 1, Int.MAX_VALUE))
            "minecraft:copy_to_clipboard" -> DialogAction.CopyToClipboard(string(compound["value"] ?: fail("Missing clipboard value")) ?: fail("Missing clipboard value"))
            "minecraft:custom" -> DialogAction.Custom(identifier(compound["id"] ?: fail("Missing custom action id")), compound["payload"])
            "minecraft:dynamic/custom" -> DialogAction.DynamicCustom(identifier(compound["id"] ?: fail("Missing dynamic action id")), compound["additions"]?.let { compound(it, "additions") })
            "minecraft:dynamic/run_command" -> {
                val template = string(compound["template"] ?: fail("Missing command template")) ?: fail("Missing command template")
                validateTemplate(template)
                DialogAction.DynamicRunCommand(template)
            }

            "minecraft:open_url" -> {
                val uri = try {
                    URI(string(compound["url"] ?: fail("Missing url")) ?: fail("Missing url"))
                } catch (error: Exception) {
                    throw IllegalArgumentException("Invalid url", error)
                }
                require(uri.scheme?.lowercase() in setOf("http", "https")) { "Invalid url scheme: ${uri.scheme}" }
                DialogAction.OpenURL(uri)
            }

            "minecraft:run_command" -> {
                val command = string(compound["command"] ?: fail("Missing command")) ?: fail("Missing command")
                validateCommand(command)
                DialogAction.RunCommand(command)
            }

            "minecraft:show_dialog" -> DialogAction.ShowDialog(references(compound["dialog"] ?: fail("Missing dialog"), context).singleOrNull() ?: fail("Show dialog needs one dialog"))
            "minecraft:suggest_command" -> {
                val command = string(compound["command"] ?: fail("Missing command")) ?: fail("Missing command")
                validateCommand(command)
                DialogAction.SuggestCommand(command)
            }

            else -> fail("Unknown action type")
        }
    }

    private fun validateCommand(command: String) {
        require(command.all { it.code >= 0x20 && it.code != 0x7F && it.code != 0xA7 }) { "Invalid command character" }
    }

    private fun validateTemplate(template: String) {
        var found = false
        var index = 0
        while (index < template.length) {
            if (template[index] != '$' || index + 1 >= template.length || template[index + 1] != '(') {
                index++
                continue
            }
            val end = template.indexOf(')', index + 2)
            require(end >= 0) { "Unterminated template variable" }
            val name = template.substring(index + 2, end)
            require(name.all { Character.isLetter(it) || Character.isDigit(it) || it == '_' }) { "Invalid template variable: $name" }
            found = true
            index = end + 1
        }
        require(found) { "Template has no variable" }
    }

    private fun text(node: Any?, registries: Registries, translator: Translator?): ChatComponent {
        return NbtComponents.of(node, translator, registries)
    }

    private fun values(node: Any?, compact: Boolean): List<Any?> {
        if (compact && node !is List<*> && node !is ByteArray && node !is IntArray && node !is LongArray) {
            return listOf(node)
        }
        return when (node) {
            is List<*> -> node
            is ByteArray -> node.map { it }
            is IntArray -> node.map { it }
            is LongArray -> node.map { it }
            else -> fail("Expected list")
        }
    }

    private fun compound(node: Any?, field: String): Map<*, *> {
        return node as? Map<*, *> ?: fail("Expected compound for $field")
    }

    private fun string(node: Any?): String? {
        if (node == null) return null
        return node as? String ?: fail("Expected string")
    }

    private fun number(node: Any?, field: String): Number {
        return when (node) {
            is Byte, is Short, is Int, is Long, is Float, is Double -> node as Number
            else -> fail("Expected number for $field")
        }
    }

    private fun boolean(node: Map<*, *>, key: String, default: Boolean): Boolean {
        val value = node[key] ?: return default
        return number(value, key).toDouble() != 0.0
    }

    private fun int(node: Map<*, *>, key: String, default: Int?, min: Int, max: Int): Int {
        val value = node[key]?.let { number(it, key).toInt() } ?: default ?: fail("Missing $key")
        require(value in min..max) { "$key out of range: $value" }
        return value
    }

    private fun float(node: Any?, field: String): Float {
        return number(node, field).toFloat()
    }

    private fun identifier(node: Any?): ResourceLocation {
        val string = string(node) ?: fail("Expected identifier")
        val full = if (string.contains(':')) string else "minecraft:$string"
        require(IDENTIFIER.matches(full)) { "Invalid identifier: $string" }
        return ResourceLocation.of(full)
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)
}
