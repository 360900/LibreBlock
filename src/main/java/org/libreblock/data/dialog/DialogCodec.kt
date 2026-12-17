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
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.NbtComponents
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType
import java.net.URI

/** Decodes dialog definitions (spec ui/dialogs). Without a [DialogLookup] (configuration), registry references fail. */
object DialogCodec {
    val ANY: DialogLookup = DialogLookup { true }

    private val DIALOG_TYPES = setOf("minecraft:confirmation", "minecraft:dialog_list", "minecraft:multi_action", "minecraft:notice", "minecraft:server_links")
    private val ACTION_TYPES = setOf("minecraft:change_page", "minecraft:copy_to_clipboard", "minecraft:custom", "minecraft:dynamic/custom", "minecraft:dynamic/run_command", "minecraft:open_url", "minecraft:run_command", "minecraft:show_dialog", "minecraft:suggest_command")
    private val AFTER_ACTIONS = mapOf("close" to DialogAfterAction.CLOSE, "none" to DialogAfterAction.NONE, "wait_for_response" to DialogAfterAction.WAIT_FOR_RESPONSE)

    fun interface DialogLookup {
        fun contains(id: ResourceLocation): Boolean
        fun containsTag(id: ResourceLocation): Boolean = true
    }

    private class Context(
        val registries: Registries?,
        val translator: Translator?,
        val lookup: DialogLookup?,
        val registryAccess: Boolean,
        val reference: ((String, String) -> Unit)?,
    )

    fun decode(tag: Any?, registries: Registries?, translator: Translator? = null, lookup: DialogLookup? = null, registryAccess: Boolean = true): Dialog {
        return Context(registries, translator, lookup, registryAccess, null).dialog(compound(tag, "dialog"))
    }

    fun decode(tag: Any?, registries: Registries?, translator: Translator?, lookup: DialogLookup?, reference: ((String, String) -> Unit)?): Dialog {
        return Context(registries, translator, lookup, lookup != null || reference != null, reference).dialog(compound(tag, "dialog"))
    }

    fun decodeHolder(tag: Any?, registries: Registries?, translator: Translator? = null, lookup: DialogLookup? = null, registryAccess: Boolean = true): DialogHolder {
        return Context(registries, translator, lookup, registryAccess, null).holder(tag)
    }

    private fun Context.dialog(node: Map<*, *>): Dialog {
        val type = identifier(node["type"] ?: fail("Missing dialog type"))
        require(type.toString() in DIALOG_TYPES) { "Unknown dialog type: $type" }
        val title = text(node["title"] ?: fail("Missing dialog title"))
        val afterAction = string(node["after_action"])?.let { AFTER_ACTIONS[it] ?: fail("Invalid after_action: $it") } ?: DialogAfterAction.CLOSE
        val pause = boolean(node, "pause", true)
        require(!pause || afterAction != DialogAfterAction.NONE) { "Dialog with pause cannot use after_action none" }
        val externalTitle = node["external_title"]?.let { text(it) }
        val body = node["body"]?.let { values(it, compact = true).mapNotNull { body(it) } } ?: emptyList()
        val canCloseWithEscape = boolean(node, "can_close_with_escape", true)

        val kind = when (type.toString()) {
            "minecraft:notice" -> DialogType.Notice(node["action"]?.let { button(it) } ?: DialogButton(ChatComponent.of("gui.ok".i18n()), null, null, DEFAULT_BUTTON_WIDTH))
            "minecraft:confirmation" -> DialogType.Confirmation(button(node["yes"] ?: fail("Missing yes button")), button(node["no"] ?: fail("Missing no button")))
            "minecraft:server_links" -> DialogType.ServerLinks(node["exit_action"]?.let { button(it) }, int(node, "columns", 2, 1, Int.MAX_VALUE), int(node, "button_width", DEFAULT_BUTTON_WIDTH, 1, 1024))
            "minecraft:dialog_list" -> {
                val buttonWidth = int(node, "button_width", DEFAULT_BUTTON_WIDTH, 1, 1024)
                val columns = int(node, "columns", 2, 1, Int.MAX_VALUE)
                DialogType.DialogList(dialogSet(node["dialogs"] ?: fail("Missing dialogs")), node["exit_action"]?.let { button(it) }, columns, buttonWidth)
            }

            else -> {
                val columns = int(node, "columns", 2, 1, Int.MAX_VALUE)
                val actions = values(node["actions"] ?: fail("Missing actions"), compact = false)
                require(actions.isNotEmpty()) { "Empty actions" }
                DialogType.MultiAction(actions.map { button(it) }, node["exit_action"]?.let { button(it) }, columns)
            }
        }

        val inputs = node["inputs"]?.let { values(it, compact = false).mapNotNull { input(it) } } ?: emptyList()
        return Dialog(kind, title, externalTitle, canCloseWithEscape, pause, afterAction, body, inputs)
    }

    private fun Context.reference(id: String): DialogHolder.Reference {
        val lookup = lookup ?: fail("Dialog references need registry access: $id")
        val identifier = identifier(id)
        require(lookup.contains(identifier)) { "Unknown dialog: $identifier" }
        reference?.invoke("dialog", identifier.toString())
        return DialogHolder.Reference(identifier)
    }

    private fun Context.holder(node: Any?): DialogHolder {
        if (node is String) return reference(node)
        return DialogHolder.Inline(dialog(compound(node, "dialog")))
    }

    private fun Context.dialogSet(node: Any?): DialogSet {
        if (node is String && node.startsWith("#")) {
            val lookup = lookup ?: fail("Dialog tags need registry access: $node")
            val id = identifier(node.substring(1))
            require(lookup.containsTag(id)) { "Unknown dialog tag: $id" }
            reference?.invoke("dialog", "#$id")
            return DialogSet.Tag(id)
        }
        return DialogSet.Direct(values(node, compact = true).map { holder(it) })
    }

    /** Statement 16: an unknown body type is skipped with a warning. */
    private fun Context.body(node: Any?): DialogBody? {
        val compound = compound(node, "body")
        return when (val type = identifier(compound["type"] ?: fail("Missing body type")).toString()) {
            "minecraft:item" -> {
                val (item, count, components) = templateItem(compound["item"] ?: fail("Missing item"))
                val height = int(compound, "height", 16, 1, 256)
                val width = int(compound, "width", 16, 1, 256)
                val decorations = boolean(compound, "show_decorations", true)
                val tooltip = boolean(compound, "show_tooltip", true)
                val description = compound["description"]?.let { description(it) }
                DialogBody.Item(item, count, components, description, decorations, tooltip, width, height)
            }

            "minecraft:plain_message" -> plainMessage(compound)
            else -> skip("body", type)
        }
    }

    private fun Context.description(node: Any?): DialogBody.PlainMessage {
        return try {
            plainMessage(compound(node, "description"))
        } catch (_: IllegalArgumentException) {
            DialogBody.PlainMessage(text(node), DEFAULT_MESSAGE_WIDTH)
        }
    }

    private fun Context.plainMessage(node: Map<*, *>): DialogBody.PlainMessage {
        val contents = text(node["contents"] ?: fail("Missing plain message contents"))
        return DialogBody.PlainMessage(contents, int(node, "width", DEFAULT_MESSAGE_WIDTH, 1, 1024))
    }

    private fun Context.templateItem(node: Any?): Triple<ResourceLocation, Int, Any?> {
        val id: String
        var count = 1
        var components: Any? = null
        when (node) {
            is String -> id = node
            is Map<*, *> -> {
                id = string(node["id"] ?: fail("Missing template item id")) ?: fail("Missing template item id")
                count = int(node, "count", 1, 1, 99)
                components = node["components"]
                if (components != null) {
                    NbtComponents.validate(mapOf("hover_event" to mapOf("action" to "show_item", "id" to id, "components" to components)), registries, reference, registryAccess)
                }
            }

            else -> fail("Invalid template item")
        }
        val identifier = identifier(id)
        if (reference != null) reference("item", identifier.toString()) else if (registries != null) require(registries.item[identifier] != null) { "Unknown item: $identifier" }
        require(identifier.toString() != "minecraft:air") { "Template item is air" }
        return Triple(identifier, count, components)
    }

    /** Statement 20: an unknown input type is skipped with a warning. */
    private fun Context.input(node: Any?): DialogInput? {
        val compound = compound(node, "input")
        val key = string(compound["key"] ?: fail("Missing input key")) ?: fail("Missing input key")
        require(DialogTemplate.isValidVariable(key)) { "Invalid input key: $key" }
        val control = when (val type = identifier(compound["type"] ?: fail("Missing input type")).toString()) {
            "minecraft:boolean" -> DialogInputControl.Toggle(
                text(compound["label"] ?: fail("Missing boolean label")),
                boolean(compound, "initial", false),
                string(compound["on_true"]) ?: "true",
                string(compound["on_false"]) ?: "false",
            )

            "minecraft:text" -> {
                val label = text(compound["label"] ?: fail("Missing text label"))
                val initial = string(compound["initial"]) ?: ""
                val labelVisible = boolean(compound, "label_visible", true)
                val maxLength = int(compound, "max_length", 32, 1, Int.MAX_VALUE)
                require(initial.length <= maxLength) { "Initial text is longer than max_length" }
                val multiline = compound["multiline"]?.let { multiline ->
                    val value = compound(multiline, "multiline")
                    val height = value["height"]?.let { int(value, "height", null, 1, 512) }
                    val maxLines = value["max_lines"]?.let { int(value, "max_lines", null, 1, Int.MAX_VALUE) }
                    DialogInputControl.Text.Multiline(maxLines, height)
                }
                DialogInputControl.Text(int(compound, "width", DEFAULT_INPUT_WIDTH, 1, 1024), label, labelVisible, initial, maxLength, multiline)
            }

            "minecraft:single_option" -> {
                val label = text(compound["label"] ?: fail("Missing option label"))
                val options = values(compound["options"] ?: fail("Missing options"), compact = false).map { option ->
                    when (option) {
                        is String -> DialogOption(option, null, false)
                        is Map<*, *> -> DialogOption(string(option["id"] ?: fail("Missing option id")) ?: fail("Missing option id"), option["display"]?.let { text(it) }, boolean(option, "initial", false))
                        else -> fail("Invalid option")
                    }
                }
                require(options.isNotEmpty()) { "Empty options" }
                require(options.count { it.initial } <= 1) { "More than one initial option" }
                DialogInputControl.SingleOption(int(compound, "width", DEFAULT_INPUT_WIDTH, 1, 1024), options, label, boolean(compound, "label_visible", true))
            }

            "minecraft:number_range" -> {
                val end = float(compound["end"] ?: fail("Missing range end"), "end")
                val label = text(compound["label"] ?: fail("Missing range label"))
                val start = float(compound["start"] ?: fail("Missing range start"), "start")
                val initial = compound["initial"]?.let {
                    val initial = float(it, "initial")
                    require(!(initial.toDouble() < minOf(start, end).toDouble() || initial.toDouble() > maxOf(start, end).toDouble())) { "Initial value outside range" }
                    initial
                }
                val format = string(compound["label_format"]) ?: "options.generic_value"
                val step = compound["step"]?.let {
                    val step = float(it, "step")
                    require(step > 0 && step.isFinite()) { "Invalid step" }
                    step
                }
                DialogInputControl.NumberRange(int(compound, "width", DEFAULT_INPUT_WIDTH, 1, 1024), label, format, start, end, initial, step)
            }

            else -> return skip("input", type)
        }
        return DialogInput(key, control)
    }

    private fun Context.button(node: Any?): DialogButton {
        val compound = compound(node, "button")
        val label = text(compound["label"] ?: fail("Missing button label"))
        val action = compound["action"]?.let { action(it) }
        val tooltip = compound["tooltip"]?.let { text(it) }
        val width = int(compound, "width", DEFAULT_BUTTON_WIDTH, 1, 1024)
        return DialogButton(label, action, tooltip, width)
    }

    private fun Context.action(node: Any?): DialogAction {
        val compound = compound(node, "action")
        val type = identifier(compound["type"] ?: fail("Missing action type"))
        require(type.toString() in ACTION_TYPES) { "Unknown action type: $type" }
        return when (type.toString()) {
            "minecraft:change_page" -> DialogAction.ChangePage(int(compound, "page", null, 1, Int.MAX_VALUE))
            "minecraft:copy_to_clipboard" -> DialogAction.CopyToClipboard(string(compound["value"] ?: fail("Missing clipboard value")) ?: fail("Missing clipboard value"))
            "minecraft:custom" -> DialogAction.Custom(identifier(compound["id"] ?: fail("Missing custom action id")), compound["payload"])
            "minecraft:dynamic/custom" -> DialogAction.DynamicCustom(identifier(compound["id"] ?: fail("Missing dynamic action id")), compound["additions"]?.let { compound(it, "additions") })
            "minecraft:dynamic/run_command" -> DialogAction.DynamicRunCommand(DialogTemplate.parse(string(compound["template"] ?: fail("Missing command template")) ?: fail("Missing command template")))
            "minecraft:open_url" -> {
                val uri = try {
                    URI(string(compound["url"] ?: fail("Missing url")) ?: fail("Missing url"))
                } catch (error: Exception) {
                    throw IllegalArgumentException("Invalid url", error)
                }
                require(isWebLink(uri)) { "Invalid url scheme: ${uri.scheme}" }
                DialogAction.OpenURL(uri)
            }

            "minecraft:run_command" -> DialogAction.RunCommand(command(compound))
            "minecraft:show_dialog" -> DialogAction.ShowDialog(holder(compound["dialog"] ?: fail("Missing dialog")))
            "minecraft:suggest_command" -> DialogAction.SuggestCommand(command(compound))
            else -> fail("Unknown action type")
        }
    }

    fun isWebLink(uri: URI) = uri.scheme?.lowercase() in setOf("http", "https")

    private fun command(compound: Map<*, *>): String {
        val command = string(compound["command"] ?: fail("Missing command")) ?: fail("Missing command")
        require(command.all { it.code >= 0x20 && it.code != 0x7F && it.code != 0xA7 }) { "Invalid command character" }
        return command
    }

    private fun Context.text(node: Any?): ChatComponent {
        NbtComponents.requireDecodable(node) { dialog -> holder(dialog) }
        return NbtComponents.of(node, translator, registries, reference, registryAccess)
    }

    private fun values(node: Any?, compact: Boolean): List<Any?> {
        if (compact && node !is List<*> && node !is ByteArray && node !is IntArray && node !is LongArray) {
            return listOf(node)
        }
        return when (node) {
            is List<*> -> node.map { if (it is Map<*, *> && it.size == 1 && it.keys.first() == "") it.values.first() else it }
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
        return try {
            ResourceLocationUtil.identifier(string)
        } catch (error: IllegalArgumentException) {
            throw IllegalArgumentException("Invalid identifier: $string", error)
        }
    }

    private fun skip(kind: String, type: String): Nothing? {
        Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Skipping unknown dialog $kind type: $type" }
        return null
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)

    const val DEFAULT_BUTTON_WIDTH = 150
    const val DEFAULT_MESSAGE_WIDTH = 200
    const val DEFAULT_INPUT_WIDTH = 200
}
