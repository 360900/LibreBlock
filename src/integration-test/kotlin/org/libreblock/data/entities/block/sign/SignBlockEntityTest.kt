/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.block.sign

import de.bixilon.kutil.reflection.ReflectionUtil.forceSet
import org.libreblock.data.colors.DyeColors
import org.libreblock.data.language.lang.LanguageFile
import org.libreblock.data.language.translate.DynamicTranslator
import org.libreblock.data.registries.identified.Namespaces
import org.libreblock.data.text.ChatComponent
import org.libreblock.data.text.TextComponent
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.protocol.network.network.client.test.TestNetwork
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.protocol.versions.Versions
import org.libreblock.test.IT
import org.libreblock.test.ITUtil.allocate
import org.testng.Assert.*
import org.testng.annotations.Test

@Test(groups = ["block_entity"])
class SignBlockEntityTest {

    private fun create(version: String = "1.20.4"): SignBlockEntity {
        val session = PlaySession::class.java.allocate()
        session::version.forceSet(Versions[version]!!)
        session::language.forceSet(LanguageFile("", Namespaces.MINECRAFT, mutableMapOf()))
        session::languageView.forceSet(DynamicTranslator { session.language })
        session::connection.forceSet(TestNetwork(session))
        return SignBlockEntity(session, BlockPosition.EMPTY, IT.BLOCK_1)
    }

    fun `nbt 1_20_2`() {
        val nbt = mapOf(
            "is_waxed" to 1.toByte(),
            "front_text" to mapOf(
                "has_glowing_text" to 1.toByte(),
                "color" to "red",
                "messages" to listOf(
                    """{"text":"This is the front"}""",
                    """{"text":"text"}""",
                    """{"text":"of"}""",
                    """{"text":"this sign."}""",
                )
            ),
            "back_text" to mapOf(
                "has_glowing_text" to 0.toByte(),
                "color" to "blue",
                "messages" to listOf(
                    """{"text":"This is the back"}""",
                    """{"text":"text"}""",
                    """{"text":"of"}""",
                    """{"text":"this sign."}""",
                )
            ),
        )
        val entity = create()
        entity.updateNBT(nbt)

        assertTrue(entity.waxed)
        assertTrue(entity.front.glowing)
        assertEquals(entity.front.color, ChatColors.RED)
        assertEquals(entity.front.text, arrayOf(ChatComponent.of("This is the front"), ChatComponent.of("text"), ChatComponent.of("of"), ChatComponent.of("this sign.")))


        assertFalse(entity.back.glowing)
        assertEquals(entity.back.color, ChatColors.BLUE)
        assertEquals(entity.back.text, arrayOf(ChatComponent.of("This is the back"), ChatComponent.of("text"), ChatComponent.of("of"), ChatComponent.of("this sign.")))
    }

    fun `nbt 1_20_4`() {
        val nbt = mapOf(
            "is_waxed" to 1.toByte(),
            "front_text" to mapOf(
                "has_glowing_text" to 1.toByte(),
                "color" to "red",
                "messages" to listOf(
                    "\"Very long line\"",
                    "\"\"",
                    "\"\"",
                    "\"\"",
                )
            ),
        )
        val entity = create()
        entity.updateNBT(nbt)

        assertTrue(entity.waxed)
        assertTrue(entity.front.glowing)
        assertEquals(entity.front.color, ChatColors.RED)
        assertEquals(entity.front.text, arrayOf(TextComponent("Very long line"), ChatComponent.of(""), ChatComponent.of(""), ChatComponent.of("")))
    }

    fun `nbt 1_12_2`() {
        val nbt = mapOf(
            "Text1" to """{"text":"This is the front"}""",
            "Text2" to """{"text":"text"}""",
            "Text3" to """{"text":"of"}""",
            "Text4" to """{"text":"this sign."}""",
        )
        val entity = create()
        entity.updateNBT(nbt)

        assertEquals(entity.front.text, arrayOf(ChatComponent.of("This is the front"), ChatComponent.of("text"), ChatComponent.of("of"), ChatComponent.of("this sign.")))
    }

    /** A translatable line follows the active language after it changes */
    fun `translatable line follows language changes`() {
        val entity = create()
        entity.session::language.forceSet(LanguageFile("first", Namespaces.MINECRAFT, mutableMapOf("sign.line" to "First")))
        entity.updateNBT(mapOf("front_text" to mapOf("messages" to listOf("""{"translate":"sign.line"}""", "\"\"", "\"\"", "\"\""))))
        assertEquals(entity.front.text[0].message, "First")
        entity.session::language.forceSet(LanguageFile("second", Namespaces.MINECRAFT, mutableMapOf("sign.line" to "Second")))
        assertEquals(entity.front.text[0].message, "Second")
    }

    fun `string lines are literal text`() {
        val entity = create("26.4")
        entity.updateNBT(mapOf("front_text" to mapOf("messages" to listOf("\"q\"", """{"text":"x"}""", "", ""))))
        assertEquals(entity.front.text[0].message, "\"q\"")
        assertEquals(entity.front.text[1].message, """{"text":"x"}""")
    }

    fun `a side without front text still loads its back text`() {
        val entity = create("26.4")
        entity.updateNBT(mapOf("back_text" to mapOf("messages" to listOf("a", "b", "c", "d"), "color" to "red", "has_glowing_text" to 1.toByte())))
        assertEquals(entity.back.text.map { it.message }, listOf("a", "b", "c", "d"))
        assertTrue(entity.back.glowing)
        assertEquals(entity.back.color, ChatColors.RED)
        assertEquals(entity.front.text.map { it.message }, listOf("", "", "", ""))
        assertFalse(entity.front.glowing)
    }

    fun `filtered messages need exactly four lines`() {
        val entity = create("26.4")
        for (filtered in listOf(listOf("B", "B"), listOf("B", "B", "B", "B", "B"))) {
            entity.updateNBT(mapOf("front_text" to mapOf("messages" to listOf("A", "A", "A", "A"), "filtered_messages" to filtered)))
            assertEquals(entity.front.filtered.map { it.message }, listOf("A", "A", "A", "A"))
        }
    }

    /** A side is one value, no line is repaired or padded. */
    fun `a side that does not decode is empty, black and not glowing`() {
        val lines = listOf("a", mapOf("text" to "b"), "c", "d")
        val invalid = mapOf("text" to "x", "color" to "not a color")
        val style = mapOf("color" to "red", "has_glowing_text" to 1.toByte())
        val entity = create("26.4")
        for (messages in listOf(null, "a", lines.take(3), lines + "e", lines.take(3) + 5, listOf(invalid) + lines.drop(1))) {
            entity.updateNBT(mapOf("front_text" to style + ("messages" to lines), "back_text" to style + ("messages" to lines)))
            assertEquals(entity.front.text.map { it.message }, listOf("a", "b", "c", "d"))
            entity.updateNBT(mapOf("front_text" to style + listOfNotNull(messages?.let { "messages" to it }), "back_text" to style + ("messages" to lines)))
            assertEquals(entity.front.text.map { it.message }, listOf("", "", "", ""), "$messages")
            assertEquals(entity.front.filtered.map { it.message }, listOf("", "", "", ""), "$messages")
            assertEquals(entity.front.dye, DyeColors.BLACK)
            assertFalse(entity.front.glowing)
            assertTrue(entity.back.glowing)
        }
        entity.updateNBT(mapOf("front_text" to mapOf("messages" to lines, "filtered_messages" to listOf("e", "f", "g", invalid))))
        assertEquals(entity.front.filtered.map { it.message }, listOf("a", "b", "c", "d"))
    }

    /** The translation leaves out the lines that a server before 1.20 never set. */
    fun `missing lines of an older server's sign are empty`() {
        val entity = create("26.4")
        val network = entity.session.connection as TestNetwork
        val nbt = mapOf("front_text" to mapOf("messages" to listOf(mapOf("text" to "Click"), "two"), "color" to "red"))
        for ((protocol, lines) in listOf(404 to listOf("Click", "two", "", ""), 762 to listOf("Click", "two", "", ""), 763 to listOf("", "", "", ""))) {
            network.serverProtocol = protocol
            entity.updateNBT(nbt)
            assertEquals(entity.front.text.map { it.message }, lines, "$protocol")
        }
    }

    fun `waxed and op features are any numeric tag read as a byte`() {
        val entity = create("26.4")
        for ((value, expected) in listOf(2.toByte() to true, (-1).toByte() to true, 256 to false, 0.5 to false, -0.5 to true, 256.0 to true, Double.NaN to false, "true" to false, "x" to false)) {
            entity.updateNBT(mapOf("is_waxed" to value, "allow_op_features" to value))
            assertEquals(entity.waxed, expected, "$value")
            assertEquals(entity.allowOpFeatures, expected, "$value")
        }
    }
}
