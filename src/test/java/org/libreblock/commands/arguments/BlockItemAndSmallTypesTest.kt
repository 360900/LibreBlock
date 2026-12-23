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
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.text.TextComponent
import java.util.UUID
import java.util.regex.Pattern
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class BlockItemAndSmallTypesTest {

    private val testRegistries = object : CommandRegistryView {
        private val blocks = setOf(minecraft("stone"), minecraft("oak_stairs"), minecraft("chest"))
        private val items = setOf(minecraft("stone"), minecraft("diamond_sword"), minecraft("apple"))
        private val particles = setOf(minecraft("explosion"), minecraft("dust"))
        private val components = setOf(
            minecraft("custom_name"),
            minecraft("lore"),
            minecraft("enchantments"),
            minecraft("stored_enchantments"),
            minecraft("dyed_color"),
            minecraft("max_stack_size"),
            minecraft("damage"),
            minecraft("enchantable"),
            minecraft("creative_slot_lock"),
            minecraft("food"),
            minecraft("attribute_modifiers"),
            minecraft("potion_contents"),
        )
        private val predicates = setOf(minecraft("damage"), minecraft("enchantments"))

        override fun hasLookupRegistry(registry: ResourceLocation): Boolean = registry in setOf(
            CommandRegistryView.BLOCK_REGISTRY,
            CommandRegistryView.ITEM_REGISTRY,
            CommandRegistryView.PARTICLE_TYPE_REGISTRY,
            CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY,
            CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY,
        )

        override fun elementIds(registry: ResourceLocation): Collection<ResourceLocation> = when (registry) {
            CommandRegistryView.BLOCK_REGISTRY -> blocks
            CommandRegistryView.ITEM_REGISTRY -> items
            CommandRegistryView.PARTICLE_TYPE_REGISTRY -> particles
            CommandRegistryView.DATA_COMPONENT_TYPE_REGISTRY -> components
            CommandRegistryView.DATA_COMPONENT_PREDICATE_TYPE_REGISTRY -> predicates
            else -> emptyList()
        }

        override fun tagIds(registry: ResourceLocation): Collection<ResourceLocation> = when (registry) {
            CommandRegistryView.BLOCK_REGISTRY -> listOf(minecraft("stairs"))
            CommandRegistryView.ITEM_REGISTRY -> listOf(minecraft("swords"))
            else -> emptyList()
        }

        override fun blockProperties(blockId: ResourceLocation): Map<String, List<String>>? = when (blockId) {
            minecraft("oak_stairs") -> mapOf("facing" to listOf("north", "south", "east", "west"), "half" to listOf("top", "bottom"))
            minecraft("stone"), minecraft("chest") -> emptyMap()
            else -> null
        }

        override fun blockHasBlockEntity(blockId: ResourceLocation): Boolean = blockId == minecraft("chest")
        override fun blockTagBlocks(tagId: ResourceLocation): Collection<ResourceLocation>? =
            if (tagId == minecraft("stairs")) listOf(minecraft("oak_stairs")) else null
    }

    private fun ctx() = CommandParseContext.normal(
        playerPermissionLevel = { 2 },
        registries = testRegistries,
        scoreboardTeams = { listOf("red_team", "blue_team") },
        knownDimensions = { listOf(minecraft("overworld"), minecraft("the_nether")) },
    )

    @Test
    fun `hex_color, time, and uuid vectors`() {
        val c = ctx()
        assertEquals(0xFFFF0000.toInt(), HexColorArgumentType.parse(BrigadierReader("F00"), c))
        assertEquals(0xFF12AB34.toInt(), HexColorArgumentType.parse(BrigadierReader("12ab34"), c))
        val badHex = assertThrows<CommandSyntaxError> { HexColorArgumentType.parse(BrigadierReader("1234"), c) }
        assertEquals("argument.hexcolor.invalid", badHex.key)
        assertEquals(listOf("1234"), badHex.args)
        assertEquals(4, badHex.position)
        assertThrows<NumberFormatException> { HexColorArgumentType.parse(BrigadierReader("ZZZ"), c) }

        assertEquals(36000, TimeArgumentType().parse(BrigadierReader("1.5d"), c))
        assertEquals(10, TimeArgumentType().parse(BrigadierReader("0.5s"), c))
        assertEquals(3, TimeArgumentType().parse(BrigadierReader("2.5t"), c))
        assertEquals(-2, TimeArgumentType().parse(BrigadierReader("-2.5"), c))

        val badUnit = assertThrows<CommandSyntaxError> { TimeArgumentType().parse(BrigadierReader("1x"), c) }
        assertEquals("argument.time.invalid_unit", badUnit.key)
        assertEquals(2, badUnit.position)

        val tooLow = assertThrows<CommandSyntaxError> { TimeArgumentType(min = 0).parse(BrigadierReader("-1"), c) }
        assertEquals("argument.time.tick_count_too_low", tooLow.key)
        assertEquals(listOf<Any>(0, -1L), tooLow.args)
        assertEquals(2, tooLow.position)

        val tooHigh = assertThrows<CommandSyntaxError> { TimeArgumentType(max = 10).parse(BrigadierReader("1s"), c) }
        assertEquals("argument.time.tick_count_too_high", tooHigh.key)
        assertEquals(listOf<Any>(10, 20L), tooHigh.args)

        val rUuid = BrigadierReader("f81d4fae-7dec-11d0-a765-00a0c91e6bf6 rest")
        assertEquals(UUID.fromString("f81d4fae-7dec-11d0-a765-00a0c91e6bf6"), UuidArgumentType.parse(rUuid, c))
        assertEquals(36, rUuid.cursor)

        val badUuid = assertThrows<CommandSyntaxError> { UuidArgumentType.parse(BrigadierReader("xyz"), c) }
        assertEquals("argument.uuid.invalid", badUuid.key)
        assertEquals(0, badUuid.position)
    }

    @Test
    fun `item_slot, item_slots, operation, scoreboard_slot, team_color, named enums, objective_criteria, resource_selector, loot_table, slot_source, pattern vectors`() {
        val c = ctx()

        val multiErr = assertThrows<CommandSyntaxError> { ItemSlotArgumentType.parse(BrigadierReader("armor.*"), c) }
        assertEquals("slot.only_single_allowed", multiErr.key)
        assertEquals(7, multiErr.position)

        assertContentEquals(intArrayOf(103, 102, 101, 100, 105), ItemSlotsArgumentType.parse(BrigadierReader("armor.*"), c))
        assertEquals(35, ItemSlotArgumentType.parse(BrigadierReader("inventory.26"), c))
        assertEquals(502, ItemSlotArgumentType.parse(BrigadierReader("player.crafting.2"), c))

        val singleSugs = ItemSlotArgumentType.listSuggestions(c, SuggestionCollector("armor", 0)) as SuggestionResult.Local
        assertFalse(singleSugs.items.any { it.text == "armor.*" })
        val multiSugs = ItemSlotsArgumentType.listSuggestions(c, SuggestionCollector("armor", 0)) as SuggestionResult.Local
        assertTrue(multiSugs.items.any { it.text == "armor.*" })

        assertEquals(ScoreOperation.ADD, OperationArgumentType.parse(BrigadierReader("+="), c))
        val opBad = assertThrows<CommandSyntaxError> { OperationArgumentType.parse(BrigadierReader("**"), c) }
        assertEquals("arguments.operation.invalid", opBad.key)
        assertFalse(opBad.hasPosition)
        val opSpace = assertThrows<CommandSyntaxError> { OperationArgumentType.parse(BrigadierReader(" "), c) }
        assertEquals("arguments.operation.invalid", opSpace.key)
        assertFalse(opSpace.hasPosition)
        val opEof = assertThrows<CommandSyntaxError> { OperationArgumentType.parse(BrigadierReader(""), c) }
        assertEquals("arguments.operation.invalid", opEof.key)
        assertTrue(opEof.hasPosition)
        assertEquals(0, opEof.position)

        assertEquals("sidebar.team.red", ScoreboardSlotArgumentType.parse(BrigadierReader("sidebar.team.red"), c))
        assertEquals("below_name", ScoreboardSlotArgumentType.parse(BrigadierReader("below_name"), c))
        assertThrows<CommandSyntaxError> { ScoreboardSlotArgumentType.parse(BrigadierReader("belowName"), c) }

        // 26.4 team_color drops "reset" and is case-sensitive
        assertEquals("red", NamedValues.TEAM_COLOR.parse(BrigadierReader("red"), c))
        assertThrows<CommandSyntaxError> { NamedValues.TEAM_COLOR.parse(BrigadierReader("reset"), c) }
        assertThrows<CommandSyntaxError> { NamedValues.TEAM_COLOR.parse(BrigadierReader("RED"), c) }

        // entity_anchor resets to start
        val anchorReader = BrigadierReader("head")
        val anchorErr = assertThrows<CommandSyntaxError> { NamedValues.ENTITY_ANCHOR.parse(anchorReader, c) }
        assertEquals("argument.anchor.invalid", anchorErr.key)
        assertEquals(0, anchorErr.position)
        assertEquals(0, anchorReader.cursor)

        // objective asks server; team suggests scoreboard teams
        assertEquals(SuggestionResult.AskServer, ObjectiveArgumentType.listSuggestions(c, SuggestionCollector("", 0)))
        val teamSugs = TeamArgumentType.listSuggestions(c, SuggestionCollector("red", 0)) as SuggestionResult.Local
        assertEquals(listOf("red_team"), teamSugs.items.map { it.text })

        // objective_criteria
        assertEquals(
            ParsedObjectiveCriteria.Stat(minecraft("mined"), minecraft("stone")),
            ObjectiveCriteriaArgumentType.parse(BrigadierReader("minecraft.mined:minecraft.stone"), c),
        )
        assertThrows<IllegalArgumentException> {
            ObjectiveCriteriaArgumentType.parse(BrigadierReader("BAD!:minecraft.stone"), c)
        }

        // resource_selector
        assertEquals("minecraft:stone*", ResourceSelectorArgumentType(CommandRegistryView.BLOCK_REGISTRY).parse(BrigadierReader("stone*"), c))

        // loot_table (placeholder registry)
        val ltType = InlineOrReferenceArgumentType(minecraft("loot_table"), lootContextSet = 2)
        assertEquals(ParsedInlineOrRef.Reference(minecraft("true")), ltType.parse(BrigadierReader("true"), c))
        assertIs<ParsedInlineOrRef.Inline>(ltType.parse(BrigadierReader("{pools:[]}"), c))
        assertEquals(SuggestionResult.AskServer, ltType.listSuggestions(c, SuggestionCollector("", 0)))

        // slot_source pre-check
        val ssType = SlotSourceArgumentType(lootContextSet = 5)
        val ssParsed = ssType.parse(BrigadierReader("armor.*"), c)
        assertIs<ParsedInlineOrRef.SlotRange>(ssParsed)
        assertEquals("armor.*", ssParsed.name)
        assertContentEquals(intArrayOf(103, 102, 101, 100, 105), ssParsed.slots)

        // pattern prefix match
        val pat = PatternArgumentType(Pattern.compile("[a-z]+"), TextComponent("letters only"))
        val pr = BrigadierReader("abc123")
        assertEquals("abc", pat.parse(pr, c))
        assertEquals("123", pr.remaining)
        val patErr = assertThrows<CommandSyntaxError> { pat.parse(BrigadierReader("123"), c) }
        assertEquals("letters only", patErr.customMessage?.message)
        assertEquals(0, patErr.position)
    }

    @Test
    fun `inline-or-reference dialog validation rejects malformed values`() {
        val c = ctx()
        val badDialog = assertThrows<CommandSyntaxError> { InlineOrReferenceArgumentType(minecraft("dialog")).parse(BrigadierReader("{type:\"bogus\"}"), c) }
        assertEquals("argument.resource_or_id.failed_to_parse", badDialog.key)
        assertEquals(14, badDialog.position)
        val notMap = assertThrows<CommandSyntaxError> { InlineOrReferenceArgumentType(minecraft("dialog")).parse(BrigadierReader("[]"), c) }
        assertEquals("argument.resource_or_id.failed_to_parse", notMap.key)
        assertEquals(2, notMap.position)
        assertIs<ParsedInlineOrRef.Inline>(InlineOrReferenceArgumentType(minecraft("dialog")).parse(BrigadierReader("{type:\"minecraft:notice\",title:\"x\"}"), c))
    }

    @Test
    fun `blocks, items, item predicates, and particles`() {
        val c = ctx()

        // block_state rejects '#'
        val bs = BlockArgumentType(allowTags = false)
        assertEquals("argument.block.tag.disallowed", assertThrows<CommandSyntaxError> { bs.parse(BrigadierReader("#stairs"), c) }.key)

        // concrete block with properties
        val parsedStairs = bs.parse(BrigadierReader("oak_stairs[facing=north,half=top]"), c)
        assertEquals(mapOf("facing" to "north", "half" to "top"), parsedStairs.properties)

        // tag predicate with duplicate property reports "minecraft:"
        val bp = BlockArgumentType(allowTags = true)
        val dupTagProp = assertThrows<CommandSyntaxError> { bp.parse(BrigadierReader("#stairs[a=1,a=2]"), c) }
        assertEquals("argument.block.property.duplicate", dupTagProp.key)
        assertEquals(listOf("a", "minecraft:"), dupTagProp.args)
        val tagValues = bp.listSuggestions(c, SuggestionCollector("#stairs[facing=", 0)) as SuggestionResult.Local
        assertEquals(listOf("north", "south", "east", "west", ",", "]"), tagValues.items.map { it.text })

        // item_stack with components, removal, trailing comma, repeated component without position
        val parsedItem = ItemStackArgumentType.parse(BrigadierReader("diamond_sword[max_stack_size=1,!damage,]"), c)
        assertEquals(minecraft("diamond_sword"), parsedItem.itemId)
        assertEquals(mapOf(minecraft("max_stack_size") to 1), parsedItem.addedComponents)
        assertEquals(setOf(minecraft("damage")), parsedItem.removedComponents)

        val repeatedComp = assertThrows<CommandSyntaxError> {
            ItemStackArgumentType.parse(BrigadierReader("diamond_sword[damage=1,damage=2]"), c)
        }
        assertEquals("arguments.item.component.repeated", repeatedComp.key)
        assertFalse(repeatedComp.hasPosition)

        // data form of enchantable is { value int >= 1 } (protocol/item-components)
        ItemStackArgumentType.parse(BrigadierReader("apple[enchantable={value:1}]"), c)
        val malformed = assertThrows<CommandSyntaxError> { ItemStackArgumentType.parse(BrigadierReader("apple[enchantable=1]"), c) }
        assertEquals("arguments.item.component.malformed", malformed.key)
        assertEquals(18, malformed.position)

        // transient component rejected in item_stack
        val transientErr = assertThrows<CommandSyntaxError> {
            ItemStackArgumentType.parse(BrigadierReader("diamond_sword[creative_slot_lock={}]"), c)
        }
        assertEquals("arguments.item.component.unknown", transientErr.key)

        val emptyComponents = assertThrows<CommandSyntaxError> { ItemStackArgumentType.parse(BrigadierReader("stone[]"), c) }
        assertEquals("arguments.item.component.expected", emptyComponents.key)

        ItemStackArgumentType.parse(BrigadierReader("stone[lore=[\"Line one\",\"Line two\"],enchantments={sharpness:5},dyed_color=1122867]"), c)
        ItemStackArgumentType.parse(BrigadierReader("stone[dyed_color=[0.5,0.25,1.0]]"), c)
        for (text in listOf("stone[lore=5]", "stone[lore=[1]]", "stone[enchantments=[]]", "stone[enchantments={sharpness:0}]", "stone[dyed_color=\"red\"]", "stone[dyed_color=[0.5,0.25]]", "stone[custom_name={text:'a',hover_event:{action:show_item,id:nope}}]", "stone[lore=[{text:'a',hover_event:{action:show_entity,id:nope,uuid:[I;0,0,0,1]}}]]")) {
            val malformedComponent = assertThrows<CommandSyntaxError> { ItemStackArgumentType.parse(BrigadierReader(text), c) }
            assertEquals("arguments.item.component.malformed", malformedComponent.key, text)
        }
        for (text in listOf("apple[food=1]", "apple[attribute_modifiers=1]", "apple[potion_contents=1]")) {
            val malformedComponent = assertThrows<CommandSyntaxError> { ItemStackArgumentType.parse(BrigadierReader(text), c) }
            assertEquals("arguments.item.component.malformed", malformedComponent.key, text)
        }
        val badFood = assertThrows<CommandSyntaxError> { ItemStackArgumentType.parse(BrigadierReader("apple[food=1]"), c) }
        assertEquals(11, badFood.position)
        ItemStackArgumentType.parse(BrigadierReader("apple[food={nutrition:4,saturation:2.4}]"), c)

        // item_predicate
        val pred = ItemPredicateArgumentType.parse(BrigadierReader("#swords[count=1|!damage~{min:1},custom_name]"), c)
        assertEquals(ItemPredicateTarget.Tag(minecraft("swords")), pred.target)
        assertEquals(2, pred.conditions.size)
        ItemPredicateArgumentType.parse(BrigadierReader("*[damage~{damage:{min:1}},enchantments~[{levels:2}]]"), c)
        ItemPredicateArgumentType.parse(BrigadierReader("*[count~5,count~{min:1,max:5}]"), c)
        for (text in listOf("*[damage~1]", "*[enchantments~{}]", "*[damage~{damage:\"x\"}]", "*[count~\"foo\"]", "*[count~{min:5,max:1}]")) {
            val malformedPredicate = assertThrows<CommandSyntaxError> { ItemPredicateArgumentType.parse(BrigadierReader(text), c) }
            assertEquals("arguments.item.predicate.malformed", malformedPredicate.key, text)
        }
        val malformedCount = assertThrows<CommandSyntaxError> { ItemPredicateArgumentType.parse(BrigadierReader("*[count~\"foo\"]"), c) }
        assertEquals(minecraft("count").toString(), malformedCount.args[0])
        assertEquals(2, malformedCount.args.size)
        val unknownItem = assertThrows<CommandSyntaxError> { ItemPredicateArgumentType.parse(BrigadierReader("foo"), c) }
        assertEquals("argument.item.id.invalid", unknownItem.key)
        assertEquals(listOf("minecraft:foo"), unknownItem.args)
        // trailing comma not allowed
        assertThrows<CommandSyntaxError> {
            ItemPredicateArgumentType.parse(BrigadierReader("*[count=1,]"), c)
        }

        fun stackSuggestions(text: String) = (ItemStackArgumentType.listSuggestions(c, SuggestionCollector(text, 0)) as SuggestionResult.Local).items.map { it.text }
        assertTrue(stackSuggestions("stone[").containsAll(listOf("!", "minecraft:custom_name=")))
        assertFalse("]" in stackSuggestions("stone["))
        assertEquals(listOf("!", "minecraft:custom_name="), stackSuggestions("stone[custom_n"))
        assertEquals(listOf("!", "minecraft:custom_name="), stackSuggestions("stone[damage=1,custom_n"))
        // used types stay on offer
        assertTrue("minecraft:damage=" in stackSuggestions("stone[damage=1,"))
        assertTrue("minecraft:damage" in stackSuggestions("stone[damage=1,!"))
        // the optional condition list: "]" is expected right after "[", not after a ','
        fun predicateSuggestions(text: String) = (ItemPredicateArgumentType.listSuggestions(c, SuggestionCollector(text, 0)) as SuggestionResult.Local).items.map { it.text }
        assertTrue(predicateSuggestions("*[").containsAll(listOf("!", "]", "minecraft:count", "minecraft:enchantments", "minecraft:custom_name")))
        assertFalse("]" in predicateSuggestions("*[damage,"))
        assertTrue("minecraft:custom_name" in predicateSuggestions("*[cust"))
        assertTrue("minecraft:stone" in predicateSuggestions("sto"))
        assertEquals(listOf("minecraft:swords"), predicateSuggestions("#sw"))
        assertEquals(listOf("=", "~", "|", ",", "]"), predicateSuggestions("stone[damage"))
        val unknownOperator = assertThrows<CommandSyntaxError> { ItemPredicateArgumentType.parse(BrigadierReader("stone[damage"), c) }
        assertEquals("argument.literal.incorrect", unknownOperator.key)
        assertEquals(listOf("="), unknownOperator.args)

        val pUnknown = assertThrows<CommandSyntaxError> { ParticleArgumentType.parse(BrigadierReader("nope"), c) }
        assertEquals("particle.notFound", pUnknown.key)
        assertEquals(4, pUnknown.position)

        val pOk = ParticleArgumentType.parse(BrigadierReader("dust{a:1,color:1,scale:1}"), c)
        assertEquals(minecraft("dust"), pOk.type)
        assertEquals(mapOf("color" to 1, "scale" to 1.0f), pOk.options)
        assertEquals(emptyMap(), ParticleArgumentType.parse(BrigadierReader("explosion"), c).options)
    }
}
