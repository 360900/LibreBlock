/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.commands.parser.factory

import org.libreblock.commands.parser.brigadier._double.DoubleParser
import org.libreblock.commands.parser.brigadier._float.FloatParser
import org.libreblock.commands.parser.brigadier._int.IntParser
import org.libreblock.commands.parser.brigadier._long.LongParser
import org.libreblock.commands.parser.brigadier.bool.BooleanParser
import org.libreblock.commands.parser.brigadier.string.StringParser
import org.libreblock.commands.parser.minecraft.color.ColorParser
import org.libreblock.commands.parser.minecraft.component.ChatComponentParser
import org.libreblock.commands.parser.minecraft.coordinate.angle.AngleParser
import org.libreblock.commands.parser.minecraft.coordinate.block.BlockPositionParser
import org.libreblock.commands.parser.minecraft.coordinate.rotation.RotationParser
import org.libreblock.commands.parser.minecraft.coordinate.vec2.Vec2Parser
import org.libreblock.commands.parser.minecraft.coordinate.vec3.Vec3Parser
import org.libreblock.commands.parser.minecraft.message.MessageParser
import org.libreblock.commands.parser.minecraft.range.RangeParserFactory
import org.libreblock.commands.parser.minecraft.range._float.FloatRangeParser
import org.libreblock.commands.parser.minecraft.range._int.IntRangeParser
import org.libreblock.commands.parser.minecraft.resource.ResourceKeyParser
import org.libreblock.commands.parser.minecraft.resource.ResourceParser
import org.libreblock.commands.parser.minecraft.resource.location.ResourceLocationParser
import org.libreblock.commands.parser.minecraft.resource.tag.ResourceOrTagKeyParser
import org.libreblock.commands.parser.minecraft.resource.tag.ResourceOrTagParser
import org.libreblock.commands.parser.minecraft.score.holder.ScoreHolderParser
import org.libreblock.commands.parser.minecraft.target.TargetParser
import org.libreblock.commands.parser.minecraft.time.TimeParser
import org.libreblock.commands.parser.minecraft.uuid.UUIDParser
import org.libreblock.commands.parser.libreblock.dummy.DummyParser
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.protocol.protocol.buffers.play.PlayInByteBuffer

object ArgumentParserFactories : DefaultFactory<ArgumentParserFactory<*>>(
    BooleanParser,
    FloatParser,
    DoubleParser,
    IntParser,
    LongParser,
    StringParser,

    TargetParser,

    RangeParserFactory,
    FloatRangeParser,
    IntRangeParser,

    UUIDParser,
    ResourceLocationParser,
    TimeParser,

    Vec2Parser,
    Vec3Parser,
    BlockPositionParser,
    AngleParser,
    RotationParser,

    ColorParser,

    ChatComponentParser,

    MessageParser,

    DummyParser,

    ScoreHolderParser,

    ResourceOrTagParser,
    ResourceOrTagKeyParser,
    ResourceParser,
    ResourceKeyParser,

    /* TODO:
    minecraft:game_profile
    minecraft:column_pos
    minecraft:block_state
    minecraft:block_predicate
    minecraft:item_stack
    minecraft:item_predicate
    minecraft:nbt
    minecraft:nbt_path
    minecraft:objective
    minecraft:objective_criteria
    minecraft:operation
    minecraft:particle
    minecraft:scoreboard_slot
    minecraft:score_holder
    minecraft:swizzle
    minecraft:team
    minecraft:item_slot
    minecraft:mob_effect
    minecraft:function
    minecraft:entity_anchor
    minecraft:item_enchantment
    minecraft:entity_summon
    minecraft:dimension
    minecraft:nbt_tag
    minecraft:nbt_compound_tag
     */
) {
    init {
        add(minecraft("integer"), IntParser)
        add(minecraft("float"), FloatParser)
        add(minecraft("double"), DoubleParser)
        add(minecraft("long"), LongParser)
        add(minecraft("bool"), BooleanParser)
        add(minecraft("greedy_string"), object : ArgumentParserFactory<StringParser> {
            override val identifier = minecraft("greedy_string")
            override fun read(buffer: PlayInByteBuffer) = StringParser(StringParser.StringModes.GREEDY)
        })
        add(minecraft("quoted_string"), object : ArgumentParserFactory<StringParser> {
            override val identifier = minecraft("quoted_string")
            override fun read(buffer: PlayInByteBuffer) = StringParser(StringParser.StringModes.QUOTED)
        })
        add(minecraft("word"), object : ArgumentParserFactory<StringParser> {
            override val identifier = minecraft("word")
            override fun read(buffer: PlayInByteBuffer) = StringParser(StringParser.StringModes.SINGLE)
        })
        add(minecraft("pattern"), PatternParser)
        add(minecraft("resource_selector"), ResourceParser)
        add(minecraft("team_color"), ColorParser)
        for (type in listOf("context_float_provider", "context_int_provider", "loot_modifier", "loot_predicate", "loot_table", "slot_source")) {
            add(minecraft(type), LootContextParser.Factory(minecraft(type), type == "slot_source"))
        }

        add(minecraft("block_predicate"), DummyParser)
        add(minecraft("column_pos"), DummyParser)
        add(minecraft("dialog"), DummyParser)
        add(minecraft("dimension"), DummyParser)
        add(minecraft("entity_anchor"), DummyParser)
        add(minecraft("feature"), DummyParser)
        add(minecraft("game_profile"), DummyParser)
        add(minecraft("heightmap"), DummyParser)
        add(minecraft("nbt_path"), DummyParser)
        add(minecraft("objective"), DummyParser)
        add(minecraft("swizzle"), DummyParser)
    }
}
