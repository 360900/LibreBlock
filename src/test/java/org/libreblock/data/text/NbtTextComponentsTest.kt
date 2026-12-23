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

import org.libreblock.assets.IntegratedAssets
import org.libreblock.data.chat.ChatText
import org.libreblock.data.container.stack.ItemComponents
import org.libreblock.data.entities.entities.player.properties.textures.metadata.SkinModel
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.manager.LanguageManager
import org.libreblock.data.language.placeholder.PlaceholderUtil
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.bidi.BidiUtil
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.TextColors
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.TextDataForm
import org.libreblock.util.json.Jackson
import org.junit.jupiter.api.BeforeAll
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.*
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

/** Test vectors of data/nbt-text-components. */
class NbtTextComponentsTest {
    companion object {
        @JvmStatic
        @BeforeAll
        fun assets() {
            if (!IntegratedAssets.DEFAULT.loaded) IntegratedAssets.DEFAULT.load()
        }
    }

    private val language = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf())

    private fun decode(value: Any) = ChatComponent.ofTree(TextComponentDecoder.decode(value), language, null, restricted = true)
    private fun json(json: String) = ChatComponent.ofTree(TextComponentDecoder.decode(Jackson.MAPPER_LENIENT.readValue(json, Any::class.java), registries = false), language, null, restricted = true)
    private fun ChatComponent.texts(): List<TextComponent> = when (this) {
        is TextComponent -> listOf(this)
        is BaseComponent -> parts.flatMap { it.texts() }
        else -> emptyList()
    }

    @Test
    fun `open url takes every web uri`() {
        val url = "https://a.test:port/"
        fun open(url: String) = decode(mapOf("text" to "x", "click_event" to mapOf("action" to "open_url", "url" to url)))
        assertEquals(mapOf("text" to "x", "click_event" to mapOf("action" to "open_url", "url" to url)), open(url).toNbt())
        for (refused in listOf("ftp://a.test/", "a.test", "https://a.test/a|b")) assertThrows<Exception>(refused) { open(refused) }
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
        val parsed = ChatComponent.plain(text, null, false).texts().single()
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
        val parsed = ChatComponent.plain("§za§", null, false).texts().single()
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
        assertSame(ChatComponent.EMPTY, ChatComponent.plain("", null, false))
    }

    @Test
    fun `plain text extraction emits the object fallback and stops at 1048576 units`() {
        val sprite = decode(mapOf("text" to "a§c", "extra" to listOf(mapOf("object" to "atlas", "sprite" to "minecraft:block/stone"), "b")))
        assertEquals("a§c[block/stone]b", sprite.plain)
        val long = BaseComponent(TextComponent("x".repeat(TextVisit.MAX_PLAIN_LENGTH - 2)), decode("§cyz"), TextComponent("tail"))
        assertEquals(TextVisit.MAX_PLAIN_LENGTH, long.plain.length)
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
        assertEquals("@n", decode(mapOf("selector" to "@n")).message)
    }

    @Test
    fun `selector components use the command selector parser`() {
        val allOptions = "@e[name=!a,distance=1..2,level=1,x=1,y=2,z=3,dx=1,dy=2,dz=3," +
            "x_rotation=0..90,y_rotation=0,limit=5,sort=nearest,gamemode=!creative,team=red," +
            "type=#minecraft:boss,tag=!boss,nbt={a:1},scores={a=1}," +
            "advancements={minecraft:story/root=true},predicate=minecraft:foo]"
        for (selector in listOf(
            "@a", "@e", "@n", "@p", "@r", "@s",
            "@e[tag=boss]", "@e[type=!pig,type=!zombie]", "@e[type=pig]", allOptions,
        )) {
            assertEquals(selector, decode(mapOf("selector" to selector)).message, selector)
        }
        assertEquals("", decode(mapOf("nbt" to "a.b", "storage" to "t:s", "entity" to "@e[tag=boss]")).message)
        for (selector in listOf("@e[", "@e[type=not_a_real_entity]", "@e[tag=boss", "@p extra")) {
            assertFalse(TextSyntax.isSelector(selector), selector)
        }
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
    fun `nbt block source uses the block position syntax`() {
        for (block in listOf("1 2 3", "~ ~1 -5", "^ ^ ^.5", "~1.5 2 3")) assertTrue(TextSyntax.isBlockPosition(block), block)
        for (block in listOf("+1 2 3", "1e5 2 3", "1d 2 3", "~NaN 2 3", "~Infinity 2 3", "0x1p3 2 3", "1.5 2 3", "1 2", "1 ^ 3")) assertFalse(TextSyntax.isBlockPosition(block), block)
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("nbt" to "a.b", "block" to "+1 2 3")) }
    }

    @Test
    fun `fuzzy matching falls through`() {
        val decoded = TextComponentDecoder.decode(mapOf("selector" to "@p extra", "nbt" to "a.b", "storage" to "t:s"))
        assertEquals("nbt", (decoded as Map<*, *>)["type"])
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("type" to "selector", "selector" to "@p extra", "nbt" to "a.b", "storage" to "t:s")) }
    }

    @Test
    fun `codec validation falls through failed content candidates`() {
        TextComponentDecoder.decode(mapOf("selector" to "@p", "separator" to 1, "nbt" to "a.b", "storage" to "t:s"))
        TextComponentDecoder.decode(mapOf("text" to 1, "translate" to "x"))
        TextComponentDecoder.decode(mapOf("nbt" to "a.b", "storage" to "t:s", "interpret" to 1.toByte(), "plain" to 1.toByte(), "object" to "atlas", "sprite" to "minecraft:block/stone"))
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("type" to "selector", "selector" to "@p", "separator" to 1, "nbt" to "a.b", "storage" to "t:s")) }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("selector" to 1, "nbt" to "a.b", "source" to "bad", "object" to "atlas", "sprite" to "minecraft:block/stone")) }
    }

    @Test
    fun `an explicit discriminator in a nested component fails only its own candidate`() {
        for (separator in listOf(mapOf("object" to "bad"), mapOf("nbt" to "a", "source" to "bad"))) {
            val node = mapOf("selector" to "@p", "separator" to separator, "nbt" to "a", "storage" to "t:s")
            assertEquals("nbt", (TextComponentDecoder.decode(node) as Map<*, *>)["type"])
            assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(node + ("type" to "selector")) }
        }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("nbt" to "a", "source" to "bad", "storage" to "t:s", "object" to "atlas", "sprite" to "a")) }
    }

    @Test
    fun `empty root text uses no budget`() {
        val component = decode(mapOf("text" to "", "extra" to List(TextVisit.MAX_PIECES) { "a" }))
        assertEquals(TextVisit.MAX_PIECES, component.message.length)
    }

    @Test
    fun `a piece with legacy codes uses one slot of the budget`() {
        val component = decode(mapOf("text" to "", "extra" to List(TextVisit.MAX_PIECES - 1) { "a" } + "§cx§ly" + "z"))
        assertEquals("a".repeat(TextVisit.MAX_PIECES - 1) + "xy", component.message)
        assertEquals("a".repeat(TextVisit.MAX_PIECES - 1) + "§cx§ly", component.plain)
        assertEquals(TextVisit.MAX_PIECES + 1, TextVisit.styledPieces(component).size)
        assertEquals("a".repeat(TextVisit.MAX_PIECES - 1) + "xy", BidiUtil.visual(component, rightToLeft = true).message)
    }

    @Test
    fun `legacy code siblings each use one piece slot`() {
        val component = decode(mapOf("text" to "", "extra" to List(TextVisit.MAX_PIECES) { "§ca§lb" }))
        assertEquals(component.message, "ab".repeat(TextVisit.MAX_PIECES))
    }

    @Test
    fun `continuation pieces cannot pass the budget`() {
        fun continuation(text: String) = TextComponent(text).apply { continuation = true }
        fun styled(text: ChatComponent, limit: Int) = TextVisit.styledPieces(text, limit).joinToString("") { it.message }
        fun plain(text: ChatComponent, limit: Int) = StringBuilder().also { builder -> TextVisit.plain(text, limit) { builder.append(it); true } }.toString()
        val only = BaseComponent(mutableListOf<ChatComponent>(continuation("x"), continuation("y")))
        assertEquals("", styled(only, 0))
        assertEquals("", plain(only, 0))
        val leading = BaseComponent(mutableListOf<ChatComponent>(continuation("x"), TextComponent("a")))
        assertEquals("x", styled(leading, 1))
        assertEquals("x", plain(leading, 1))
        val detached = BaseComponent(mutableListOf<ChatComponent>(TextComponent("a"), BaseComponent(mutableListOf<ChatComponent>(continuation("y")))))
        assertEquals("a", styled(detached, 1))
        assertEquals("a", plain(detached, 1))
        val afterEmpty = BaseComponent(mutableListOf<ChatComponent>(TextComponent("a"), EmptyComponent, continuation("y")))
        assertEquals("a", styled(afterEmpty, 1))
        val legacy = BaseComponent(mutableListOf<ChatComponent>(TextComponent("a"), continuation("y"), TextComponent("b")))
        assertEquals("ay", styled(legacy, 1))
        assertEquals("ay", plain(legacy, 1))
        val budget = BaseComponent((List<ChatComponent>(TextVisit.MAX_PIECES) { TextComponent("a") } + listOf(BaseComponent(mutableListOf<ChatComponent>(continuation("y"))))).toMutableList())
        assertEquals("a".repeat(TextVisit.MAX_PIECES), budget.message)
    }

    @Test
    fun `visual order keeps the budget of its source pieces`() {
        val pieces = List(TextVisit.MAX_PIECES - 2) { mapOf("text" to "a", "color" to if (it % 2 == 0) "red" else "blue") }
        val component = decode(mapOf("text" to "", "extra" to listOf("\u05d0") + pieces + "§c\u05d2§l\u05d3"))
        val visual = BidiUtil.visual(component, rightToLeft = true)
        assertEquals("\u05d3\u05d2" + "a".repeat(TextVisit.MAX_PIECES - 2) + "\u05d0", visual.message)
        assertEquals(TextVisit.MAX_PIECES, TextVisit.styledPieces(visual).count { !it.continuation })
    }

    @Test
    fun `empty primitive arguments use the budget`() {
        val template = "%1\$s".repeat(TextVisit.MAX_PIECES)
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
        assertEquals("${ObjectComponent.PLACEHOLDER}!", component.message)
        assertEquals("[block/stone]!", component.plain)
        assertEquals(ObjectComponent.PLACEHOLDER.toString(), decode(mapOf("atlas" to "foo:bar", "sprite" to "baz:qux")).message)
        assertEquals("[baz:qux@foo:bar]", decode(mapOf("atlas" to "foo:bar", "sprite" to "baz:qux")).plain)
    }

    @Test
    fun `player object fallbacks`() {
        assertEquals("[Tester head]", decode(mapOf("player" to "Tester")).plain)
        assertEquals("[ head]", decode(mapOf("player" to "")).plain)
        assertEquals("[unknown player head]", decode(mapOf("player" to mapOf("id" to intArrayOf(0, 0, 0, 0)))).plain)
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
    fun `show item components patch is validated as component data`() {
        fun show(components: Any?) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        assertNotNull(TextComponentDecoder.decode(show(mapOf("minecraft:max_stack_size" to 2))))
        assertNotNull(TextComponentDecoder.decode(show(mapOf("!minecraft:max_stack_size" to emptyMap<String, Any>()))))
        assertNotNull(TextComponentDecoder.decode(show(mapOf("minecraft:food" to mapOf("nutrition" to 4, "saturation" to 0.5f, "can_always_eat" to false)))))
        val invalid = listOf(
            show(mapOf("minecraft:max_stack_size" to 0)),
            show(mapOf("minecraft:food" to mapOf("nutrition" to -1, "saturation" to 0.5f, "can_always_eat" to false))),
            show(mapOf("minecraft:stored_enchantments" to mapOf("minecraft:sharpness" to 0))),
            show(mapOf("!minecraft:max_stack_size" to 1)),
            show(mapOf("!minecraft:max_stack_size" to mapOf("a" to 1))),
            show("bad"),
        )
        for (component in invalid) {
            assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(component) }
            assertThrows<IllegalArgumentException> { TextDataForm.of(component) }
            assertThrows<IllegalArgumentException> { NbtComponents.validate(component, null) }
        }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(show(mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1))), registries = false) }
    }

    @Test
    fun `repeated direct partial predicates are rejected`() {
        val damage = mapOf("damage" to 1)
        fun predicates(vararg entries: Pair<String, Any?>) = DataFormCodec.RepeatedKeyMap(entries.toList())
        fun canBreak(predicates: Map<String, Any?>) = mapOf("minecraft:can_break" to mapOf("predicates" to predicates))
        fun lock(predicates: Map<String, Any?>) = mapOf("minecraft:lock" to mapOf("predicates" to predicates))
        for (patch in listOf(::canBreak, ::lock)) {
            assertNotNull(DataFormCodec.patch(patch(predicates("minecraft:damage" to damage, "minecraft:max_stack_size" to emptyMap<String, Any>(), "minecraft:max_stack_size" to emptyMap<String, Any>()))))
            assertThrows<IllegalArgumentException> { DataFormCodec.patch(patch(predicates("minecraft:damage" to damage, "minecraft:damage" to damage))) }
        }
    }

    @Test
    fun `invalid sign messages fail and invalid filtered messages count as absent`() {
        val lines = listOf("a", "", "", "")
        fun sign(vararg fields: Pair<String, Any?>) = DataFormCodec.patch(mapOf("minecraft:sign_text_front" to mapOf("messages" to lines, *fields)))["minecraft:sign_text_front"] as Map<*, *>
        assertEquals(4, (sign("filtered_messages" to listOf("b", "", "", ""))["filtered_messages"] as List<*>).size)
        for (invalid in listOf(listOf("b", "", ""), listOf(mapOf("text" to "b", "hover_event" to mapOf("action" to "unknown")), "", "", ""), "bad")) {
            val side = sign("filtered_messages" to invalid)
            assertTrue("filtered_messages" !in side, "filtered $invalid")
            assertEquals(sign(), side)
        }
        assertThrows<IllegalArgumentException> { DataFormCodec.patch(mapOf("minecraft:sign_text_front" to mapOf("messages" to listOf("a")))) }
    }

    @Test
    fun `context-free show item rejects block lists even with built-in block ids`() {
        fun show(components: Any?) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        val blockLists = listOf(
            mapOf("minecraft:can_break" to mapOf("blocks" to "minecraft:stone")),
            mapOf("minecraft:can_place_on" to mapOf("blocks" to listOf("minecraft:stone", "minecraft:dirt"))),
            mapOf("minecraft:can_place_on" to listOf(mapOf("blocks" to "#minecraft:logs"))),
        )
        for (components in blockLists) {
            assertNotNull(TextComponentDecoder.decode(show(components)))
            assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(show(components), registries = false) }
            assertThrows<IllegalArgumentException> { NbtComponents.validate(show(components), null) }
        }
        assertNotNull(TextComponentDecoder.decode(show(mapOf("minecraft:can_break" to mapOf("state" to mapOf("facing" to "north")))), registries = false))
    }

    @Test
    fun `context-free show item rejects registry-bound sets inside partial and item predicates`() {
        fun show(components: Any?) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        val bound = listOf(
            mapOf("minecraft:can_break" to mapOf("predicates" to mapOf("minecraft:enchantments" to listOf(mapOf("enchantments" to "minecraft:sharpness"))))),
            mapOf("minecraft:can_place_on" to mapOf("predicates" to mapOf("minecraft:potion_contents" to mapOf("potions" to "#minecraft:any")))),
            mapOf("minecraft:can_break" to mapOf("predicates" to mapOf("minecraft:bundle_contents" to mapOf("items" to mapOf("contains" to listOf(mapOf("items" to "minecraft:stone"))))))),
            mapOf("minecraft:lock" to mapOf("items" to "minecraft:stone")),
            mapOf("minecraft:lock" to mapOf("predicates" to mapOf("minecraft:trim" to mapOf("material" to "minecraft:gold")))),
        )
        for (components in bound) {
            assertNotNull(DataFormCodec.patch(components))
            assertNotNull(TextComponentDecoder.decode(show(components)))
            assertThrows<IllegalArgumentException> { DataFormCodec.patch(components, registryAccess = false) }
            assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(show(components), registries = false) }
            assertThrows<IllegalArgumentException> { TextDataForm.of(show(components), registryAccess = false) }
            assertThrows<IllegalArgumentException> { NbtComponents.validate(show(components), null) }
        }
        val unbound = mapOf("minecraft:can_break" to mapOf("predicates" to mapOf("minecraft:damage" to mapOf("damage" to 1))))
        assertNotNull(TextComponentDecoder.decode(show(unbound), registries = false))
        assertNotNull(DataFormCodec.patch(unbound, registryAccess = false))
    }

    @Test
    fun `context-free show item rejects a nested show item with registry-bound components`() {
        fun show(components: Any?) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        val inner = show(mapOf("minecraft:can_break" to mapOf("blocks" to "minecraft:stone")))
        val nested = listOf(
            mapOf("minecraft:custom_name" to inner),
            mapOf("minecraft:item_name" to inner),
            mapOf("minecraft:lore" to listOf("a", inner)),
            mapOf("minecraft:sign_text_front" to mapOf("messages" to listOf(inner, "", "", ""))),
            mapOf("minecraft:custom_name" to mapOf("text" to "y", "extra" to listOf(show(mapOf("minecraft:custom_name" to inner))))),
        )
        for (components in nested) {
            assertNotNull(TextComponentDecoder.decode(show(components)))
            assertNotNull(DataFormCodec.patch(components))
            assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(show(components), registries = false) }
            assertThrows<IllegalArgumentException> { DataFormCodec.patch(components, registryAccess = false) }
            assertThrows<IllegalArgumentException> { NbtComponents.validate(show(components), null) }
        }
        val plain = mapOf("minecraft:custom_name" to show(mapOf("minecraft:max_stack_size" to 2)), "minecraft:lore" to listOf(show(mapOf("minecraft:max_stack_size" to 3))))
        assertNotNull(TextComponentDecoder.decode(show(plain), registries = false))
        assertNotNull(DataFormCodec.patch(plain, registryAccess = false))
    }

    @Test
    fun `context-free inline show dialog rejects dialog references and registry-bound contents`() {
        fun notice(vararg fields: Pair<String, Any?>) = mapOf("type" to "minecraft:notice", "title" to "T", *fields)
        fun list(dialogs: Any?) = mapOf("type" to "minecraft:dialog_list", "title" to "T", "dialogs" to dialogs)
        fun click(dialog: Any?) = mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to dialog))
        val itemBody = mapOf("type" to "minecraft:item", "item" to mapOf("id" to "minecraft:stone", "components" to mapOf("minecraft:can_break" to mapOf("blocks" to "minecraft:stone"))))
        val bound = listOf(
            list(listOf("minecraft:other")),
            list("#minecraft:pause_screen_additions"),
            list(listOf(list(listOf("minecraft:other")))),
            notice("action" to mapOf("label" to "OK", "action" to mapOf("type" to "minecraft:show_dialog", "dialog" to "minecraft:other"))),
            notice("body" to listOf(itemBody)),
        )
        for (dialog in bound) {
            assertNotNull(DataFormCodec.dialogDataForm(dialog))
            assertNotNull(TextDataForm.of(click(dialog)))
            assertNotNull(TextComponentDecoder.decode(click(dialog)))
            assertThrows<IllegalArgumentException> { DataFormCodec.dialogDataForm(dialog, registryAccess = false) }
            assertThrows<IllegalArgumentException> { TextDataForm.of(click(dialog), registryAccess = false) }
            assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(click(dialog), registries = false) }
        }
        assertThrows<IllegalArgumentException> { TextDataForm.of(click("minecraft:other"), registryAccess = false) }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(click("minecraft:other"), registries = false) }

        val free = listOf(notice(), list(listOf(notice())), notice("body" to listOf(mapOf("type" to "minecraft:plain_message", "contents" to "b"))))
        for (dialog in free) {
            assertEquals(DataFormCodec.dialogDataForm(dialog), DataFormCodec.dialogDataForm(dialog, registryAccess = false))
            assertEquals(TextDataForm.of(click(dialog)), TextDataForm.of(click(dialog), registryAccess = false))
            assertNotNull(TextComponentDecoder.decode(click(dialog), registries = false))
        }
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

    private fun manager(vararg translators: Pair<String, org.libreblock.data.language.translate.Translator>) = LanguageManager(mutableMapOf(*translators))
    private fun languageFile(data: MutableMap<String, String>) = LanguageFile("en_us", Namespaces.MINECRAFT, data)
    private fun atlas(vararg extra: Pair<String, Any?>) = mapOf("object" to "atlas", "sprite" to "minecraft:block/stone") + extra
    @Test
    fun `translation decomposition follows the active language instance`() {
        val data = mutableMapOf("key" to "English"); val manager = manager(Namespaces.MINECRAFT to languageFile(data))
        val component = ChatComponent.ofTree(TextComponentDecoder.decode(mapOf("translate" to "key")), manager, null, true)
        val forced = manager.forceTranslate(minecraft("key"))
        assertEquals("English", component.message); assertEquals("English", forced.message)
        data["key"] = "Mutated"; assertEquals("English", component.message)
        val next = LanguageFile("de_de", Namespaces.MINECRAFT, mutableMapOf("key" to "Deutsch")); manager.translators[Namespaces.MINECRAFT] = next
        assertEquals("Deutsch", component.message); assertEquals("Deutsch", forced.message)
    }
    @Test
    fun `keybind direct visits follow rebinding and lookup is lazy`() {
        val previous = KeybindContents.resolver
        var lookups = 0
        var bound = "Space"
        KeybindContents.resolver = { name -> lookups++; if (name == "key.jump") bound else null }
        try {
            val component = ChatComponent.ofTree(TextComponentDecoder.decode(mapOf("keybind" to "key.jump")), manager(Namespaces.MINECRAFT to languageFile(mutableMapOf())), null, true) as BaseComponent
            assertEquals(0, lookups)
            assertEquals("Space", component.message); assertEquals(1, lookups)
            assertEquals("Space", component.message); assertEquals(2, lookups)
            bound = "Enter"
            assertEquals("Enter", component.message); assertEquals(3, lookups)
            assertEquals("Enter", component.message)
        } finally { KeybindContents.resolver = previous }
    }
    @Test
    fun `dynamic snapshots rebuild fresh parts and keep old parts unchanged`() {
        val previous = KeybindContents.resolver
        var bound = "Space"
        KeybindContents.resolver = { if (it == "key.jump") bound else null }
        try {
            val manager = manager(Namespaces.MINECRAFT to languageFile(mutableMapOf()))
            val component = ChatComponent.ofTree(TextComponentDecoder.decode(mapOf("keybind" to "key.jump", "extra" to listOf("!"))), manager, null, true) as BaseComponent
            val before = component.parts
            component.setFallbackColor(ChatColors.RED)
            val colored = component.parts
            assertNull(assertIs<TextComponent>(before.first()).color)
            assertEquals(ChatColors.RED, assertIs<TextComponent>(colored.first()).color)
            assertTrue(before.indices.all { before[it] !== colored[it] })
            bound = "Enter"
            val rebound = component.parts
            assertEquals("Enter", rebound.first().message)
            assertTrue(colored.indices.all { colored[it] !== rebound[it] })
            assertEquals("!", rebound.last().message)
        } finally { KeybindContents.resolver = previous }
    }
    @Test
    fun `object contents styled placeholder and unstyled fallback`() {
        val component = decode(atlas("fallback" to "", "extra" to listOf("!")))
        assertIs<BaseComponent>(component)
        val objectPart = component.texts()[0]
        assertIs<ObjectComponent>(objectPart)
        assertEquals("${ObjectComponent.PLACEHOLDER}!", component.message)
        assertEquals("!", component.plain)
        assertEquals(1, TextVisit.styledPieces(objectPart).size)
        assertEquals(0, countPieces(objectPart))
        val fallback = decode(atlas("fallback" to mapOf("text" to "§cback"), "extra" to listOf("!")))
        assertEquals("§cback!", fallback.plain)
        val many = decode(mapOf("translate" to "%1\$s".repeat(TextVisit.MAX_PIECES), "with" to listOf("")))
        val root = BaseComponent(ObjectComponent(ObjectComponent.AtlasSprite(ObjectComponent.BLOCKS, minecraft("block/stone")), "", fallbackComponent = many), TextComponent("tail"))
        assertEquals("", root.plain)
        val styled = decode(atlas("font" to "minecraft:alt", "extra" to listOf("!")))
        assertNull(styled.texts()[0].font); assertEquals(minecraft("alt"), styled.texts()[1].font); assertTrue(ChatText.usesCustomFont(styled.texts()[0]))
        val single = decode(atlas("fallback" to mapOf("text" to "x", "bold" to 1.toByte())))
        assertEquals("x", single.plain)
        assertEquals(1, TextVisit.styledPieces(single).size)
        assertIs<ObjectComponent>(TextVisit.styledPieces(single).single())
        val player = decode(mapOf("object" to "player", "hat" to false, "player" to mapOf(
            "name" to "Tester", "id" to intArrayOf(1, 2, 3, 4), "texture" to "a:b", "cape" to "c:d", "elytra" to "e:f", "model" to "slim",
            "properties" to listOf(mapOf("name" to "textures", "value" to "value", "signature" to "sig")),
        ))) as ObjectComponent
        val sprite = player.sprite as ObjectComponent.PlayerSprite
        assertEquals("Tester", sprite.name); assertEquals(java.util.UUID((1L shl 32) or 2L, (3L shl 32) or 4L), sprite.id)
        assertEquals(ResourceLocation.of("a:b"), sprite.texture); assertEquals(ResourceLocation.of("c:d"), sprite.cape); assertEquals(ResourceLocation.of("e:f"), sprite.elytra)
        assertEquals(false, sprite.hat)
        val profile = sprite.profile()
        assertEquals(ResolvableProfilePatch(sprite.texture!!, sprite.cape, sprite.elytra, SkinModel.SLIM), ResolvableProfilePatch(profile.patch.body!!, profile.patch.cape, profile.patch.elytra, profile.patch.model!!))
        assertEquals(listOf("textures"), profile.properties.map { it["name"] })
    }
    private data class ResolvableProfilePatch(val body: ResourceLocation, val cape: ResourceLocation?, val elytra: ResourceLocation?, val model: SkinModel)
    @Test
    fun `show_dialog inline definitions decode`() {
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice")))) }
        assertThrows<IllegalArgumentException> { TextDataForm.of(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice")))) }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice", "title" to mapOf("text" to "t", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:enchantments" to mapOf("minecraft:sharpness" to 1))))))), registries = false) }
        assertNotNull((TextComponentDecoder.decode(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice", "title" to "t")))) as Map<*, *>)["click_event"])
    }

    fun `show_dialog rules and show_item hover without components`() {
        val inline = TextComponentDecoder.decode(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice", "title" to "hi")))) as Map<*, *>
        assertNotNull((inline["click_event"] as Map<*, *>)["dialog"])
        val contextFree = TextComponentDecoder.decode(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to mapOf("type" to "minecraft:notice", "title" to "hi"))), registries = false) as Map<*, *>
        assertNotNull((contextFree["click_event"] as Map<*, *>)["dialog"])
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("text" to "x", "click_event" to mapOf("action" to "show_dialog", "dialog" to "a:b")), registries = false) }
        val bare = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone"))
        assertEquals("x", (TextComponentDecoder.decode(bare) as Map<*, *>)["text"])
        NbtComponents.validate(bare, null)
        fun show(components: Map<String, Any?>) = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone", "components" to components))
        val components = mapOf("minecraft:custom_name" to mapOf("text" to "safe"))
        assertEquals("x", (TextComponentDecoder.decode(show(components), registries = false) as Map<*, *>)["text"])
        NbtComponents.validate(show(components), null)
    }
    @Test
    fun `strict discriminators and field validation`() {
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("nbt" to "a.b", "source" to "bad", "object" to "atlas", "sprite" to "minecraft:block/stone")) }
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("object" to "bad", "player" to "Tester")) }
        val decoded = TextComponentDecoder.decode(mapOf("selector" to "@p", "separator" to 1, "nbt" to "a.b", "storage" to "t:s")) as Map<*, *>
        assertEquals("nbt", decoded["type"]); assertTrue("selector" !in decoded && "separator" !in decoded)
        for (numbers in listOf(listOf(1, 0, 0, 1), listOf(1.toByte(), 0.toByte(), 0.toByte(), 1.toByte()), listOf(1L, 0L, 0L, 1L))) assertEquals(0xFFFF0000.toInt(), TextComponentDecoder.shadowColor(numbers))
        for (bad in listOf(listOf(1, 1, 1), listOf(1, 1, 1, "1"))) assertThrows<IllegalArgumentException> { TextComponentDecoder.shadowColor(bad) }
        assertTrue(TextSyntax.isNbtPath("a.")); assertTrue(TextSyntax.isNbtPath("[]")); assertTrue(TextSyntax.isNbtPath("a.b[0].c"))
        assertFalse(TextSyntax.isNbtPath("a..b")); assertFalse(TextSyntax.isNbtPath("a.b extra"))
        assertThrows<IllegalArgumentException> { TextComponentDecoder.decode(mapOf("nbt" to "a..b", "storage" to "t:s")) }
        assertEquals("!", decode(mapOf("nbt" to "a.", "storage" to "t:s", "extra" to listOf("!"))).message)
        val profile = TextComponentDecoder.decode(mapOf("object" to "player", "player" to mapOf("name" to "Tester", "properties" to mapOf("b" to listOf("2"), "a" to listOf("1", "3"))))) as Map<*, *>
        val properties = ((profile["player"] as Map<*, *>)["properties"] as List<*>).map { it as Map<*, *> }
        assertEquals(listOf("a" to "1", "a" to "3", "b" to "2"), properties.map { it["name"] to it["value"] })
    }
    @Test
    fun `player sprite properties reach the sprite profile in both data forms`() {
        fun sprite(properties: Any) = (decode(mapOf("object" to "player", "player" to mapOf("name" to "Tester", "properties" to properties))) as ObjectComponent).sprite as ObjectComponent.PlayerSprite
        val mapped = sprite(linkedMapOf("textures" to listOf("e30="), "b" to listOf("1"), "a" to listOf("2"))).profile()
        assertEquals(listOf("a" to "2", "b" to "1", "textures" to "e30="), mapped.properties.map { it["name"] to it["value"] })
        assertFalse(mapped.dynamic)
        val listed = sprite(listOf(mapOf("name" to "a", "value" to "1"), mapOf("name" to "textures", "value" to "e30=", "signature" to "sig"), mapOf("name" to "a", "value" to "3"))).profile()
        assertEquals(listOf("a" to "1", "a" to "3", "textures" to "e30="), listed.properties.map { it["name"] to it["value"] })
        assertEquals("sig", listed.properties.last()["signature"])
        assertFalse(listed.dynamic)
        assertTrue(sprite(emptyMap<String, Any>()).profile().dynamic)
    }
    @Test
    fun `styled message extraction stops after 65536 pieces`() {
        val component = BaseComponent((List(TextVisit.MAX_PIECES) { TextComponent("a") } + TextComponent("b")).toMutableList())
        assertEquals(TextVisit.MAX_PIECES, component.message.length); assertTrue(component.message.all { it == 'a' })
    }
    @Test
    fun `hover text and entity names translate with the active language`() {
        val language = LanguageFile("en_us", Namespaces.MINECRAFT, mutableMapOf("a.b" to "Translated"))
        fun hover(event: Map<String, Any>) = (ChatComponent.ofTree(TextComponentDecoder.decode(mapOf("text" to "x", "hover_event" to event)), language, null, true) as TextComponent).hoverEvent
        assertEquals("Translated", assertIs<TextHoverEvent>(hover(mapOf("action" to "show_text", "value" to mapOf("translate" to "a.b", "fallback" to "f")))).text.message)
        assertEquals("Translated", assertIs<EntityHoverEvent>(hover(mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to intArrayOf(0, 0, 0, 1), "name" to mapOf("translate" to "a.b")))).name?.message)
    }
    @Test
    fun `text containing a url is one piece without a click event`() {
        val texts = decode(mapOf("text" to "see https://example.org now")).texts()
        assertEquals(listOf("see https://example.org now"), texts.map { it.message })
        assertNull(texts.single().clickEvent)
        assertNull(decode(mapOf("text" to "https://example.org")).texts().single().clickEvent)
    }
    @Test
    fun `network legacy strings never gain link click events`() {
        for (string in listOf("see https://example.org now", "https://example.org now", "§asee https://example.org")) {
            val texts = ChatComponent.of(string, restricted = true).texts()
            assertEquals(ChatText.stripColors(string), texts.joinToString("") { it.message })
            assertTrue(texts.all { it.clickEvent == null }, string)
        }
        // local strings still detect links
        assertNotNull(ChatComponent.of("see https://example.org now").texts().firstNotNullOfOrNull { it.clickEvent })
    }
    @Test
    fun `string hover values from the network never gain link click events`() {
        fun hover(event: Map<String, Any>) = (decode(mapOf("text" to "x", "hover_event" to event)) as TextComponent).hoverEvent
        for (value in listOf("see https://example.org", "https://example.org")) {
            val texts = assertIs<TextHoverEvent>(hover(mapOf("action" to "show_text", "value" to value))).text.texts()
            assertEquals(value, texts.joinToString("") { it.message })
            assertTrue(texts.all { it.clickEvent == null }, value)
        }
        val entity = assertIs<EntityHoverEvent>(hover(mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to intArrayOf(0, 0, 0, 1), "name" to "https://example.org")))
        assertEquals("https://example.org", entity.name?.message)
        assertTrue(entity.name!!.texts().all { it.clickEvent == null })
    }
    @Test
    fun `string hover values are literal text`() {
        fun hover(event: Map<String, Any>) = (decode(mapOf("text" to "x", "hover_event" to event)) as TextComponent).hoverEvent
        for (value in listOf("\"Hello\"", "[1]", """{"text":"a"}""")) {
            for (text in listOf(value, mapOf("text" to value))) {
                assertEquals(value, assertIs<TextHoverEvent>(hover(mapOf("action" to "show_text", "value" to text))).text.message)
                assertEquals(value, assertIs<EntityHoverEvent>(hover(mapOf("action" to "show_entity", "id" to "minecraft:pig", "uuid" to intArrayOf(0, 0, 0, 1), "name" to text))).name?.message)
            }
        }
    }
    @Test
    fun `chat without colors keeps network text free of links`() {
        val stripped = ChatText.withoutColors(ChatComponent.of("§ahttps://example.org §bsee https://example.org", restricted = true))
        val texts = stripped.texts()
        assertEquals("https://example.org see https://example.org", texts.joinToString("") { it.message })
        assertTrue(texts.all { it.clickEvent == null })
    }
    private fun countPieces(component: ChatComponent): Int {
        var pieces = 0
        TextVisit.plain(component) { pieces++; true }
        return pieces
    }

    private fun hovering(vararg event: Pair<String, Any>) = mapOf("text" to "x", "hover_event" to mapOf(*event))

    @Test
    fun `received text leaves out hover events with unregistered ids`() {
        val events = listOf(
            hovering("action" to "show_item", "id" to "minecraft:nope"),
            hovering("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("minecraft:nope" to 1)),
            hovering("action" to "show_item", "id" to "minecraft:stone", "components" to mapOf("!minecraft:nope" to emptyMap<String, Any>())),
            hovering("action" to "show_entity", "id" to "minecraft:nope", "uuid" to "00000000-0000-0000-0000-000000000001"),
        )
        for (event in events) {
            assertEquals("x", TextComponentDecoder.decode(event))
            assertThrows<IllegalArgumentException> { TextComponentDecoder.strict { TextComponentDecoder.decode(event) } }
            val nested = mapOf("text" to "y", "extra" to listOf(event))
            assertThrows<IllegalArgumentException> { TextComponentDecoder.strict { TextComponentDecoder.decode(nested) } }
        }
        assertEquals("x", TextComponentDecoder.decode(events[0])) // strictness ends with its action
    }

    @Test
    fun `a renamed component in a hover event fails the text`() {
        val event = hovering("action" to "show_item", "id" to "minecraft:stone", "count" to 1, "components" to mapOf("minecraft:fire_resistant" to emptyMap<String, Any>()))
        assertThrows<IllegalArgumentException> { TextComponentDecoder.strict { TextComponentDecoder.decode(event) } }
    }

    @Test
    fun `an nbt separator with an unregistered id counts as absent`() {
        fun nbt(separator: Any) = mapOf("nbt" to "a", "storage" to "x:y", "separator" to separator)
        val event = hovering("action" to "show_item", "id" to "minecraft:nope")
        TextComponentDecoder.strict {
            assertNotNull((TextComponentDecoder.decode(nbt("; ")) as Map<*, *>)["separator"])
            assertNull((TextComponentDecoder.decode(nbt(event)) as Map<*, *>)["separator"])
        }
    }
}
