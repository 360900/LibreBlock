/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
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

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.uuid.UUIDUtil.toUUID
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.text.ChatComponent.Companion.chat
import org.libreblock.data.text.TextComponent.Companion.flag
import org.libreblock.data.text.events.click.OpenFileClickEvent
import org.libreblock.data.text.events.click.OpenURLClickEvent
import org.libreblock.data.text.events.click.SendMessageClickEvent
import org.libreblock.data.text.events.click.SuggestChatClickEvent
import org.libreblock.data.text.events.hover.EntityHoverEvent
import org.libreblock.data.text.events.hover.TextHoverEvent
import org.libreblock.data.text.formatting.FormattingCodes
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.RGBAColor
import org.libreblock.data.text.formatting.color.RGBColor.Companion.rgb
import org.junit.jupiter.api.Assertions
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.opentest4j.AssertionFailedError
import kotlin.test.assertEquals
import kotlin.test.assertSame

internal class ChatComponentTest {

    /** A piece behind a legacy color code, which sets every flag to false. */
    private fun coded(message: String, color: RGBAColor) = TextComponent(message).color(color).apply { cleared = TextComponent.ALL_CLEARED }

    @Test
    fun testEmpty() {
        assertSame(ChatComponent.EMPTY, "".chat())
    }

    @Test
    fun testSimpleText() {
        val expected = TextComponent("Test")
        val actual = "Test".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testSimpleColor() {
        val expected = coded("Test", ChatColors.RED)
        val actual = "§cTest".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testSimpleColoredFormatting() {
        val expected = coded("Test", ChatColors.RED).strikethrough()
        val actual = "§c§mTest".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testSwappedSimpleColoredFormatting() {
        val expected = coded("Test", ChatColors.RED) // a color code clears the formatting before it
        val actual = "§m§cTest".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun test2Texts() {
        val expected = BaseComponent(
            coded("Test", ChatColors.RED),
            coded("Next", ChatColors.GREEN),
        )
        val actual = "§cTest§aNext".chat()
        assertEquals(expected, actual)
    }


    @Test
    fun url1() {
        val expected = BaseComponent(
            coded("Test", ChatColors.RED),
            coded("https://bixilon.de", ChatColors.GREEN).clickEvent(OpenURLClickEvent("https://bixilon.de")),
        )
        val actual = "§cTest§ahttps://bixilon.de".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun url2() {
        val expected = BaseComponent(
            coded("Test ", ChatColors.RED),
            coded("file:/home/moritz", ChatColors.GREEN).clickEvent(OpenFileClickEvent("/home/moritz")),
        )
        val actual = ChatComponent.of("§cTest §afile:/home/moritz")
        assertEquals(expected, actual)
    }

    @Test
    fun url3() {
        val expected = BaseComponent(
            TextComponent("Hi, please take care of: "),
            TextComponent("https://bixilon.de/technoblade").clickEvent(OpenURLClickEvent("https://bixilon.de/technoblade")),
        )
        val actual = ChatComponent.of("Hi, please take care of: https://bixilon.de/technoblade")
        assertEquals(expected, actual)
    }

    @Test
    fun restrictedMode() {
        val expected = BaseComponent(
            coded("Test ", ChatColors.RED),
            coded("file:/home/moritz", ChatColors.GREEN),
        )
        val actual = ChatComponent.of("§cTest §afile:/home/moritz", restricted = true)
        assertEquals(expected, actual)
    }

    @Test
    fun test2FormattedTexts() {
        val expected = BaseComponent(
            coded("Test", ChatColors.RED).italic(),
            coded("Next", ChatColors.GREEN).italic(),
        )
        val actual = "§c§oTest§a§oNext".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testSimpleJsonReading() {
        val expected = TextComponent("Test")
        val actual = """{"text":"Test"}""".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testColorJsonReading() {
        val expected = TextComponent("Test").color(ChatColors.YELLOW)
        val actual = """{"text":"Test", "color": "yellow"}""".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testHexColor() {
        val expected = TextComponent("Test").color("#123456".rgb())
        val actual = """{"text":"Test", "color": "#123456"}""".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testJsonArray() {
        val expected = TextComponent("Test")
        val actual = """[{"text":"Test"}]""".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testJsonWithWhitespaces() {
        val expected = TextComponent("Test")
        val actual = """    {"text":"Test"}""".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun testInvalidJson() {
        val expected = TextComponent("""{text":"Test"}""")
        val actual = """{text":"Test"}""".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun cuberiteChatJson() {
        val expected = BaseComponent(TextComponent("<"), TextComponent("Bixilon"), TextComponent("> "), TextComponent("hello"))
        val actual = """{"extra":[{"text":"<"},{"text":"Bixilon"},{"text":"> "},{"text":"hello"}],"text":""}""".chat()
        assertEquals(expected, actual)
    }

    @Test
    fun `convert to json 1`() {
        val text = TextComponent("dummy")
        assertEquals(text.toJson(), mapOf("text" to "dummy"))
    }

    @Test
    fun `convert to json 2`() {
        val text = ChatComponent.of("dummy")
        assertEquals(text.toJson(), mapOf("text" to "dummy"))
    }

    @Test
    fun `a list nested first in a list is one component with the rest as its siblings`() {
        val nested = ChatComponent.of(listOf(listOf(mapOf("text" to "Deep", "color" to "red"), "er"), " Moss"))
        val flat = ChatComponent.of(mapOf("text" to "Deep", "color" to "red", "extra" to listOf("er", " Moss")))
        assertEquals(nested.plain, "Deeper Moss")
        assertEquals(nested.legacy, flat.legacy)
    }

    @Test
    fun `convert to json 3`() {
        val text = ChatComponent.of("dummy§knext")
        assertEquals(text.toJson(), listOf(mapOf("text" to "dummy"), mapOf("text" to "next", "obfuscated" to true)))
    }

    @Test
    fun `convert to json 4`() {
        val text = ChatComponent.of("dummy§anext")
        assertEquals(text.toJson(), listOf(mapOf("text" to "dummy"), mapOf("text" to "next", "color" to "green")))
    }

    @Test
    fun `convert to nbt 1`() {
        val text = ChatComponent.of("dummy§anext")
        assertEquals(text.toNbt(), listOf(mapOf("text" to "dummy"), mapOf("text" to "next", "color" to "green")))
    }

    @Test
    fun `convert to nbt 2`() {
        val text = ChatComponent.of("dummy§knext")
        assertEquals(text.toNbt(), listOf(mapOf("text" to "dummy"), mapOf("text" to "next", "obfuscated" to 1.toByte())))
    }

    @Test
    fun `click and hover events are written back`() {
        for (click in listOf(
            mapOf("action" to "run_command", "command" to "/say hi"),
            mapOf("action" to "suggest_command", "command" to "/help"),
            mapOf("action" to "open_url", "url" to "https://example.org"),
            mapOf("action" to "open_url", "url" to "HTTPS://a.test:port/"),
            mapOf("action" to "copy_to_clipboard", "value" to "abc"),
            mapOf("action" to "change_page", "page" to 3),
            mapOf("action" to "custom", "id" to "minecraft:test", "payload" to "p"),
        )) {
            val data = mapOf("text" to "x", "click_event" to click)
            assertEquals(data, ChatComponent.of(data).toNbt())
        }
        val text = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_text", "value" to mapOf("text" to "y")))
        assertEquals(text, ChatComponent.of(text).toNbt())
        val item = mapOf("text" to "x", "hover_event" to mapOf("action" to "show_item", "id" to "minecraft:stone"))
        assertEquals(item, ChatComponent.of(item).toNbt())
    }

    @Test
    fun `show entity uuid is an int array in nbt`() {
        val uuid = "00000001-0000-0002-0000-000300000004".toUUID()
        val nbt = TextComponent("x").hoverEvent(EntityHoverEvent(uuid, minecraft("pig"), TextComponent("n"))).toNbt()
        val hover = nbt.unsafeCast<Map<String, Any>>()["hover_event"].unsafeCast<Map<String, Any>>()
        Assertions.assertArrayEquals(intArrayOf(1, 2, 3, 4), hover["uuid"] as IntArray)
        assertEquals("minecraft:pig", hover["id"])
        assertEquals(mapOf("text" to "n"), hover["name"])
    }

    @Test
    fun `open file has no data form`() {
        assertEquals(mapOf("text" to "x"), TextComponent("x").clickEvent(OpenFileClickEvent("p")).toNbt())
    }


    @Test
    fun hypixelMotd() {                                                                     // ↓ Note that extra paragraph
        val string = "                §aHypixel Network §c[1.8-1.19]\n   §c§lLUNAR MAPS §7§l§ §6§lCOSMETICS §7| §d§lSKYBLOCK 0.17.3"
        val component = ChatComponent.of(string)

        val expected = BaseComponent(
            "                ",
            coded("Hypixel Network ", ChatColors.GREEN),
            coded("[1.8-1.19]\n   ", ChatColors.RED),
            coded("LUNAR MAPS ", ChatColors.RED).bold(),
            coded("COSMETICS ", ChatColors.GOLD).bold(),
            coded("| ", ChatColors.GRAY),
            coded("SKYBLOCK 0.17.3", ChatColors.LIGHT_PURPLE).bold(),
        )


        assertEquals("                Hypixel Network [1.8-1.19]\n   LUNAR MAPS COSMETICS | SKYBLOCK 0.17.3", component.message)
        assertEquals(expected, component)
    }

    @Test
    fun levelingReward() {
        val string = """{"text":"§eClick here to view it!","strikethrough":false,"clickEvent":{"action":"run_command","value":"/rewards"},"hoverEvent":{"action":"show_text","value":{"text":"Click to open the §3Hypixel Leveling §emenu","color":"yellow","strikethrough":false}}}"""
        val component = ChatComponent.of(string)

        val expected = coded("Click here to view it!", ChatColors.YELLOW)
            .clickEvent(SendMessageClickEvent("/rewards"))
            .hoverEvent(
                TextHoverEvent(BaseComponent(
                    TextComponent("Click to open the ").color(ChatColors.YELLOW).apply { cleared = FormattingCodes.STRIKETHROUGH.flag },
                    coded("Hypixel Leveling ", ChatColors.DARK_AQUA),
                    coded("menu", ChatColors.YELLOW),
                )))


        assertEquals(expected, component)
    }

    @Test
    fun `run_command click event command field`() {
        val component = ChatComponent.of("""{"text":"a","click_event":{"action":"run_command","command":"/say hi"}}""")
        assertEquals(TextComponent("a").clickEvent(SendMessageClickEvent("/say hi")), component)
    }

    @Test
    fun `JSON not escaped new line`() {
        val text = ChatComponent.of("""{"text":"Unsupported protocol version 762.""" + "\n" + """Try connecting with Minecraft 1.8.x-1.12.x"}""")
        val expected = TextComponent("Unsupported protocol version 762.\nTry connecting with Minecraft 1.8.x-1.12.x")
        assertEquals(text, expected)
    }

    @Test
    fun `Nested translations`() {
        val language = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf(
            "gameMode.changed" to "Dein Spielmodus wurde zu %s geändert",
            "gameMode.creative" to "Kreativmodus",
        ))
        val text = ChatComponent.of("""{"translate":"gameMode.changed","with":[{"translate":"gameMode.creative"}]}""", translator = language)
        val expected = BaseComponent(TextComponent("Dein Spielmodus wurde zu "), TextComponent("Kreativmodus"), TextComponent(" geändert"))
        assertEquals(text, expected)
    }

    @Test
    fun `inserted translations`() {
        val language = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf(
            "death.attack.generic" to "%1\$s starb",
        ))
        val text = ChatComponent.of("""{"translate":"death.attack.generic","with":[{"color":"light_purple","insertion":"Bixilon","clickEvent":{"action":"suggest_command","value":"/tell Bixilon "},"hoverEvent":{"action":"show_entity","contents":{"type":"minecraft:player","id":"1d410d09-750b-3200-993c-47f31b30baf0","name":{"text":"Bixilon"}}},"extra":[{"bold":true,"color":"green","text":"[Admin] "},{"text":"Bixilon"}],"text":""}]}""", translator = language)

        val click = SuggestChatClickEvent("/tell Bixilon ")
        val hover = EntityHoverEvent("1d410d09-750b-3200-993c-47f31b30baf0".toUUID(), minecraft("player"), name = TextComponent("Bixilon"))

        val expected = BaseComponent(
            BaseComponent(
                TextComponent("[Admin] ", insertion = "Bixilon").color(ChatColors.GREEN).bold().clickEvent(click).hoverEvent(hover),
                TextComponent("Bixilon", insertion = "Bixilon").color(ChatColors.LIGHT_PURPLE).clickEvent(click).hoverEvent(hover),
            ), TextComponent(" starb"))
        assertEquals(text, expected)
    }

    @Test
    fun `nested translation with legacy entity event`() {
        val language = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf(
            "chat.type.admin" to "[%s: %s]",
            "commands.kill.successful" to "Killed %s",
        ))
        val text = ChatComponent.of("""{"italic":true,"color":"gray","translate":"chat.type.admin","with":["Bixilon",{"translate":"commands.kill.successful","with":[{"insertion":"0d2dc333-f629-4b59-bdf9-074f58b99c06","hoverEvent":{"action":"show_entity","value":{"text":"{name:\"item.item.slimeball\",id:\"0d2dc333-f629-4b59-bdf9-074f58b99c06\",type:\"minecraft:item\"}"}},"text":"item.item.slimeball"}]}]}""", translator = language)

        val hover = EntityHoverEvent("0d2dc333-f629-4b59-bdf9-074f58b99c06".toUUID(), minecraft("item"), name = TextComponent("item.item.slimeball"))

        val expected = BaseComponent(
            TextComponent("[").color(ChatColors.GRAY).italic(),
            TextComponent("Bixilon").color(ChatColors.GRAY).italic(),
            TextComponent(": ").color(ChatColors.GRAY).italic(),
            BaseComponent(
                TextComponent("Killed ").color(ChatColors.GRAY).italic(),
                TextComponent("item.item.slimeball", insertion = "0d2dc333-f629-4b59-bdf9-074f58b99c06").color(ChatColors.GRAY).italic().hoverEvent(hover),
            ),
            TextComponent("]").color(ChatColors.GRAY).italic(),
        )
        assertEquals(text, expected)
    }

    @Test
    fun `nbt solo text`() {
        val language = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf(
            "chat.type.admin" to "[%s: %s]"
        ))
        val text = ChatComponent.of("""{"with":[{"color":"red","extra":[{"color":"red","text":"[Admins] "},{"":"Bixilon"},{"":""}],"insertion":"Bixilon"," text":""},{"text":"test"}],"color":"gray","italic":1,"translate":"chat.type.admin"}""", translator = language)
        val expected = BaseComponent(
            TextComponent("[").color(ChatColors.GRAY).italic(),
            BaseComponent(
                TextComponent("[Admins] ", insertion = "Bixilon").color(ChatColors.RED).italic(),
                TextComponent("Bixilon", insertion = "Bixilon").color(ChatColors.RED).italic(),
            ),
            TextComponent(": ").color(ChatColors.GRAY).italic(),
            TextComponent("test").color(ChatColors.GRAY).italic(),
            TextComponent("]").color(ChatColors.GRAY).italic(),
        )
        assertEquals(text, expected)
    }

    @Test
    fun `network text component parses json strings`() {
        assertEquals(TextComponent("Kicked"), ChatComponent.of("\"Kicked\"", restricted = true))
        assertEquals(TextComponent("Joined \"server\"\nnow"), ChatComponent.of("\"Joined \\\"server\\\"\\nnow\"", restricted = true))
        assertEquals("Kicked", ChatComponent.json("\"Kicked\""))
        assertEquals(TextComponent("\"a\" b"), ChatComponent.of("\"a\" b"))
        assertEquals(TextComponent("\"a\" b"), ChatComponent.of("\"a\" b", restricted = true))
        assertEquals(null, ChatComponent.json("\"a\" b"))
        val legacy = """"§2Join the Other Server? Find it at §6Port 25566§2!""""
        assertEquals(
            BaseComponent(
                coded("Join the Other Server? Find it at ", ChatColors.DARK_GREEN),
                coded("Port 25566", ChatColors.GOLD),
                coded("!", ChatColors.DARK_GREEN),
            ),
            ChatComponent.of(legacy, restricted = true),
        )
    }

    @Test
    fun `translate with placeholder with translator set`() { // LibreMC
        val string = """{"with":[{"color":"white","text":"<Bixilon> hello"}],"translate":"%s"}"""
        val text = ChatComponent.of(string, translator = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf()))

        val expected = TextComponent("<Bixilon> hello").color(ChatColors.WHITE)

        assertEquals(text, expected)
    }

    @Test
    fun `nbt wrapped mixed arguments`() {
        val language = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf("commands.give.success.single" to "Gave %s %s to %s"))
        val text = ChatComponent.of(mapOf("translate" to "commands.give.success.single", "with" to listOf(mapOf("" to 1), mapOf("text" to "Stone"), mapOf("" to "tarik"))), translator = language)

        Assertions.assertEquals("Gave 1 Stone to tarik", text.message)
    }

    @Test
    fun `unknown translation shows raw key`() {
        val text = ChatComponent.of("""{"translate":"some.unknown.key","with":["a"]}""", translator = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf()))

        Assertions.assertEquals("some.unknown.key", text.message)
    }

    @Test
    fun `missing argument shows raw template`() {
        val language = LanguageFile("en_US", Namespaces.MINECRAFT, mutableMapOf("chat.type.text" to "<%s> %s"))
        val text = ChatComponent.of("""{"translate":"chat.type.text","with":["Bixilon"]}""", translator = language)

        Assertions.assertEquals("<%s> %s", text.message)
    }

    private fun assertEquals(expected: ChatComponent, actual: ChatComponent) {
        when (expected) {
            is BaseComponent -> {
                if (actual !is BaseComponent) assert("Type mismatch", "BaseComponent", actual::class.java.name)

                if (expected.parts.size != actual.parts.size) assert("Count of parts does not match", expected.parts, actual.parts)

                for (index in expected.parts.indices) {
                    val first = expected.parts[index]
                    val second = actual.parts[index]

                    assertEquals(first, second)
                }
            }

            is TextComponent -> {
                if (actual !is TextComponent) assert("Type mismatch", "TextComponent", actual::class.java.name)
                if (expected.message != actual.message) assert("Message mismatch", expected.message, actual.message)
                if (expected.clickEvent != actual.clickEvent) assert("Click event mismatch: $expected", expected.clickEvent, actual.clickEvent)
                if (expected.hoverEvent != actual.hoverEvent) assert("Click event mismatch: $expected", expected.hoverEvent, actual.hoverEvent)
                if (expected.color != actual.color) assert("Color mismatch", expected.color, actual.color)
                if (expected.font != actual.font) assert("Font mismatch: $expected", expected.font, actual.font)
                if (expected.formatting != actual.formatting) assert("Formatting mismatch: $expected", expected.formatting, actual.formatting)

                assertEquals(expected as Any, actual)
            }

            else -> assertEquals(expected as Any, actual)
        }
    }

    private fun assert(message: String, expected: Any?, actual: Any?): Nothing = throw AssertionFailedError("$message: expected=$expected, actual=$actual", expected, actual)

    @Test
    fun `restricted links need a web scheme`() {
        for (url in listOf("https", "http", "", "file:/etc/hosts", "ftp://a.test")) {
            assertThrows<IllegalArgumentException>(url) { OpenURLClickEvent.build(mapOf("url" to url), restricted = true) }
        }
        assertEquals("HTTPS://a.test/x", OpenURLClickEvent.build(mapOf("url" to "HTTPS://a.test/x"), restricted = true).url)
    }
}
