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

import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.translate.Translator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.SessionTestUtil.createSession
import org.libreblock.protocol.packets.registry.DefaultPackets
import org.libreblock.protocol.packets.registry.PacketExtraHandler
import org.libreblock.protocol.protocol.ProtocolStates
import org.testng.Assert.assertEquals
import org.testng.Assert.assertNull
import org.testng.Assert.assertSame
import org.testng.Assert.assertThrows
import org.testng.annotations.Test

/** Decode rules and test vectors of spec ui/dialogs. */
@Test(groups = ["network"])
class DialogCodecTest {
    private val setup = org.libreblock.test.IT.VERSION
    private val registries = createSession().registries
    private val lookup = DialogCodec.DialogLookup { it == minecraft("known") }

    private fun notice(vararg fields: Pair<String, Any?>) = mapOf("type" to "minecraft:notice", "title" to "t") + fields

    private fun decode(tag: Any?, lookup: DialogCodec.DialogLookup? = this.lookup) = DialogCodec.decode(tag, registries, null, lookup, registryAccess = lookup != null)

    private fun fails(tag: Any?, lookup: DialogCodec.DialogLookup? = this.lookup) {
        assertThrows(IllegalArgumentException::class.java) { decode(tag, lookup) }
    }

    private fun input(type: String, vararg fields: Pair<String, Any?>) = notice("inputs" to listOf(mapOf("type" to type, "key" to "k", "label" to "l") + fields))

    private fun action(type: String, vararg fields: Pair<String, Any?>) = notice("action" to mapOf("label" to "b", "action" to mapOf("type" to type) + fields))

    private fun Dialog.control() = inputs.single().control

    private fun Dialog.action() = (type as DialogType.Notice).action.action

    fun `the OK button speaks the language of the dialog`() {
        val spoken = LanguageFile("xx_xx", Namespaces.MINECRAFT, mutableMapOf("gui.ok" to "Jawohl"))
        fun label(translator: Translator) = (DialogCodec.decode(notice(), registries, translator).type as DialogType.Notice).action.label.message
        assertEquals(label(spoken), "Jawohl")
        assertEquals(label(LanguageFile("xx_xx", Namespaces.MINECRAFT, mutableMapOf())), "OK")
    }

    fun `an action left out stays left out whatever the OK button reads`() {
        val languages = listOf("Jawohl", "D'accord").map { LanguageFile("xx_xx", Namespaces.MINECRAFT, mutableMapOf("gui.ok" to it)) }
        fun encoded(translator: Translator, vararg fields: Pair<String, Any?>) = DialogCodec.encode(DialogCodec.decode(notice(*fields), registries, translator), { it.message }, { emptyMap() })
        for (language in languages) {
            assertEquals(encoded(language), notice())
            for (label in listOf("OK", "Jawohl", "D'accord")) assertEquals(encoded(language, "action" to mapOf("label" to label)), notice("action" to mapOf("label" to label)))
        }
    }

    fun `defaults`() {
        val dialog = decode(notice())
        assertEquals(dialog.pause, true)
        assertEquals(dialog.canCloseWithEscape, true)
        assertEquals(dialog.afterAction, DialogAfterAction.CLOSE)
        assertNull(dialog.externalTitle)
        val button = (dialog.type as DialogType.Notice).action
        assertEquals(button.label.message, "OK")
        assertEquals(button.width, 150)
        assertNull(button.action)
    }

    fun `unknown body and input types are skipped`() {
        val dialog = decode(notice(
            "body" to listOf(mapOf("type" to "minecraft:future_body"), mapOf("type" to "minecraft:plain_message", "contents" to "m")),
            "inputs" to listOf(mapOf("type" to "minecraft:future_input", "key" to "a"), mapOf("type" to "minecraft:boolean", "key" to "b", "label" to "l")),
        ))
        assertEquals(dialog.body.size, 1)
        assertEquals(dialog.inputs.map { it.key }, listOf("b"))
        assertEquals(decode(notice("body" to mapOf("type" to "minecraft:future_body"))).body.size, 0)
        fails(notice("body" to mapOf("type" to "minecraft:plain_message")))
    }

    fun `dialog text validates inline show_dialog definitions`() {
        fun title(click: Map<String, Any?>) = notice("title" to mapOf("text" to "t", "click_event" to click))
        val valid = mapOf("type" to "minecraft:notice", "title" to "inner")
        assertEquals(decode(title(mapOf("action" to "show_dialog", "dialog" to valid))).title.message, "t")
        fails(title(mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice"))))
        val reference = notice("title" to mapOf("text" to "t", "click_event" to mapOf("action" to "show_dialog", "dialog" to "minecraft:known")))
        assertEquals(decode(reference).title.message, "t")
        fails(reference, lookup = null)
        val registryBound = title(mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice", "title" to mapOf("text" to "t", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1)))))))
        fails(registryBound, lookup = null)
        fails(title(mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice", "title" to mapOf("text" to "t", "click_event" to mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice")))))))
    }

    fun `pause with after action none fails`() {
        fails(notice("after_action" to "none"))
        fails(notice("pause" to 1.toByte(), "after_action" to "none"))
        assertEquals(decode(notice("pause" to 0.toByte(), "after_action" to "none")).afterAction, DialogAfterAction.NONE)
    }

    fun `pause with wait for response`() {
        val dialog = decode(notice("pause" to 1.toByte(), "after_action" to "wait_for_response"))
        assertEquals(DialogNavigation.target(dialog.afterAction), DialogNavigation.Target.WAITING)
    }

    fun `body accepts one element or a list`() {
        val single = decode(notice("body" to mapOf("type" to "minecraft:plain_message", "contents" to "x"))).body.single() as DialogBody.PlainMessage
        assertEquals(single.contents.message, "x")
        assertEquals(single.width, 200)
        assertEquals(decode(notice("body" to listOf(mapOf("type" to "plain_message", "contents" to "x", "width" to 50), mapOf("type" to "plain_message", "contents" to "y")))).body.map { (it as DialogBody.PlainMessage).width }, listOf(50, 200))
        fails(notice("body" to mapOf("type" to "plain_message", "contents" to "x", "width" to 1025)))
    }

    fun `item bodies`() {
        val item = decode(notice("body" to mapOf("type" to "item", "item" to "minecraft:stone", "description" to "d"))).body.single() as DialogBody.Item
        assertEquals(item.count, 1)
        assertEquals(item.width, 16)
        assertEquals(item.height, 16)
        assertEquals(item.description!!.width, 200)
        assertEquals(item.showDecorations, true)
        assertEquals((decode(notice("body" to mapOf("type" to "item", "item" to mapOf("id" to "minecraft:stone", "count" to 99)))).body.single() as DialogBody.Item).count, 99)
        fails(notice("body" to mapOf("type" to "item", "item" to mapOf("id" to "minecraft:stone", "count" to 100))))
        fails(notice("body" to mapOf("type" to "item", "item" to "minecraft:air")))
        fails(notice("body" to mapOf("type" to "item", "item" to "minecraft:stone", "width" to 257)))
    }

    fun `text initial longer than max length fails`() {
        fails(input("minecraft:text", "initial" to "abcd", "max_length" to 3))
        val text = decode(input("minecraft:text", "initial" to "abc", "max_length" to 3)).control() as DialogInputControl.Text
        assertEquals(text.initial, "abc")
        assertNull(text.multiline)
        assertEquals((decode(input("minecraft:text", "multiline" to emptyMap<String, Any>())).control() as DialogInputControl.Text).multiline, DialogInputControl.Text.Multiline(null, null))
        fails(input("minecraft:text", "multiline" to mapOf("height" to 513)))
    }

    fun `play dialog decode errors disconnect`() {
        assertSame(DefaultPackets.S2C[ProtocolStates.PLAY]!!["show_dialog"]!!.extra, PacketExtraHandler.Disconnect)
        assertSame(DefaultPackets.S2C[ProtocolStates.CONFIGURATION]!!["show_dialog"]!!.extra, PacketExtraHandler.Disconnect)
    }

    fun `single option entries`() {
        fails(input("minecraft:single_option", "options" to listOf(mapOf("id" to "a", "initial" to 1.toByte()), mapOf("id" to "b", "initial" to 1.toByte()))))
        fails(input("minecraft:single_option", "options" to emptyList<Any>()))
        val option = decode(input("minecraft:single_option", "options" to listOf("a", mapOf("id" to "b", "display" to "Bee")))).control() as DialogInputControl.SingleOption
        assertEquals(option.options.map { it.id }, listOf("a", "b"))
        assertNull(option.options[0].display)
        assertEquals(option.options[1].display!!.message, "Bee")
        assertEquals(DialogLogic.initialOption(option), 0)
        val wrapped = decode(input("minecraft:single_option", "options" to listOf(mapOf("" to "a"), mapOf("id" to "b", "display" to "Bee")))).control() as DialogInputControl.SingleOption
        assertEquals(wrapped.options.map { it.id }, listOf("a", "b"))
    }

    fun `number range validation`() {
        val range = decode(input("minecraft:number_range", "start" to 10.0f, "end" to 0.0f, "initial" to 8.0f, "step" to 3.0f)).control() as DialogInputControl.NumberRange
        assertEquals(range.labelFormat, "options.generic_value")
        assertEquals(DialogLogic.formatRange(DialogLogic.rangeValue(range, 1.0)), "2")
        decode(input("minecraft:number_range", "start" to 5.0f, "end" to 5.0f))
        fails(input("minecraft:number_range", "start" to 0.0f, "end" to 10.0f, "initial" to 11.0f))
        fails(input("minecraft:number_range", "start" to 0.0f, "end" to 10.0f, "step" to 0.0f))
        fails(input("minecraft:number_range", "start" to 0.0f, "end" to 10.0f, "step" to -1.0f))
    }

    fun `input keys`() {
        assertEquals(decode(notice("inputs" to listOf(mapOf("type" to "boolean", "key" to "", "label" to "l")))).inputs.single().key, "")
        fails(notice("inputs" to listOf(mapOf("type" to "boolean", "key" to "a-b", "label" to "l"))))
    }

    fun `templates`() {
        for (template in listOf("say hello", "say \$(a-b)", "say \$(x")) fails(action("minecraft:dynamic/run_command", "template" to template))
        val dialog = decode(notice("inputs" to listOf(mapOf("type" to "text", "key" to "", "label" to "l", "initial" to "ok")), "action" to mapOf("label" to "b", "action" to mapOf("type" to "dynamic/run_command", "template" to "say \$()"))))
        val values = DialogLogic.values(listOf("" to DialogLogic.textValue((dialog.control() as DialogInputControl.Text).initial)))
        assertEquals(DialogLogic.resolve(dialog.action()!!, values), DialogAction.RunCommand("say ok"))
    }

    fun `actions`() {
        assertEquals(decode(action("open_url", "url" to "HTTPS://example.org")).action(), DialogAction.OpenURL(java.net.URI("HTTPS://example.org")))
        fails(action("open_url", "url" to "ftp://example.org"))
        fails(action("run_command", "command" to "say \u00A7"))
        fails(action("change_page", "page" to 0))
        assertEquals(decode(action("dynamic/custom", "id" to "x")).action(), DialogAction.DynamicCustom(minecraft("x"), null))
    }

    fun `identifiers validate and normalize`() {
        assertEquals(decode(action("custom", "id" to "plain")).action(), DialogAction.Custom(minecraft("plain"), null))
        assertEquals(decode(action("custom", "id" to ":path")).action(), DialogAction.Custom(minecraft("path"), null))
        fails(action("custom", "id" to "Bad"))
        fails(action("custom", "id" to "a:B"))
        fails(action("custom", "id" to "..:a"))
        assertEquals(decode(action("custom", "id" to ":")).action(), DialogAction.Custom(minecraft(""), null))
        assertEquals(decode(action("custom", "id" to "minecraft:")).action(), DialogAction.Custom(minecraft(""), null))
        fails(notice("type" to "minecraft:NOTICE"))
    }

    fun `registry references need a lookup`() {
        val reference = action("show_dialog", "dialog" to "minecraft:known")
        assertEquals(decode(reference).action(), DialogAction.ShowDialog(DialogHolder.Reference(minecraft("known"))))
        fails(reference, null)
        fails(action("show_dialog", "dialog" to "minecraft:unknown"))
        val list = mapOf("type" to "dialog_list", "title" to "t", "dialogs" to "#minecraft:quick_actions")
        assertEquals((decode(list).type as DialogType.DialogList).dialogs, DialogSet.Tag(minecraft("quick_actions")))
        fails(list, null)
        assertEquals((decode(list + ("dialogs" to notice()), null).type as DialogType.DialogList).dialogs, DialogSet.Direct(listOf(DialogHolder.Inline(decode(notice())))))
    }

    fun `button lists`() {
        fails(mapOf("type" to "multi_action", "title" to "t", "actions" to emptyList<Any>()))
        val multi = decode(mapOf("type" to "multi_action", "title" to "t", "actions" to listOf(mapOf("label" to "a")))).type as DialogType.MultiAction
        assertEquals(multi.columns, 2)
        assertNull(multi.exit)
        val links = decode(mapOf("type" to "server_links", "title" to "t")).type as DialogType.ServerLinks
        assertEquals(links.buttonWidth, 150)
        fails(mapOf("type" to "server_links", "title" to "t", "columns" to 0))
    }

    fun `configuration rejects registry bound item components and dialog references`() {
        fun item(components: Any?) = notice("body" to mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "components" to components)))
        val cases = listOf(
            mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1)),
            mapOf("minecraft:can_break" to mapOf("blocks" to "minecraft:stone")),
        )
        for (components in cases) fails(item(components), null)
        fails(item("not a compound"), null)
        for (components in cases) decode(item(components))

        val hover = notice("title" to mapOf("text" to "t", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1)))))
        fails(hover, null)
        fails(notice("title" to mapOf("text" to "t", "click_event" to mapOf("action" to "show_dialog", "dialog" to "minecraft:x"))), null)
        decode(notice("title" to mapOf("text" to "t", "click_event" to mapOf("action" to "show_dialog", "dialog" to notice()))), null)
    }
}
