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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class CommandSuggestionVectorsTest {
    private val components = listOf("custom_name", "damage", "damage_resistant", "damage_type", "lore", "max_damage", "max_stack_size").map { minecraft(it) }
    private val predicates = listOf("damage", "enchantments").map { minecraft(it) }
    private val axis = mapOf("axis" to listOf("x", "y", "z"))
    private val blocks = mapOf(
        "stone" to emptyMap(),
        "oak_log" to axis,
        "birch_log" to axis,
        "chest" to mapOf("facing" to listOf("north", "south", "west", "east"), "type" to listOf("single", "left", "right"), "waterlogged" to listOf("true", "false")),
        "redstone_wire" to mapOf("east" to listOf("up", "side", "none"), "power" to (0..15).map { it.toString() }),
    ).mapKeys { minecraft(it.key) }

    private val registries = object : CommandRegistryView {
        override fun hasLookupRegistry(registry: ResourceLocation) = true
        override fun elementIds(registry: ResourceLocation): Collection<ResourceLocation> = when (registry) {
            CommandRegistryView.BLOCK_REGISTRY -> blocks.keys
            CommandRegistryView.ITEM_REGISTRY -> listOf(minecraft("stone"), minecraft("chest"))
            CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY -> components + CommandRegistryView.TRANSIENT_COMPONENTS.map { ResourceLocation.of(it) }
            CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY -> predicates
            else -> emptyList()
        }

        override fun tagIds(registry: ResourceLocation): Collection<ResourceLocation> = listOf(minecraft("logs"), minecraft("mixed"))
        override fun blockProperties(blockId: ResourceLocation) = blocks[blockId]
        override fun blockHasBlockEntity(blockId: ResourceLocation) = blockId == minecraft("chest")
        override fun blockTagBlocks(tagId: ResourceLocation): Collection<ResourceLocation>? = when (tagId) {
            minecraft("logs") -> listOf(minecraft("oak_log"), minecraft("birch_log"))
            minecraft("mixed") -> listOf(minecraft("oak_log"), minecraft("chest"))
            else -> null
        }
    }
    private val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = registries)

    private fun check(type: CommandArgumentType<*>, text: String, start: Int, vararg expected: String) {
        val result = type.listSuggestions(context, SuggestionCollector(text, 0)) as SuggestionResult.Local
        assertEquals(expected.toSet(), result.items.map { it.text }.toSet(), text)
        if (expected.isNotEmpty()) assertEquals(start, result.start, text)
        for (item in result.items) assertEquals(start to text.length, item.start to item.end, text)
    }

    private fun snbt(text: String, start: Int, vararg expected: String) = check(NbtTagArgumentType, text, start, *expected)
    private fun state(text: String, start: Int, vararg expected: String) = check(BlockArgumentType(allowTags = false), text, start, *expected)
    private fun predicate(text: String, start: Int, vararg expected: String) = check(BlockArgumentType(allowTags = true), text, start, *expected)
    private fun stack(text: String, start: Int, vararg expected: String) = check(ItemStackArgumentType, text, start, *expected)
    private fun items(text: String, start: Int, vararg expected: String) = check(ItemPredicateArgumentType, text, start, *expected)

    @Test
    fun `values and words`() {
        snbt("", 0)
        snbt("t", 1, "(")
        snbt("tr", 2, "(")
        snbt("true", 4, "(")
        snbt("true ", 5, "(")
        snbt("1_", 2, "(", *LITERALS)
        snbt("1abc", 1)
        snbt("-", 1, "(", ".", "0", *LITERALS)
        snbt("01", 2, "(", ".", *FLOAT_LETTERS, *LITERALS)
        snbt("bool(", 5, ")")
        snbt("bool(1,", 7, ")")
        snbt("bool(1", 6, ",", ")", *NUMBER)
        snbt("bool(1)", 7)
    }

    @Test
    fun `numbers offer what can continue them`() {
        snbt("1", 1, *NUMBER)
        snbt("0", 1, "x", "X", *NUMBER)
        snbt("99999999999", 11, *NUMBER)
        snbt("1b", 2)
        snbt("300b", 4)
        snbt("1s", 2, *TYPES)
        snbt("1u", 2, *TYPES)
        snbt("1S", 2, *TYPES)
        snbt("1sb", 3)
        snbt("1i", 2)
        snbt("1f", 2)
        snbt("1.", 2, *FLOAT_LETTERS)
        snbt("1e", 2, "+", "-")
        snbt("0x1", 3, *TYPES, "u", "U")
        snbt("0b1", 3, *TYPES, "u", "U")
        snbt("0x1b", 4, *TYPES, "u", "U")
    }

    @Test
    fun `compounds, lists and arrays`() {
        snbt("{", 1, "\"", "'", "}")
        snbt("{a", 2, ":")
        snbt("{a:", 3)
        snbt("{a:1", 4, ",", "}", *NUMBER)
        snbt("{a:1b", 5, ",", "}")
        snbt("{a:1s", 5, ",", "}", *TYPES)
        snbt("{a:1u", 5, *TYPES)
        snbt("{a:01", 5, "(", ".", *FLOAT_LETTERS, *LITERALS)
        snbt("{a:300b", 7)
        snbt("{a:true", 7, "(", ",", "}")
        snbt("{a:1,", 5, "\"", "'", "}")
        snbt("{a:1}", 5)
        snbt("[", 1, "B", "I", "L", "]")
        snbt("[1,", 3, "]")
        snbt("[B", 2, ";", "(", ",", "]")
        snbt("[B;", 3, "+", "-", "0", "]")
        snbt("[I;", 3, "+", "-", "0", "]")
        snbt("[B;-", 4, "0")
        snbt("[B;1", 4, ",", "]", "u", "U", *TYPES)
        snbt("[B;0", 4, ",", "]", "u", "U", "x", "X", *TYPES)
        snbt("[B;1b", 5, ",", "]")
        snbt("[B;1s", 5, ",", "]", *TYPES)
        snbt("[B;300b", 7, ",", "]")
        snbt("[B;1,", 5, "+", "-", "0", "]")
    }

    @Test
    fun `quoted strings`() {
        snbt("\"", 1, "\"", "'", "\\")
        snbt("\"x", 2, "\"", "'", "\\")
        snbt("\"\\", 2, "b", "s", "t", "n", "f", "r", "x", "u", "U", "N", "\\", "'", "\"")
        snbt("\"\\N", 3, "{")
        snbt("\"\\N{", 4)
        snbt("\"\\N{SPACE", 9, "}")
        snbt("\"\\x4", 4)
        snbt("\"x\"", 3)
    }

    @Test
    fun `block states`() {
        state("oak", 0, "minecraft:oak_log")
        state("stone", 5)
        state("oak_log", 7, "[")
        state("chest", 5, "[", "{")
        state("oak_log[", 8, "]", "axis=")
        state("oak_log[ ", 9, "]", "axis=")
        state("oak_log[a", 8, "axis=")
        state("oak_log[axis", 12, "=")
        state("oak_log[axis=", 13, "x", "y", "z")
        state("oak_log[axis=q", 13, "x", "y", "z")
        state("oak_log[axis=z", 14, "]")
        state("redstone_wire[power=1", 21, "]", ",")
        state("chest[facing=north,", 19, "type=", "waterlogged=")
        state("chest[facing=north,facing", 19)
        state("chest[facing=north]", 19, "{")
        state("chest[facing=north]{", 20)
        state("oak_log[axis=x q", 16)
    }

    @Test
    fun `block predicates with a tag`() {
        predicate("#lo", 0, "#minecraft:logs")
        predicate("#logs", 5, "[")
        predicate("#mixed", 6, "[", "{")
        predicate("#mixed[", 7, "]", "axis=", "facing=", "type=", "waterlogged=")
        predicate("#logs[axis", 6, "axis=")
        predicate("#logs[axis=", 11, "x", "y", "z", "]")
        // the collector leaves out the value that is typed already
        predicate("#logs[axis=x", 11, "y", "z", "]")
        predicate("#logs[axis=x ", 11, "x", "y", "z", "]")
        predicate("#logs[axis=x q", 13, "x", "y", "z", "]")
        predicate("#mixed[axis=x", 12, "y", "z", "]", ",")
        predicate("#mixed[axis=x,", 14, "facing=", "type=", "waterlogged=")
    }

    @Test
    fun `item stacks`() {
        val added = components.map { "$it=" }.toTypedArray()
        val removed = components.map { "$it" }.toTypedArray()
        stack("ston", 0, "minecraft:stone")
        stack("stone", 5, "[")
        stack("stone[", 6, "!", *added)
        stack("stone[ ", 7, "!", *added)
        stack("stone[damage=1, ", 16, "!", *added)
        stack("stone[damage ", 13, "=")
        stack("stone[dam", 6, "!", "minecraft:damage=", "minecraft:max_damage=", "minecraft:damage_type=", "minecraft:damage_resistant=")
        stack("stone[damage", 12, "=")
        stack("stone[damage=", 13)
        stack("stone[damage=1", 14, ",", "]")
        stack("stone[damage=1 ", 15, ",", "]")
        stack("stone[damage=1,", 15, "!", *added)
        stack("stone[max_stack_size=100", 24)
        stack("stone[damage=1,damage", 21, "!", *added)
        stack("stone[!damage,damage", 20, "!", *added)
        stack("stone[damage=1,!damage", 22, *removed)
        stack("stone[!", 7, *removed)
        stack("stone[!damage", 13, ",", "]")
        stack("stone[damage=1]", 15)
    }

    @Test
    fun `item predicates`() {
        items("", 0, "minecraft:stone", "minecraft:chest", "#", "*")
        items("#", 1, "minecraft:logs", "minecraft:mixed")
        items(" ", 1, "minecraft:stone", "minecraft:chest", "#", "*")
        items("# ", 2, "minecraft:logs", "minecraft:mixed")
        items("# lo", 2, "minecraft:logs")
        items("# logs", 6, "[")
        items("*", 1, "[")
        items("stone", 5, "[")
        items("#logs", 5, "[")
        val names = (components + predicates + minecraft("count")).map { it.toString() }.toTypedArray()
        items("stone[", 6, "!", "]", *names)
        items("stone[!", 7, *names)
        items("stone[damage", 12, "=", "~", "|", ",", "]")
        items("stone[damage=", 13)
        items("stone[damage=1", 14, "|", ",", "]")
        items("stone[damage=1,", 15, "!", *names)
        items("stone[damage=1|", 15, "!", *names)
        items("stone[map_post_processing", 25, "~")
        items("stone[damage=1]", 15)
    }

    /** The same client before the server told its component types. */
    private val withoutComponents = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = object : CommandRegistryView by registries {
        override fun hasLookupRegistry(registry: ResourceLocation) = registry != CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY
    })

    private fun error(type: CommandArgumentType<*>, text: String, position: Int, key: String, vararg args: String, context: CommandParseContext = this.context) {
        val error = assertFailsWith<CommandSyntaxError>(text) { type.parse(BrigadierReader(text), context) }
        assertEquals(key, error.key, text)
        assertEquals(args.toList(), error.args.map { it.toString() }, text)
        assertEquals(position, error.position, text)
    }

    @Test
    fun `literals complete by their beginning only`() {
        val root = CommandNode26.Root()
        for (name in listOf("respawn_radius", "immediate_respawn", "Reset")) root.addChild(CommandNode26.Literal(name, executable = true))
        val dispatcher = CommandDispatcher(root)
        fun names(text: String) = dispatcher.getCompletionSuggestions(dispatcher.parse(text, context), text.length, context).local.items.map { it.text }.toSet()
        assertEquals(setOf("respawn_radius", "Reset"), names("re"))
        assertEquals(setOf("respawn_radius"), names("RESP"))
        assertEquals(emptySet(), names("spawn"))
    }

    @Test
    fun `usage follows single children up to a choice or an optional part`() {
        val root = CommandNode26.Root()
        fun chain(vararg nodes: CommandNode26) = nodes.reduceRight { node, child -> node.also { it.addChild(child) } }
        fun argument(name: String, executable: Boolean = false) = CommandNode26.Argument(name, WordArgumentType, executable = executable)
        val block = argument("block", true)
        for (name in listOf("destroy", "keep")) block.addChild(CommandNode26.Literal(name, executable = true))
        val fill = chain(CommandNode26.Literal("fill"), argument("from"), argument("to"), block)
        val give = chain(CommandNode26.Literal("give"), argument("targets"), argument("item", true), argument("count", true), argument("more", true))
        root.addChild(fill)
        root.addChild(give)
        val dispatcher = CommandDispatcher(root)
        assertEquals(listOf("<from> <to> <block> [destroy|keep]"), dispatcher.getSmartUsage(fill, context).values.toList())
        assertEquals(listOf("<targets> <item> [<count>]"), dispatcher.getSmartUsage(give, context).values.toList())
    }

    @Test
    fun `empty and unfinished component lists`() {
        assertEquals(emptyMap(), ItemStackArgumentType.parse(BrigadierReader("stone[]"), context).addedComponents)
        stack("stone[]", 7)
        error(ItemStackArgumentType, "stone[", 6, "parsing.expected", "]")
        error(ItemStackArgumentType, "stone[ ", 7, "arguments.item.component.expected")
        for (context in listOf(context, withoutComponents)) {
            error(ItemStackArgumentType, "stone[ ]", 7, "arguments.item.component.unknown", "minecraft:", context = context)
            error(ItemStackArgumentType, "stone[!]", 7, "arguments.item.component.unknown", "minecraft:", context = context)
            error(ItemPredicateArgumentType, "*[minecraft:]", 12, "arguments.item.component.unknown", "minecraft:", context = context)
        }
        error(ItemStackArgumentType, "stone[!", 7, "arguments.item.component.expected")
        error(ItemStackArgumentType, "stone[damage=1,", 15, "arguments.item.component.expected")
        error(ItemStackArgumentType, "stone[damage=1,!", 16, "arguments.item.component.expected")
    }

    @Test
    fun `a component registry that lists an empty path accepts it`() {
        val empty = minecraft("")
        for (lookup in listOf(true, false)) {
            val registry = object : CommandRegistryView by registries {
                override fun hasLookupRegistry(registry: ResourceLocation) = lookup || registry != CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY
                override fun elementIds(registry: ResourceLocation) =
                    if (registry == CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY) registries.elementIds(registry) + empty else registries.elementIds(registry)
                override fun allComponentTypes() = elementIds(CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY)
                override fun nonTransientComponentTypes() = allComponentTypes().filter { it.toString() !in CommandRegistryView.TRANSIENT_COMPONENTS }
            }
            val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = registry)
            assertEquals(setOf(empty), ItemStackArgumentType.parse(BrigadierReader("stone[!minecraft:]"), context).removedComponents)
            val predicate = ItemPredicateArgumentType.parse(BrigadierReader("*[minecraft:]"), context)
            assertEquals(ItemPredicateTest.Presence(empty), predicate.conditions.single().single().test)
        }
    }

    @Test
    fun `item predicate errors are after the wrong part`() {
        error(ItemPredicateArgumentType, "nope", 4, "argument.item.id.invalid", "minecraft:nope")
        error(ItemPredicateArgumentType, "nope x", 4, "argument.item.id.invalid", "minecraft:nope")
        error(ItemPredicateArgumentType, "#nope", 5, "arguments.item.tag.unknown", "minecraft:nope")
        error(ItemPredicateArgumentType, "*[", 2, "argument.id.invalid")
        error(ItemPredicateArgumentType, "*[|]", 2, "argument.id.invalid")
        error(ItemPredicateArgumentType, "*[count=1,]", 10, "argument.id.invalid")
        error(ItemPredicateArgumentType, "*[foo]", 5, "arguments.item.component.unknown", "minecraft:foo")
        error(ItemPredicateArgumentType, "*[foo ~1]", 5, "arguments.item.component.unknown", "minecraft:foo")
        error(ItemPredicateArgumentType, "*[!foo]", 6, "arguments.item.component.unknown", "minecraft:foo")
        error(ItemPredicateArgumentType, "stone[damage=a]", 14, "arguments.item.component.malformed", "minecraft:damage", "Not a number")
        // an existence test takes any compound
        ItemPredicateArgumentType.parse(BrigadierReader("*[lore~{a:1}]"), context)
        error(ItemPredicateArgumentType, "*[lore~1]", 8, "arguments.item.predicate.malformed", "minecraft:lore", "Not a map: 1")
        error(ItemPredicateArgumentType, "*[lore~1b]", 9, "arguments.item.predicate.malformed", "minecraft:lore", "Not a map: 1b")
        error(ItemPredicateArgumentType, "*[lore~[1,b]]", 12, "arguments.item.predicate.malformed", "minecraft:lore", "Not a map: [1,\"b\"]")
        items("*[dam", 2, "minecraft:damage", "minecraft:max_damage", "minecraft:damage_type", "minecraft:damage_resistant")
    }

    @Test
    fun `unknown references and block tags`() {
        error(InlineOrReferenceArgumentType(minecraft("dialog")), "nope x", 4, "argument.resource_or_id.no_such_element", "minecraft:nope", "minecraft:dialog")
        error(BlockArgumentType(allowTags = true), "#nope", 0, "arguments.block.tag.unknown", "minecraft:nope")
    }

    @Test
    fun `an unfinished call is an error`() {
        error(NbtTagArgumentType, "bool(", 5, "snbt.parser.expected_unquoted_string")
        error(NbtTagArgumentType, "bool(\"x", 7, "snbt.parser.invalid_string_contents")
        error(NbtTagArgumentType, "bool(\"x\"", 8, "argument.literal.incorrect", ",")
        error(NbtTagArgumentType, "foo(1", 5, "argument.literal.incorrect", ".")
        error(NbtTagArgumentType, "bool(1,2", 8, "argument.literal.incorrect", ".")
        error(NbtTagArgumentType, "[bool(1", 7, "argument.literal.incorrect", ".")
    }

    @Test
    fun `a call without its bracket is still run and consumes the word`() {
        for ((text, end) in listOf("bool(1" to 4, "bool(1," to 4, "bool(1 x" to 4, "bool (1b]" to 4)) {
            val reader = BrigadierReader(text)
            assertEquals(1.toByte(), (NbtTagArgumentType.parse(reader, context) as Number).toByte(), text)
            assertEquals(end, reader.cursor, text)
        }
        val reader = BrigadierReader("uuid(\"0-0-0-0-1\"")
        assertContentEquals(intArrayOf(0, 0, 0, 1), NbtTagArgumentType.parse(reader, context) as IntArray)
        assertEquals(4, reader.cursor)
    }

    @Test
    fun `an unknown escape names the first letter`() {
        error(NbtTagArgumentType, "'a\\", 3, "argument.literal.incorrect", "b")
        error(NbtTagArgumentType, "\"\\q\"", 2, "argument.literal.incorrect", "b")
        snbt("'a\\", 3, *"bstnfr\\'\"xuUN".map { it.toString() }.toTypedArray())
        assertEquals("\n\\N", NbtTagArgumentType.parse(BrigadierReader("'\\n\\\\N'"), context))
    }

    @Test
    fun `an infinite number may still be a word`() {
        snbt(".5e999", 6, "(", "d", "D", "f", "F", *LITERALS)
        snbt(".5e999d ", 8, "(")
        error(NbtTagArgumentType, ".5e999d", 7, "snbt.parser.infinity_not_allowed")
        error(NbtTagArgumentType, ".5e999d x", 8, "argument.literal.incorrect", "(")
        error(NbtTagArgumentType, "2147483648e999d", 15, "snbt.parser.infinity_not_allowed")
        error(NbtTagArgumentType, "2147483648e999d x", 15, "snbt.parser.infinity_not_allowed")
    }

    @Test
    fun `unfinished quotes are completed at their end`() {
        state("oak_log[\"", 9, "]", "axis=")
        state("oak_log[\"ax", 11, "]", "axis=")
        state("oak_log[\"axis\"=\"y", 17, "x", "y", "z")
        predicate("#logs[\"ax", 9, "]", "axis=")
        predicate("#logs[\"axis\"=\"y", 15, ",", "]", "x", "y", "z") // the name does not count as used yet
        val type = EntityArgumentType(single = false, playersOnly = false)
        fun options(text: String) = (type.listSuggestions(context, SuggestionCollector(text, 0)) as SuggestionResult.Local).let { it.start to it.items.map { item -> item.text } }
        val names = options("@e[").second
        assertEquals(4 to names, options("@e[\""))
        assertEquals(6 to names, options("@e[\"li"))
    }

    @Test
    fun `selector options after a space`() {
        val type = EntityArgumentType(single = false, playersOnly = false)
        fun options(text: String) = (type.listSuggestions(context, SuggestionCollector(text, 0)) as SuggestionResult.Local).let { it.start to it.items.map { item -> item.text } }
        val (start, names) = options("@e[")
        assertEquals(3, start)
        assertEquals(4 to names, options("@e[ "))
        assertEquals(4 to listOf("limit=", "level=").sorted(), options("@e[ l").let { it.first to it.second.sorted() })
    }

    @Test
    fun `number values keep the order of the property`() {
        val ages = (0..11).map { it.toString() }
        val registries = object : CommandRegistryView {
            override fun hasLookupRegistry(registry: ResourceLocation) = true
            override fun elementIds(registry: ResourceLocation) = listOf(minecraft("vine"))
            override fun tagIds(registry: ResourceLocation) = listOf(minecraft("vines"))
            override fun blockTagBlocks(tagId: ResourceLocation) = listOf(minecraft("vine"))
            override fun blockProperties(blockId: ResourceLocation) = mapOf("age" to ages)
        }
        val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = registries)
        val root = CommandNode26.Root()
        root.addChild(CommandNode26.Argument("block", BlockArgumentType(allowTags = true), executable = true))
        val dispatcher = CommandDispatcher(root)
        for (text in listOf("vine[age=", "#vines[age=")) {
            val items = dispatcher.getCompletionSuggestions(dispatcher.parse(text, context), text.length, context).local.items.map { it.text }
            assertEquals(ages, items.filter { it in ages }, text)
        }
    }

    private companion object {
        val LITERALS = arrayOf("bool", "false", "true", "uuid")
        val TYPES = arrayOf("b", "B", "i", "I", "l", "L", "s", "S")
        val FLOAT_LETTERS = arrayOf("d", "D", "e", "E", "f", "F")
        val NUMBER = arrayOf(".", "u", "U", *TYPES, *FLOAT_LETTERS)
    }
}
