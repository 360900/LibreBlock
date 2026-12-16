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
package org.libreblock.data.text

import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.TextColors
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.util.json.Jackson
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of data/nbt-text-components. */
class NbtTextComponentsTest {
    private val language = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf())

    private fun decode(value: Any) = ChatComponent.ofTree(TextComponentDecoder.decode(value), language, null, restricted = true)
    private fun json(json: String) = ChatComponent.ofTree(TextComponentDecoder.decode(Jackson.MAPPER_LENIENT.readValue(json, Any::class.java), registries = false), language, null, restricted = true)
    private fun ChatComponent.texts(): List<TextComponent> = when (this) {
        is TextComponent -> listOf(this)
        is BaseComponent -> parts.flatMap { it.texts() }
        else -> emptyList()
    }

    @Test
    fun `color decode and re-encode`() {
        assertEquals("#123456", TextComponentDecoder.color("#123456"))
        assertEquals("#00000A", TextComponentDecoder.color("#+a"))
        assertEquals("#000000", TextComponentDecoder.color("#-0"))
        assertThrows<IllegalArgumentException> { TextComponentDecoder.color("#-1") }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.color("RED") }
    }

    @Test
    fun `effective text and shadow colors`() {
        assertEquals(0xFFFFFFFF.toInt(), TextColors.text(0xFFFFFFFF.toInt(), null))
        assertEquals(0xFF3F3F3F.toInt(), TextColors.shadow(0xFFFFFFFF.toInt(), null, true))

        val red = TextColors.text(0x80FFFFFF.toInt(), ChatColors.RED.rgb)
        assertEquals(0x80FF5555.toInt(), red)
        assertEquals(0x803F1515.toInt(), TextColors.shadow(red, null, true))

        assertEquals(0x4000FF00, TextColors.shadow(0x80FFFFFF.toInt(), 0x8000FF00.toInt(), false))
        assertEquals(0, TextColors.shadow(0xFFFFFFFF.toInt(), 0, true))
    }

    @Test
    fun `shadow color float list`() {
        assertEquals(0x7FFF7F00, TextComponentDecoder.shadowColor(listOf(1.0f, 0.5f, 0.0f, 0.5f)))
        assertEquals(0x7FFF7F00, decode(mapOf("text" to "a", "shadow_color" to listOf(1.0f, 0.5f, 0.0f, 0.5f))).texts().single().shadowColor)
    }

    @Test
    fun `style inheritance`() {
        val component = decode(mapOf("text" to "p", "color" to "red", "bold" to 1.toByte(), "font" to "minecraft:alt", "extra" to listOf(mapOf("text" to "c", "bold" to 0.toByte(), "font" to "minecraft:default", "underlined" to 1.toByte()))))
        val child = component.texts()[1]
        assertEquals(ChatColors.RED, child.color)
        assertTrue(FormattingCodes.BOLD !in child.formatting)
        assertTrue(FormattingCodes.UNDERLINED in child.formatting)
        assertEquals(minecraft("default"), child.font)
    }

    @Test
    fun `template decomposition`() {
        assertEquals("A A B", PlaceholderUtil.format("%s %1\$s %s", null, false, "A", "B").message)
        assertEquals("B-A", PlaceholderUtil.format("%2\$s-%s", null, false, "A", "B").message)
        assertEquals("%s X % %Y", PlaceholderUtil.format("%%s %s %% %%%s", null, false, "X", "Y").message)
        for (template in listOf("%1\$%", "%0\$s", "%2147483648\$s", "50% off")) {
            assertEquals(template, PlaceholderUtil.format(template, null, false, "A").message)
        }
    }

    @Test
    fun `missing key substitutes into the key`() {
        assertEquals("Hi Ada", decode(mapOf("translate" to "Hi %s", "with" to listOf("Ada"))).message)
    }

    @Test
    fun `empty fallback`() {
        assertEquals("", decode(mapOf("translate" to "x.y", "fallback" to "")).message)
    }

    @Test
    fun `non string fallback is ignored`() {
        val decoded = TextComponentDecoder.decode(mapOf("translate" to "x.y", "fallback" to 123))
        assertEquals("x.y", ChatComponent.ofTree(decoded, language, null, true).message)
    }

    @Test
    fun `nbt byte and json boolean arguments`() {
        assertEquals("1", decode(mapOf("translate" to "%s", "with" to listOf(1.toByte()))).message)
        assertEquals("true", json("""{"translate":"%s","with":[true]}""").message)
    }

    @Test
    fun `legacy codes do not cross template parts`() {
        val texts = decode(mapOf("translate" to "§chello %s!", "with" to listOf("bob"))).texts()
        assertEquals(listOf("hello ", "bob", "!"), texts.map { it.message })
        assertEquals(listOf(ChatColors.RED, null, null), texts.map { it.color })
    }

    @Test
    fun `legacy codes keep the piece style`() {
        val texts = decode(mapOf("text" to "§ca§lb§rc", "bold" to 1.toByte(), "shadow_color" to 0xFF00FF00.toInt(), "font" to "minecraft:alt")).texts()
        assertEquals(listOf("a", "b", "c"), texts.map { it.message })
        assertEquals(listOf(ChatColors.RED, ChatColors.RED, null), texts.map { it.color })
        assertEquals(listOf(false, true, true), texts.map { FormattingCodes.BOLD in it.formatting })
        for (text in texts) {
            assertEquals(0xFF00FF00.toInt(), text.shadowColor)
            assertEquals(minecraft("alt"), text.font)
        }
    }

    @Test
    fun `legacy codes do not leak into siblings`() {
        val texts = decode(mapOf("text" to "§la", "extra" to listOf("b"))).texts()
        assertEquals(listOf(true, false), texts.map { FormattingCodes.BOLD in it.formatting })
    }

    @Test
    fun `kelvin sign obfuscates`() {
        val text = "§Ka"
        assertEquals(text, LegacyComponentReader.strip(text))
        assertEquals("a", LegacyComponentReader.strip("§Ka"))
        val parsed = ChatComponent.plain(text, null, false, VisitBudget()).texts().single()
        assertEquals("a", parsed.message)
        assertTrue(FormattingCodes.OBFUSCATED in parsed.formatting)
    }

    @Test
    fun `plain nbt string names are literal text with legacy codes`() {
        fun name(value: String) = ItemComponents(mapOf(minecraft("custom_name") to value)).customName!!.texts()
        assertEquals(listOf("{\"text\":\"x\"}"), name("{\"text\":\"x\"}").map { it.message })
        assertEquals(listOf("[\"a\",\"b\"]"), name("[\"a\",\"b\"]").map { it.message })
        assertEquals(listOf("\"Bob\""), name("\"Bob\"").map { it.message })
        val red = name("§cBob").single()
        assertEquals("Bob", red.message)
        assertEquals(ChatColors.RED, red.color)
        assertEquals(listOf("{\"text\":\"x\"}"), NbtComponents.of("{\"text\":\"x\"}", language, null).texts().map { it.message })
    }

    @Test
    fun `unknown and trailing codes`() {
        val parsed = ChatComponent.plain("§za§", null, false, VisitBudget()).texts().single()
        assertEquals("a", parsed.message)
        assertNull(parsed.color)
        assertTrue(parsed.formatting.isEmpty())
    }

    /** Statements 6 to 8: unstyled plain text extraction (copying, narration, string conversion) keeps the raw section signs that styled extraction strips. */
    @Test
    fun `plain text extraction keeps legacy codes`() {
        val text = decode(mapOf("text" to "§ca§lb§rc", "bold" to true, "extra" to listOf("§od", mapOf("text" to "e§"))))
        assertEquals("abcde", text.message)
        assertEquals("§ca§lb§rc§ode§", text.plain)
        assertEquals("§za§", decode("§za§").plain)
        assertEquals("a", decode("§za§").message)
        assertEquals("§chello bob!", decode(mapOf("translate" to "§chello %s!", "with" to listOf("bob"))).plain)
        assertEquals("plain", decode("plain").plain)
        assertEquals("", ChatComponent.EMPTY.plain)
    }

    /** Statement 8: a piece made only of codes draws nothing but keeps its raw characters; an empty piece stays empty. */
    @Test
    fun `plain text extraction keeps a piece made only of legacy codes`() {
        for (codes in listOf("§a", "§c§l", "§z", "§", "§r§")) {
            val text = decode(codes)
            assertEquals(codes, text.plain)
            assertEquals("", text.message)
        }
        assertEquals("§a", ChatComponent.of("§a").plain)
        assertEquals("a§c§lb§r", decode(mapOf("text" to "a", "extra" to listOf("§c§l", "b", mapOf("text" to "§r")))).plain)
        assertEquals("§6 says hi", decode(mapOf("translate" to "%s says %s", "with" to listOf("§6", "hi"))).plain)
        assertEquals("", decode("").plain)
        assertSame(ChatComponent.EMPTY, ChatComponent.plain("", null, false, VisitBudget()))
    }

    @Test
    fun `plain text extraction emits the object fallback and stops at 1048576 units`() {
        val sprite = decode(mapOf("text" to "a§c", "extra" to listOf(mapOf("object" to "atlas", "sprite" to "minecraft:block/stone"), "b")))
        assertEquals("a§c[block/stone]b", sprite.plain)
        val long = BaseComponent(TextComponent("x".repeat(VisitBudget.MAX_PLAIN_LENGTH - 2)), decode("§cyz"), TextComponent("tail"))
        assertEquals(VisitBudget.MAX_PLAIN_LENGTH, long.plain.length)
        assertTrue(long.plain.endsWith("x§c"))
    }

    @Test
    fun `utf-16 decomposition`() {
        assertEquals(listOf(0xFFFD, 'A'.code), TextCodePoints.of("\uD800A").toList())
        assertEquals(listOf(0x1F600), TextCodePoints.of("😀").toList())
    }

    @Test
    fun `score accepts any name`() {
        assertEquals("ok", decode(mapOf("score" to mapOf("name" to "bad selector!", "objective" to "s"), "extra" to listOf("ok"))).message)
    }

    @Test
    fun `selector emits its pattern`() {
        assertEquals("@p!", decode(mapOf("selector" to "@p", "separator" to "/", "extra" to listOf("!"))).message)
    }

    @Test
    fun `invalid selectors`() {
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("selector" to "@p extra")) }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("selector" to "@p", "separator" to 1)) }
    }

    @Test
    fun `nbt lenient fields`() {
        assertEquals("!", decode(mapOf("nbt" to "a.b", "storage" to "t:s", "interpret" to "bad", "plain" to 1.toByte(), "separator" to 1, "extra" to listOf("!"))).message)
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("nbt" to "a.b", "storage" to "t:s", "interpret" to 1.toByte(), "plain" to 1.toByte())) }
    }

    @Test
    fun `fuzzy matching falls through`() {
        val decoded = TextComponentDecoder.decode(mapOf("selector" to "@p extra", "nbt" to "a.b", "storage" to "t:s"))
        assertEquals("nbt", (decoded as Map<*, *>)["type"])
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("type" to "selector", "selector" to "@p extra", "nbt" to "a.b", "storage" to "t:s")) }
    }

    @Test
    fun `empty root text uses no budget`() {
        val component = decode(mapOf("text" to "", "extra" to List(VisitBudget.MAX_PIECES) { "a" }))
        assertEquals(VisitBudget.MAX_PIECES, component.message.length)
    }

    @Test
    fun `empty primitive arguments use the budget`() {
        val template = "%1\$s".repeat(VisitBudget.MAX_PIECES)
        assertEquals("", decode(mapOf("translate" to template, "with" to listOf(""), "extra" to listOf("tail"))).message)
        assertEquals("", decode(mapOf("translate" to template, "with" to listOf(mapOf("text" to "")), "extra" to listOf("tail"))).message)
        assertEquals("tail", decode(mapOf("translate" to template, "with" to listOf(mapOf("text" to "", "color" to "red")), "extra" to listOf("tail"))).message)
    }

    @Test
    fun `atlas object`() {
        val component = decode(mapOf("object" to "atlas", "sprite" to "minecraft:block/stone", "font" to "minecraft:alt", "extra" to listOf("!")))
        val texts = component.texts()
        val sprite = assertIs<ObjectComponent>(texts[0])
        assertEquals(ObjectComponent.AtlasSprite(ObjectComponent.BLOCKS, minecraft("block/stone")), sprite.sprite)
        assertEquals(minecraft("alt"), texts[1].font)
        assertEquals("[block/stone]!", component.message)
        assertEquals("[baz:qux@foo:bar]", decode(mapOf("atlas" to "foo:bar", "sprite" to "baz:qux")).message)
    }

    @Test
    fun `player object fallbacks`() {
        assertEquals("[Steve head]", decode(mapOf("player" to "Steve")).message)
        assertEquals("[ head]", decode(mapOf("player" to "")).message)
        assertEquals("[unknown player head]", decode(mapOf("player" to mapOf("id" to intArrayOf(0, 0, 0, 0)))).message)
    }

    @Test
    fun `default skin of the nil uuid`() {
        val sprite = (decode(mapOf("player" to mapOf("id" to intArrayOf(0, 0, 0, 0)))) as ObjectComponent).sprite as ObjectComponent.PlayerSprite
        assertEquals(UUID(0, 0), sprite.uuid)
        assertEquals(0, sprite.defaultSkin)
        assertEquals(ResourceLocation.of("minecraft:entity/player/slim/alex"), ObjectComponent.defaultSkin(sprite.defaultSkin))
    }

    @Test
    fun `unregistered keybind`() {
        assertEquals("unknown.bind", decode(mapOf("keybind" to "unknown.bind")).message)
    }

    @Test
    fun `component list form`() {
        val texts = decode(listOf(mapOf("text" to "a", "color" to "red"), "b")).texts()
        assertEquals(listOf(ChatColors.RED, ChatColors.RED), texts.map { it.color })
    }

    @Test
    fun `show item rejects air and bad counts`() {
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:air"))) }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "count" to 100))) }
    }

    @Test
    fun `deep json nesting is an error`() {
        val json = "[".repeat(5000) + "\"a\"" + "]".repeat(5000)
        assertThrows<Exception> { json(json) }
    }

    @Test
    fun `registry bound item components need registry access`() {
        fun hover(components: Any) = mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        val cases = listOf(
            mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1)),
            mapOf("minecraft:can_break" to mapOf("blocks" to "minecraft:stone")),
        )
        for (components in cases) assertThrows<IllegalArgumentException> { NbtComponents.validate(hover(components), null) }
        assertThrows<IllegalArgumentException> { NbtComponents.validate(hover("not a compound"), null) }
    }

    private fun rejectsComponent(component: Any) {
        assertThrows<IllegalArgumentException> { NbtComponents.validate(component, null) }
    }

    @Test
    fun `nbt component validation checks style clicks and hovers`() {
        NbtComponents.validate(mapOf("text" to "a", "color" to "red", "bold" to 1.toByte(), "shadow_color" to 0xFF00FF00.toInt(), "font" to "minecraft:alt", "insertion" to "x"), null)
        rejectsComponent(mapOf("text" to "a", "color" to "not_a_color"))
        rejectsComponent(mapOf("text" to "a", "shadow_color" to listOf(1.0f, 2.0f, 3.0f)))
        rejectsComponent(mapOf("text" to "a", "font" to "Not A Font"))
        rejectsComponent(mapOf("text" to "a", "bold" to "yes"))
        rejectsComponent(mapOf("text" to "a", "click_event" to mapOf("action" to "open_file", "path" to "x")))
        rejectsComponent(mapOf("text" to "a", "click_event" to mapOf("action" to "open_url", "url" to "ftp://example.com")))
        rejectsComponent(mapOf("text" to "a", "click_event" to mapOf("action" to "run_command", "command" to "say \u00A7")))
        rejectsComponent(mapOf("text" to "a", "click_event" to mapOf("action" to "change_page", "page" to 0)))
        rejectsComponent(mapOf("text" to "a", "click_event" to mapOf("action" to "custom", "id" to "Bad Id")))
        rejectsComponent(mapOf("text" to "a", "click_event" to mapOf("action" to "unknown")))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "unknown")))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_text", "value" to mapOf("text" to "b", "color" to "nope"))))
        NbtComponents.validate(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone")), null)
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "value" to "minecraft:stone")))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:air")))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "count" to 100)))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to "bad")))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_entity", "id" to "minecraft:pig")))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to "not-a-uuid")))
        rejectsComponent(mapOf("text" to "a", "hover_event" to mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to listOf(1, 2, 3))))
    }

    @Test
    fun `nbt component validation reports registry references`() {
        val references = mutableListOf<Pair<String, String>>()
        val component = mapOf(
            "text" to "a",
            "hover_event" to mapOf(
                "action" to "show_item", "id" to "minecraft:stone", "count" to 2,
                "components" to mapOf(
                    "minecraft:enchantments" to mapOf("minecraft:sharpness" to 1),
                    "minecraft:can_break" to mapOf("blocks" to "#minecraft:logs"),
                ),
            ),
            "click_event" to mapOf("action" to "show_dialog", "dialog" to "minecraft:known"),
        )
        NbtComponents.validate(component, null, reference = { registry, id -> references += registry to id })
        assertTrue(("dialog" to "minecraft:known") in references)
        assertTrue(("item" to "minecraft:stone") in references)
        assertTrue(("enchantment" to "minecraft:sharpness") in references)
        assertTrue(("block" to "#minecraft:logs") in references)
    }
}
