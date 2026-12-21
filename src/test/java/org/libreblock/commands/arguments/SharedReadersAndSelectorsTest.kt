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
import java.util.UUID
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class SharedReadersAndSelectorsTest {

    private val registryWithPlayers = object : CommandRegistryView {
        override fun hasLookupRegistry(registry: ResourceLocation): Boolean =
            registry == CommandRegistryView.ENTITY_TYPE_REGISTRY

        override fun elementIds(registry: ResourceLocation): Collection<ResourceLocation> =
            if (registry == CommandRegistryView.ENTITY_TYPE_REGISTRY) listOf(minecraft("player"), minecraft("pig"), minecraft("zombie"))
            else emptyList()

        override fun tagIds(registry: ResourceLocation): Collection<ResourceLocation> =
            if (registry == CommandRegistryView.ENTITY_TYPE_REGISTRY) listOf(minecraft("undead"))
            else emptyList()
    }

    private fun ctx(level: Int = 2) = CommandParseContext.normal(
        playerPermissionLevel = { level },
        registries = registryWithPlayers,
        onlinePlayerNames = { listOf("Alice", "Bob") },
    )

    @Test
    fun `identifier reader vectors`() {
        val r1 = BrigadierReader("Stone")
        assertEquals(ResourceLocation("minecraft", ""), IdentifierReader.read(r1))
        assertEquals(0, r1.cursor)

        val e1 = assertThrows<CommandSyntaxError> { IdentifierReader.read(BrigadierReader("a:b:c")) }
        assertEquals("argument.id.invalid", e1.key)
        assertEquals(0, e1.position)

        assertEquals(minecraft("x"), IdentifierReader.read(BrigadierReader(":x")))

        val e2 = assertThrows<CommandSyntaxError> { IdentifierReader.read(BrigadierReader("..:x")) }
        assertEquals("argument.id.invalid", e2.key)
        assertEquals(0, e2.position)
    }

    @Test
    fun `range reader vectors`() {
        assertEquals(IntBounds(1, 5), RangeReader.readIntRange(BrigadierReader("1..5")))
        assertEquals(IntBounds(5, 5), RangeReader.readIntRange(BrigadierReader("5")))
        assertEquals(IntBounds(null, 5), RangeReader.readIntRange(BrigadierReader("..5")))

        val swapped = assertThrows<CommandSyntaxError> { RangeReader.readIntRange(BrigadierReader("5..1")) }
        assertEquals("argument.range.swapped", swapped.key)
        assertEquals(0, swapped.position)

        val badInt = assertThrows<CommandSyntaxError> { RangeReader.readIntRange(BrigadierReader("1.5")) }
        assertEquals("parsing.int.invalid", badInt.key)
        assertEquals(listOf("1.5"), badInt.args)
        assertEquals(0, badInt.position)

        val empty = assertThrows<CommandSyntaxError> { RangeReader.readIntRange(BrigadierReader("..")) }
        assertEquals("argument.range.empty", empty.key)
        assertEquals(0, empty.position)

        assertEquals(DoubleBounds(-1.5, -0.5), RangeReader.readDoubleRange(BrigadierReader("-1.5..-0.5")))

        // Rotation float range accepts wrapped 350..10
        assertEquals(FloatBounds(350f, 10f), RangeReader.readFloatRange(BrigadierReader("350..10"), checkSwapped = false))
    }

    @Test
    fun `coordinate, rotation, swizzle, and angle vectors`() {
        val c = ctx()
        assertEquals(
            ParsedCoordinates3D.World(WorldCoordinate(0.0, true), WorldCoordinate(1.0, true), WorldCoordinate(5.0, false)),
            BlockPosArgumentType.parse(BrigadierReader("~ ~1 5"), c),
        )
        assertEquals(
            ParsedCoordinates3D.Local(0.0, 0.0, 0.0),
            BlockPosArgumentType.parse(BrigadierReader("^ ^ ^"), c),
        )

        val mixed1 = assertThrows<CommandSyntaxError> { BlockPosArgumentType.parse(BrigadierReader("1 ^ 3"), c) }
        assertEquals("argument.pos.mixed", mixed1.key)
        assertEquals(2, mixed1.position)

        val mixed2 = assertThrows<CommandSyntaxError> { BlockPosArgumentType.parse(BrigadierReader("^1 2 ^"), c) }
        assertEquals("argument.pos.mixed", mixed2.key)
        assertEquals(0, mixed2.position)

        val incomplete = assertThrows<CommandSyntaxError> { BlockPosArgumentType.parse(BrigadierReader("1 2"), c) }
        assertEquals("argument.pos3d.incomplete", incomplete.key)
        assertEquals(0, incomplete.position)

        val rDoubleSpace = BrigadierReader("1  2 3")
        assertEquals(
            ParsedCoordinates3D.World(WorldCoordinate(1.0, false), WorldCoordinate(0.0, false), WorldCoordinate(2.0, false)),
            BlockPosArgumentType.parse(rDoubleSpace, c),
        )
        assertEquals(" 3", rDoubleSpace.remaining)

        assertEquals(
            ParsedCoordinates3D.World(WorldCoordinate(1.5, false), WorldCoordinate(2.0, false), WorldCoordinate(3.5, false)),
            Vec3ArgumentType(autoCenter = true).parse(BrigadierReader("1 2 3"), c),
        )
        assertEquals(
            ParsedCoordinates3D.World(WorldCoordinate(1.0, false), WorldCoordinate(2.0, false), WorldCoordinate(-2.5, false)),
            Vec3ArgumentType(autoCenter = true).parse(BrigadierReader("1.0 2 -3"), c),
        )
        assertEquals(
            ParsedCoordinates3D.World(WorldCoordinate(1.0, true), WorldCoordinate(2.0, false), WorldCoordinate(3.5, false)),
            Vec3ArgumentType(autoCenter = true).parse(BrigadierReader("~1 2 3"), c),
        )
        assertEquals(
            ParsedCoordinates2D.World(WorldCoordinate(1.0, false), WorldCoordinate(3.0, false)),
            Vec2ArgumentType(autoCenter = false).parse(BrigadierReader("1 3"), c),
        )

        assertEquals(
            ParsedRotation(WorldCoordinate(0.0, true), WorldCoordinate(10.0, false)),
            RotationArgumentType.parse(BrigadierReader("~ 10"), c),
        )
        val rotMixed = assertThrows<CommandSyntaxError> { RotationArgumentType.parse(BrigadierReader("^ ^"), c) }
        assertEquals("argument.pos.mixed", rotMixed.key)

        assertEquals(setOf('x', 'z'), SwizzleArgumentType.parse(BrigadierReader("xz"), c))
        val sw1 = assertThrows<CommandSyntaxError> { SwizzleArgumentType.parse(BrigadierReader("xx"), c) }
        assertEquals("arguments.swizzle.invalid", sw1.key)
        assertEquals(2, sw1.position)
        val sw2 = assertThrows<CommandSyntaxError> { SwizzleArgumentType.parse(BrigadierReader("xw"), c) }
        assertEquals("arguments.swizzle.invalid", sw2.key)
        assertEquals(2, sw2.position)

        assertEquals(ParsedAngle(0.0f, true), AngleArgumentType.parse(BrigadierReader("~"), c))
    }

    @Test
    fun `coordinate suggestion vectors`() {
        val blockCtx = CommandParseContext.normal(
            playerPermissionLevel = { 2 },
            targetedBlockPos = { intArrayOf(10, 64, -3) },
        )
        val s1 = BlockPosArgumentType.listSuggestions(blockCtx, SuggestionCollector("", 0)) as SuggestionResult.Local
        assertEquals(listOf("10", "10 64", "10 64 -3"), s1.items.map { it.text })

        val s2 = BlockPosArgumentType.listSuggestions(blockCtx, SuggestionCollector("5", 0)) as SuggestionResult.Local
        assertEquals(listOf("5 64", "5 64 -3"), s2.items.map { it.text })

        val hitCtx = CommandParseContext.normal(
            playerPermissionLevel = { 2 },
            targetedHitPos = { doubleArrayOf(1.234, 64.5, -3.0) },
        )
        val s3 = Vec3ArgumentType(true).listSuggestions(hitCtx, SuggestionCollector("", 0)) as SuggestionResult.Local
        assertEquals(listOf("1.23", "1.23 64.50", "1.23 64.50 -3.00"), s3.items.map { it.text })

        val noTarget = CommandParseContext.normal(playerPermissionLevel = { 2 })
        val s4 = Vec3ArgumentType(true).listSuggestions(noTarget, SuggestionCollector("^", 0)) as SuggestionResult.Local
        assertEquals(listOf("^ ^", "^ ^ ^"), s4.items.map { it.text })

        val s5 = BlockPosArgumentType.listSuggestions(blockCtx, SuggestionCollector("1 ", 0)) as SuggestionResult.Local
        assertEquals(listOf("1 64", "1 64 -3"), s5.items.map { it.text })

        val s6 = BlockPosArgumentType.listSuggestions(blockCtx, SuggestionCollector(" ", 0)) as SuggestionResult.Local
        assertTrue(s6.items.isEmpty())
    }

    @Test
    fun `entity and selector parser vectors`() {
        val c = ctx(level = 2)

        // entity, single, "@e" in chat "/kill @e" -> argument.entity.toomany at 0
        val tooMany = assertThrows<CommandSyntaxError> {
            EntityArgumentType(single = true, playersOnly = false).parse(BrigadierReader("/kill @e", 6), c)
        }
        assertEquals("argument.entity.toomany", tooMany.key)
        assertEquals(0, tooMany.position)

        // entity, players only, "@e[type=player]" -> accepted
        val ePlayer = EntityArgumentType(single = false, playersOnly = true).parse(BrigadierReader("@e[type=player]"), c)
        assertFalse(ePlayer.includesEntities)

        // entity, players only, "@s" -> accepted
        EntityArgumentType(single = false, playersOnly = true).parse(BrigadierReader("@s"), c)
        // game_profile has no @s exemption: @s may include non-players (rule 58)
        assertEquals(
            "argument.player.entities" to 2,
            assertThrows<CommandSyntaxError> { GameProfileArgumentType.parse(BrigadierReader("@s"), c) }.let { it.key to it.position },
        )
        assertIs<ParsedGameProfile.Selector>(GameProfileArgumentType.parse(BrigadierReader("@a"), c))

        // entity, players only, "@e[type=!player]" -> argument.player.entities at 0
        val playerEntities = assertThrows<CommandSyntaxError> {
            EntityArgumentType(single = false, playersOnly = true).parse(BrigadierReader("@e[type=!player]"), c)
        }
        assertEquals("argument.player.entities", playerEntities.key)
        assertEquals(0, playerEntities.position)

        // Selector option errors & exact positions
        fun selectorErr(input: String, context: CommandParseContext = c): CommandSyntaxError =
            assertThrows { EntitySelectorParser(BrigadierReader(input), context.canUseSelectors(), context).parse() }

        assertEquals("argument.entity.options.limit.toosmall" to 9, selectorErr("@e[limit=0]").let { it.key to it.position })
        selectorErr("@s[limit=1]").let {
            assertEquals("argument.entity.options.inapplicable", it.key)
            assertEquals(listOf("limit"), it.args)
            assertEquals(3, it.position)
        }
        selectorErr("@e[name=a,name=b]").let {
            assertEquals("argument.entity.options.inapplicable", it.key)
            assertEquals(listOf("name"), it.args)
            assertEquals(10, it.position)
        }
        // Negated names accepted
        EntitySelectorParser(BrigadierReader("@e[name=!a,name=!b]"), true, c).parse()

        selectorErr("@e[name=!a,name=b]").let {
            assertEquals("argument.entity.options.inapplicable", it.key)
            assertEquals(listOf("name"), it.args)
            assertEquals(16, it.position)
        }
        selectorErr("@e[type=#a,type=#a]").let {
            assertEquals("argument.entity.options.inapplicable", it.key)
            assertEquals(listOf("type"), it.args)
            assertEquals(16, it.position)
        }
        assertEquals("argument.entity.options.distance.negative" to 12, selectorErr("@e[distance=-1]").let { it.key to it.position })
        selectorErr("@e[sort=up]").let {
            assertEquals("argument.entity.options.sort.irreversible", it.key)
            assertEquals(listOf("up"), it.args)
            assertEquals(8, it.position)
        }
        selectorErr("@e[foo=1]").let {
            assertEquals("argument.entity.options.unknown", it.key)
            assertEquals(listOf("foo"), it.args)
            assertEquals(3, it.position)
        }
        selectorErr("@e[limit]").let {
            assertEquals("argument.entity.options.valueless", it.key)
            assertEquals(listOf("limit"), it.args)
            assertEquals(3, it.position)
        }
        assertEquals("argument.entity.options.unterminated" to 10, selectorErr("@e[limit=1").let { it.key to it.position })
        assertEquals("argument.entity.options.unterminated" to 10, selectorErr("@e[limit=1;").let { it.key to it.position })

        selectorErr("@x").let {
            assertEquals("argument.entity.selector.unknown", it.key)
            assertEquals(listOf("@x"), it.args)
            assertEquals(1, it.position)
        }
        assertEquals("argument.entity.selector.missing" to 1, selectorErr("@").let { it.key to it.position })
        assertEquals("argument.entity.selector.not_allowed" to 0, selectorErr("@p", ctx(level = 0)).let { it.key to it.position })
        assertEquals("argument.entity.invalid" to 0, selectorErr("abcdefghijklmnopq").let { it.key to it.position })

        // "0-0-0-0-0" -> UUID 00000000-0000-0000-0000-000000000000, may include non-players
        val uuidSel = EntitySelectorParser(BrigadierReader("0-0-0-0-0"), true, c).parse()
        assertEquals(UUID(0L, 0L), uuidSel.entityUuid)
        assertTrue(uuidSel.includesEntities)

        // Quoted selector key matches (edge case)
        EntitySelectorParser(BrigadierReader("@e[\"limit\"=1]"), true, c).parse()

        // scores & advancements trailing comma vs ", }" (rule 57)
        EntitySelectorParser(BrigadierReader("@e[scores={a=1,}]"), true, c).parse()
        assertThrows<CommandSyntaxError> { EntitySelectorParser(BrigadierReader("@e[scores={a=1, }]"), true, c).parse() }
        assertEquals("parsing.expected" to 16, selectorErr("@e[scores={a=1, b=2}]").let { it.key to it.position })
        EntitySelectorParser(BrigadierReader("@e[scores={a=1 b=2}]"), true, c).parse()
        assertEquals("parsing.expected" to 44, selectorErr("@e[advancements={minecraft:story/root=true, b=true}]").let { it.key to it.position })
        assertEquals("parsing.expected" to 50, selectorErr("@e[advancements={minecraft:story/root={done=true, b=true}}]").let { it.key to it.position })
        val advSel = EntitySelectorParser(BrigadierReader("@e[advancements={minecraft:story/root={done=true,},}]"), true, c).parse()
        assertFalse(advSel.includesEntities)
    }

    @Test
    fun `selector suggestion vectors`() {
        val c = ctx(level = 2)
        val arg = EntityArgumentType(single = false, playersOnly = false)

        val unknownType = arg.listSuggestions(c, SuggestionCollector("@x", 0)) as SuggestionResult.Local
        assertEquals(listOf("@p", "@a", "@r", "@s", "@e", "@n"), unknownType.items.map { it.text })
        assertTrue(unknownType.items.all { it.start == 0 })

        val optSugs = arg.listSuggestions(c, SuggestionCollector("@e[l", 0)) as SuggestionResult.Local
        assertEquals(setOf("level=", "limit="), optSugs.items.map { it.text }.toSet())

        val afterValue = arg.listSuggestions(c, SuggestionCollector("@e[limit=1;", 0)) as SuggestionResult.Local
        assertEquals(listOf(",", "]"), afterValue.items.map { it.text })
        assertTrue(afterValue.items.all { it.start == 10 })

        val afterType = arg.listSuggestions(c, SuggestionCollector("@ex", 0)) as SuggestionResult.Local
        assertEquals(listOf("["), afterType.items.map { it.text })
        assertTrue(afterType.items.all { it.start == 2 })

        val gm1 = arg.listSuggestions(c, SuggestionCollector("@e[gamemode=!c", 0)) as SuggestionResult.Local
        assertEquals(listOf("!creative"), gm1.items.map { it.text })

        val gm2 = arg.listSuggestions(c, SuggestionCollector("@e[gamemode=!survival,gamemode=", 0)) as SuggestionResult.Local
        assertEquals(listOf("!survival", "!creative", "!adventure", "!spectator"), gm2.items.map { it.text })

        // Rule 62: an incomplete type value keeps the state of before the value
        val type = arg.listSuggestions(c, SuggestionCollector("@e[type=", 0)) as SuggestionResult.Local
        assertEquals(
            listOf(
                "!minecraft:player", "!minecraft:pig", "!minecraft:zombie",
                "minecraft:player", "minecraft:pig", "minecraft:zombie",
                "#minecraft:undead", "!#minecraft:undead",
            ),
            type.items.map { it.text },
        )
        val typeAfterTag = arg.listSuggestions(c, SuggestionCollector("@e[type=#undead,type=", 0)) as SuggestionResult.Local
        assertEquals(listOf("!minecraft:player", "!minecraft:pig", "!minecraft:zombie"), typeAfterTag.items.map { it.text })
    }

    @Test
    fun `message argument vectors`() {
        val c = ctx(level = 2)
        val tooLong = assertThrows<CommandSyntaxError> {
            MessageArgumentType.parse(BrigadierReader("a".repeat(257)), c)
        }
        assertEquals("argument.message.too_long", tooLong.key)
        assertEquals(listOf(257, 256), tooLong.args)
        assertFalse(tooLong.hasPosition)

        val ok = MessageArgumentType.parse(BrigadierReader("hi @x there"), c)
        assertEquals("hi @x there", ok.text)
        assertTrue(ok.selectors.isEmpty())

        val bad = assertThrows<CommandSyntaxError> {
            MessageArgumentType.parse(BrigadierReader("hi @e["), c)
        }
        assertEquals("argument.entity.options.unterminated", bad.key)
    }
}
