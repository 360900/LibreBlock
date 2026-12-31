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

package org.libreblock.commands.arguments

import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SnbtAndNbtPathTest {

    private fun parse(input: String): Any = SnbtGrammar.parseValue(BrigadierReader(input))
    private fun fail(input: String): CommandSyntaxError = assertThrows { parse(input) }

    @Test
    fun `snbt integer and shadowing vectors`() {
        assertEquals(255, parse("0xFF"))
        assertEquals(-1, parse("0xFFFFFFFF"))
        assertEquals((-1).toByte(), parse("0xFFub"))

        assertEquals("snbt.parser.number_parse_failure", fail("0xFFsb").key)
        assertEquals(4091, parse("0xFFb"))
        assertEquals(5, parse("0b101"))
        assertEquals(0.toByte(), parse("0b"))
        assertEquals("snbt.parser.expected_hex_numeral", fail("0x").key)

        fail("-0x1").let {
            assertEquals("argument.literal.incorrect", it.key)
            assertEquals(listOf("u|U"), it.args)
            assertEquals(4, it.position)
        }
        fail("-0x1ub").let {
            assertEquals("snbt.parser.expected_non_negative_number", it.key)
            assertEquals(6, it.position)
        }
        fail("-1ub").let {
            assertEquals("snbt.parser.expected_non_negative_number", it.key)
            assertEquals(4, it.position)
        }

        fail("01").let {
            assertEquals("argument.literal.incorrect", it.key)
            assertEquals(listOf("."), it.args)
            assertEquals(2, it.position)
        }
        fail("[I;01]").let {
            assertEquals("snbt.parser.leading_zero_not_allowed", it.key)
            assertEquals(5, it.position)
        }

        assertEquals(1000, parse("1_000"))

        fail("1_").let {
            assertEquals("argument.literal.incorrect", it.key)
            assertEquals(listOf("("), it.args)
            assertEquals(2, it.position)
        }
        fail("1_()").let {
            assertEquals("snbt.parser.invalid_unquoted_start", it.key)
            assertEquals(4, it.position)
        }
        fail("[I;1_]").let {
            assertEquals("argument.literal.incorrect", it.key)
            assertEquals(listOf("+"), it.args)
            assertEquals(3, it.position)
        }
        fail("[I;0x1_]").let {
            assertEquals("snbt.parser.underscore_not_allowed", it.key)
            assertEquals(5, it.position)
        }
        fail("0x _1").let {
            assertEquals("snbt.parser.underscore_not_allowed", it.key)
            assertEquals(3, it.position)
        }
        for (input in listOf("0xzz", "0x_1")) fail(input).let {
            assertEquals("argument.literal.incorrect", it.key, input)
            assertEquals(listOf("("), it.args, input)
            assertEquals(4, it.position, input)
        }
        for (input in listOf("0b_1", "0b1_")) {
            val reader = BrigadierReader(input)
            assertEquals(0.toByte(), SnbtGrammar.parseValue(reader), input)
            assertEquals(2, reader.cursor, input)
        }
        for (input in listOf("[0b_1]", "[I;0b_1]")) assertEquals("snbt.parser.underscore_not_allowed", fail(input).key, input)
        assertEquals("snbt.parser.expected_binary_numeral", fail("[0bq]").key)

        assertEquals("snbt.parser.number_parse_failure", fail("300b").key)
        assertEquals((-1).toShort(), parse("65535us"))
        assertEquals(-5, parse("- 5"))
    }

    @Test
    fun `snbt at the end of the input expects an unquoted string or the closing bracket`() {
        fun suggest(input: String) = SnbtGrammar.suggest(SuggestionCollector(input, 0)).items.map { it.text }
        for ((input, position) in listOf("" to 0, "{" to 1, "{a:" to 3, "{a:{" to 4, "[" to 1)) {
            fail(input).let {
                assertEquals(position, it.position, input)
                assertEquals(if (input == "" || input == "{a:") "snbt.parser.expected_unquoted_string" else "argument.literal.incorrect", it.key, input)
            }
        }
        for (input in listOf("", "{a:")) assertEquals(emptyList(), suggest(input), input)
        assertEquals(listOf("]"), suggest("[1b,"))
        for (input in listOf("-", "0x")) assertTrue(suggest(input).containsAll(listOf("(", "false", "true", "bool", "uuid")), input)
        assertTrue(suggest("0").containsAll(listOf("x", "X")))
        assertEquals(listOf("\"", "'", "}"), suggest("{"))
        assertEquals(listOf("\"", "'", "}"), suggest("{a:1,").sorted())
        assertEquals(listOf(",", "}"), suggest("{text:\"hi\""))
        assertEquals(listOf(",", "]"), suggest("[\"a\""))
        assertEquals(listOf(",", "]"), suggest("[B;1b"))
        assertTrue(suggest("bool(1").containsAll(listOf(",", ")")))
        for (input in listOf("[B;", "[I;", "[L;", "[I; ", "[I;1,")) assertEquals(listOf("+", "-", "0", "]"), suggest(input), input)
        for (input in listOf("bool(", "uuid(", "bool( ", "bool(true,")) assertEquals(listOf(")"), suggest(input), input)
        assertEquals(listOf("B", "I", "L", "]"), suggest("["))
        for (input in listOf("t", "true")) assertEquals(listOf("("), suggest(input), input)
        assertEquals(setOf("d", "D", "e", "E", "f", "F"), suggest("1.5").toSet())
        assertTrue(suggest("1").containsAll(listOf(".", "b", "B", "u", "U")))
        for (input in listOf("\"a", "'a", "\"")) assertEquals(setOf("\"", "'", "\\"), suggest(input).toSet(), input)
        assertEquals(emptyList(), suggest("\"a\""))
        assertEquals(emptyList(), suggest("{a:1}"))
    }

    @Test
    fun `snbt float, builtins, strings, compounds, lists and arrays vectors`() {
        assertEquals(1.0, parse("1."))
        assertEquals(0.5f, parse(".5f"))
        assertEquals(1000.0, parse("1e3"))
        assertEquals(1.0, parse("1d"))

        val rInf = BrigadierReader("1e999")
        assertEquals(1, SnbtGrammar.parseValue(rInf))
        assertEquals("e999", rInf.remaining)

        fail(".5e999").let {
            assertEquals("argument.literal.incorrect", it.key)
            assertEquals(listOf("f|F"), it.args)
            assertEquals(6, it.position)
        }
        fail("[1e999]").let {
            assertEquals("argument.literal.incorrect", it.key)
            assertEquals(listOf("f|F"), it.args)
            assertEquals(6, it.position)
        }
        fail(".5e999d").let {
            assertEquals("snbt.parser.infinity_not_allowed", it.key)
            assertEquals(7, it.position)
        }
        for (input in listOf("2147483648e999d", "2147483648e999d x")) fail(input).let {
            assertEquals("snbt.parser.infinity_not_allowed", it.key)
            assertEquals(15, it.position)
        }
        fail("[1e999d]").let {
            assertEquals("snbt.parser.infinity_not_allowed", it.key)
            assertEquals(7, it.position)
        }

        assertEquals(1.toByte(), parse("TRUE"))
        assertEquals(1.toByte(), parse("bool(2)"))
        assertEquals("snbt.parser.expected_number_or_boolean", fail("bool(\"x\")").key)
        fail("foo(1)").let {
            assertEquals("snbt.parser.no_such_operation", it.key)
            assertEquals(listOf("foo/1"), it.args)
        }
        assertContentEquals(intArrayOf(0, 0, 0, 1), parse("uuid(\"0-0-0-0-1\")") as IntArray)

        assertEquals("aA", parse("\"a\\x41\""))
        fail("\"\\x4\"").let {
            assertEquals("snbt.parser.expected_hex_escape", it.key)
            assertEquals(listOf("2"), it.args)
        }
        for ((escape, expected) in listOf("00110000" to "U+00110000", "80000000" to "U+80000000", "FFFFFFFF" to "U+FFFFFFFF")) {
            fail("\"\\U$escape\"").let {
                assertEquals("snbt.parser.invalid_codepoint", it.key)
                assertEquals(listOf(expected), it.args)
            }
        }
        assertEquals("a", parse("\"\\N{LATIN SMALL LETTER A}\""))
        assertEquals("say \"hi\"", parse("'say \"hi\"'"))

        assertEquals(mapOf("a" to 2), parse("{a:1,a:2,}"))
        fail("{\"\":1}").let {
            assertEquals("argument.literal.incorrect", it.key)
            assertEquals(listOf("."), it.args)
            assertEquals(5, it.position)
        }
        fail("{\"\":\"a\"}").let {
            assertEquals("snbt.parser.empty_key", it.key)
            assertEquals(7, it.position)
        }
        fail("{\"\":1b}").let {
            assertEquals("snbt.parser.empty_key", it.key)
            assertEquals(6, it.position)
        }

        assertContentEquals(byteArrayOf(1, 2), parse("[B;1,2b]") as ByteArray)
        assertEquals("snbt.parser.invalid_array_element_type", fail("[B;1s]").key)
        assertContentEquals(byteArrayOf(-1), parse("[B;0xFF]") as ByteArray)
        assertContentEquals(longArrayOf(1L, 2L, 3L), parse("[L;1,2b,3i]") as LongArray)
        assertEquals(listOf(1, "a", emptyMap<String, Any>()), parse("[1,\"a\",{}]"))

        // Edge case: "1.5b" parses 1.5 and leaves "b" unread
        val rFloatInt = BrigadierReader("1.5b")
        assertEquals(1.5, SnbtGrammar.parseValue(rFloatInt))
        assertEquals("b", rFloatInt.remaining)
    }

    @Test
    fun `nbt compound and nbt path vectors`() {
        val notCompound = assertThrows<CommandSyntaxError> {
            NbtCompoundTagArgumentType.parse(BrigadierReader("[1]"), CommandParseContext.restricted())
        }
        assertEquals("argument.nbt.expected.compound", notCompound.key)
        assertEquals(3, notCompound.position)

        assertEquals(
            listOf(
                NbtPathNode.CompoundChild("a"),
                NbtPathNode.CompoundChild("b"),
                NbtPathNode.IndexedElement(0),
                NbtPathNode.CompoundChild("c"),
            ),
            NbtPathParser.parse(BrigadierReader("a.b[0].c")),
        )
        assertEquals(
            listOf(NbtPathNode.CompoundChild("a"), NbtPathNode.AllElements),
            NbtPathParser.parse(BrigadierReader("a[]")),
        )
        assertEquals(
            listOf(NbtPathNode.MatchRootObject(mapOf("x" to 1)), NbtPathNode.CompoundChild("a")),
            NbtPathParser.parse(BrigadierReader("{x:1}.a")),
        )

        val e1 = assertThrows<CommandSyntaxError> { NbtPathParser.parse(BrigadierReader("a.{x:1}")) }
        assertEquals("arguments.nbtpath.node.invalid", e1.key)
        assertEquals(2, e1.position)

        val e2 = assertThrows<CommandSyntaxError> { NbtPathParser.parse(BrigadierReader("a..b")) }
        assertEquals("arguments.nbtpath.node.invalid", e2.key)
        assertEquals(2, e2.position)

        assertEquals(listOf(NbtPathNode.CompoundChild("a")), NbtPathParser.parse(BrigadierReader("a.")))

        // Edge case: "foo[" at end of input throws runtime error, not syntax error
        assertThrows<IndexOutOfBoundsException> { NbtPathParser.parse(BrigadierReader("foo[")) }

        // Component and style SNBT parsing
        assertEquals(mapOf("text" to "hi"), ComponentArgumentType.parse(BrigadierReader("{text:'hi'}"), CommandParseContext.restricted()))
        assertEquals(mapOf("bold" to 1.toByte()), StyleArgumentType.parse(BrigadierReader("{bold:true}"), CommandParseContext.restricted()))
        val badStyle = assertThrows<CommandSyntaxError> {
            StyleArgumentType.parse(BrigadierReader("123"), CommandParseContext.restricted())
        }
        assertEquals("argument.style.invalid", badStyle.key)
        assertEquals(0, badStyle.position)
    }

    @Test
    fun `component and style values decode with the text component codec`() {
        val c = CommandParseContext.restricted()
        val invalidComponents = listOf(
            "{foo:1}",
            "[]",
            "1",
            "{text:1}",
            "{text:'a',color:'nope'}",
            "{text:'a',extra:[]}",
            "{translate:'x',with:[{}]}",
            "{nbt:'a',interpret:true,plain:true,entity:'@s'}",
            "{nbt:'a'}",
            "{text:'a',bold:'yes'}",
            "{selector:'@p extra'}",
            "{nbt:'a..b',storage:'x:y'}",
            "{nbt:'a.b',source:'entity',entity:'@p extra'}",
        ) + listOf(
            """{action:show_item,id:nope}""",
            """{action:show_entity,id:nope,uuid:[I;0,0,0,1]}""",
            """{action:show_item,id:stone,components:{nope:{}}}""",
            """{action:show_item,id:stone,components:{"!nope":{}}}""",
            """{action:show_item,id:stone,components:{creative_slot_lock:{}}}""",
            """{action:show_item,id:air}""",
            """{action:show_item,id:stone,count:100}""",
        ).map { "{text:'a',hover_event:$it}" }
        for (text in invalidComponents) {
            val error = assertThrows<CommandSyntaxError>(text) { ComponentArgumentType.parse(BrigadierReader(text), c) }
            assertEquals("argument.component.invalid", error.key, text)
            assertEquals(0, error.position, text)
        }
        val validComponents = listOf(
            "'a'",
            "['a',{text:'b'}]",
            "{translate:'x',with:[1,true,'s',{keybind:'k'}]}",
            "{score:{name:'@s',objective:'o'}}",
            "{nbt:'a',storage:'x:y'}",
            "{sprite:'item/apple'}",
            "{text:'a',color:'#+FF0000',bold:1b}",
            "{type:'text',text:'a',translate:5}",
            "{selector:'@e[tag=boss]'}",
            "{nbt:'a.b',entity:'@n',storage:'x:y'}",
            "{nbt:'a.b',entity:'@p extra',storage:'x:y'}",
        )
        for (text in validComponents) {
            ComponentArgumentType.parse(BrigadierReader(text), c)
        }
        assertEquals("argument.style.invalid", assertThrows<CommandSyntaxError> { StyleArgumentType.parse(BrigadierReader("{color:'#-1'}"), c) }.key)
        assertEquals(mapOf("color" to "#-0"), StyleArgumentType.parse(BrigadierReader("{color:'#-0'}"), c))
    }
}
