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

import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.identified.ResourceLocationUtil
import org.libreblock.data.registries.registries.Registries
import org.libreblock.data.registries.registries.synced.SyncedSchemas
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
            "minecraft:notice" -> node["action"]?.let { DialogType.Notice(button(it)) } ?: DialogType.Notice(defaultNoticeAction(translator), standard = true)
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

    private fun Context.text(node: Any?): ChatComponent = NbtComponents.of(node, translator, registries, reference, registryAccess) { dialog -> holder(dialog) }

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
        if (!SyncedSchemas.probing) Log.log(LogMessageType.GENERAL, LogLevels.WARN) { "Skipping unknown dialog $kind type: $type" }
        return null
    }

    private fun defaultNoticeAction(translator: Translator?) = DialogButton((translator ?: IntegratedLanguage.LANGUAGE).forceTranslate(minecraft("gui.ok"), fallback = "OK"), null, null, DEFAULT_BUTTON_WIDTH)

    /**
     * The data form of a decoded [dialog]: fields at their decoding default are left out. [text] gives a text component's data form and
     * [components] an item component patch's.
     */
    fun encode(dialog: Dialog, text: (ChatComponent) -> Any?, components: (Any?) -> Map<String, Any?>): Map<String, Any?> = Encoder(text, components).dialog(dialog)

    private class Encoder(private val textForm: (ChatComponent) -> Any?, private val patchForm: (Any?) -> Map<String, Any?>) {
        private fun form(vararg entries: Pair<String, Any?>) = entries.filter { it.second != null }.toMap(LinkedHashMap())
        private fun <T> T.unless(default: T): T? = takeUnless { it == default }
        private fun text(component: ChatComponent?) = component?.let(textForm)

        private fun message(body: DialogBody.PlainMessage) = form("contents" to text(body.contents), "width" to body.width.unless(DEFAULT_MESSAGE_WIDTH))

        private fun holder(holder: DialogHolder): Any = when (holder) {
            is DialogHolder.Reference -> holder.id.toString()
            is DialogHolder.Inline -> dialog(holder.dialog)
        }

        private fun action(action: DialogAction) = when (action) {
            is DialogAction.ChangePage -> form("type" to "minecraft:change_page", "page" to action.page)
            is DialogAction.CopyToClipboard -> form("type" to "minecraft:copy_to_clipboard", "value" to action.value)
            is DialogAction.Custom -> form("type" to "minecraft:custom", "id" to action.id.toString(), "payload" to action.payload)
            is DialogAction.DynamicCustom -> form("type" to "minecraft:dynamic/custom", "id" to action.id.toString(), "additions" to action.additions)
            is DialogAction.DynamicRunCommand -> form("type" to "minecraft:dynamic/run_command", "template" to action.template.source)
            is DialogAction.OpenURL -> form("type" to "minecraft:open_url", "url" to action.url.toString())
            is DialogAction.RunCommand -> form("type" to "minecraft:run_command", "command" to action.command)
            is DialogAction.SuggestCommand -> form("type" to "minecraft:suggest_command", "command" to action.command)
            is DialogAction.ShowDialog -> form("type" to "minecraft:show_dialog", "dialog" to holder(action.dialog))
        }

        private fun button(button: DialogButton?) = button?.let {
            form("label" to text(it.label), "action" to it.action?.let(::action), "tooltip" to text(it.tooltip), "width" to it.width.unless(DEFAULT_BUTTON_WIDTH))
        }

        private fun body(body: DialogBody) = when (body) {
            is DialogBody.PlainMessage -> form("type" to "minecraft:plain_message") + message(body)
            is DialogBody.Item -> form(
                "type" to "minecraft:item",
                "item" to form("id" to body.item.toString(), "count" to body.count.unless(1), "components" to body.components?.let(patchForm)?.unless(emptyMap())),
                "description" to body.description?.let(::message),
                "height" to body.height.unless(16),
                "show_decorations" to body.showDecorations.unless(true),
                "show_tooltip" to body.showTooltip.unless(true),
                "width" to body.width.unless(16),
            )
        }

        private fun option(option: DialogOption): Any = if (!option.initial && option.display == null && option.id.isNotEmpty()) option.id
        else form("id" to option.id, "display" to text(option.display), "initial" to option.initial.unless(false))

        private fun input(input: DialogInput) = form("key" to input.key) + when (val control = input.control) {
            is DialogInputControl.Toggle -> form(
                "type" to "minecraft:boolean", "label" to text(control.label), "initial" to control.initial.unless(false),
                "on_false" to control.onFalse.unless("false"), "on_true" to control.onTrue.unless("true"),
            )
            is DialogInputControl.Text -> form(
                "type" to "minecraft:text", "label" to text(control.label), "initial" to control.initial.unless(""),
                "label_visible" to control.labelVisible.unless(true), "max_length" to control.maxLength.unless(32),
                "multiline" to control.multiline?.let { form("height" to it.height, "max_lines" to it.maxLines) }, "width" to control.width.unless(DEFAULT_INPUT_WIDTH),
            )
            is DialogInputControl.SingleOption -> form(
                "type" to "minecraft:single_option", "label" to text(control.label), "options" to control.options.map(::option),
                "label_visible" to control.labelVisible.unless(true), "width" to control.width.unless(DEFAULT_INPUT_WIDTH),
            )
            is DialogInputControl.NumberRange -> form(
                "type" to "minecraft:number_range", "end" to control.end, "label" to text(control.label), "start" to control.start, "initial" to control.initial,
                "label_format" to control.labelFormat.unless("options.generic_value"), "step" to control.step, "width" to control.width.unless(DEFAULT_INPUT_WIDTH),
            )
        }

        private fun type(type: DialogType) = when (type) {
            is DialogType.Notice -> form("type" to "minecraft:notice", "action" to if (type.standard) null else button(type.action))
            is DialogType.Confirmation -> form("type" to "minecraft:confirmation", "yes" to button(type.yes), "no" to button(type.no))
            is DialogType.MultiAction -> form("type" to "minecraft:multi_action", "actions" to type.actions.map(::button), "columns" to type.columns.unless(2), "exit_action" to button(type.exit))
            is DialogType.ServerLinks -> form(
                "type" to "minecraft:server_links", "button_width" to type.buttonWidth.unless(DEFAULT_BUTTON_WIDTH), "columns" to type.columns.unless(2), "exit_action" to button(type.exit),
            )
            is DialogType.DialogList -> form(
                "type" to "minecraft:dialog_list",
                "dialogs" to when (val set = type.dialogs) {
                    is DialogSet.Tag -> "#${set.id}"
                    is DialogSet.Direct -> set.dialogs.map(::holder).let { it.singleOrNull() ?: it }
                },
                "button_width" to type.buttonWidth.unless(DEFAULT_BUTTON_WIDTH), "columns" to type.columns.unless(2), "exit_action" to button(type.exit),
            )
        }

        fun dialog(dialog: Dialog): Map<String, Any?> {
            val specific = type(dialog.type)
            val common = form(
                "title" to text(dialog.title),
                "external_title" to text(dialog.externalTitle),
                "after_action" to AFTER_ACTIONS.entries.first { it.value == dialog.afterAction }.key.unless("close"),
                "pause" to dialog.pause.unless(true),
                "can_close_with_escape" to dialog.canCloseWithEscape.unless(true),
                "body" to dialog.body.map(::body).unless(emptyList()),
                "inputs" to dialog.inputs.map(::input).unless(emptyList()),
            )
            return form("type" to specific["type"]) + common + specific
        }
    }

    private fun fail(message: String): Nothing = throw IllegalArgumentException(message)

    const val DEFAULT_BUTTON_WIDTH = 150
    const val DEFAULT_MESSAGE_WIDTH = 200
    const val DEFAULT_INPUT_WIDTH = 200
}
