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
import org.libreblock.protocol.protocol.buffers.InByteBuffer
import org.libreblock.protocol.protocol.buffers.OutByteBuffer
import org.libreblock.protocol.protocol.buffers.codec.Codecs
import org.libreblock.protocol.protocol.buffers.codec.DataFormCodec
import org.libreblock.protocol.protocol.buffers.codec.ItemComponentCodecs
import kotlin.test.assertEquals
import kotlin.test.assertIs

class InlineRegistryValuesTest {
    private val registries = object : CommandRegistryView {
        override fun hasLookupRegistry(registry: ResourceLocation) = registry == CommandRegistryView.ITEM_REGISTRY
        override fun elementIds(registry: ResourceLocation) = if (registry == CommandRegistryView.ITEM_REGISTRY) listOf(minecraft("air"), minecraft("stone")) else emptyList()
        override fun tagIds(registry: ResourceLocation) = if (registry == CommandRegistryView.ITEM_REGISTRY) listOf(minecraft("swords")) else emptyList()
    }
    private val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = registries)

    private fun decode(registry: String, text: String): Any? = InlineRegistryValues(registries).decode(minecraft(registry), SnbtGrammar.parseFull(text))

    private fun type(registry: String) = if (registry == "slot_source") SlotSourceArgumentType(0) else InlineOrReferenceArgumentType(minecraft(registry), 0)

    private fun valid(registry: String, vararg texts: String) {
        for (text in texts) {
            val reader = BrigadierReader(text)
            assertIs<ParsedInlineOrRef.Inline>(type(registry).parse(reader, context), text)
            assertEquals("", reader.remaining)
        }
    }

    private fun fails(registry: String, vararg texts: String) {
        for (text in texts) {
            val error = assertThrows<CommandSyntaxError>(text) { type(registry).parse(BrigadierReader(text), context) }
            assertEquals("argument.resource_or_id.failed_to_parse", error.key, text)
            assertEquals(text.length, error.position, text)
        }
    }

    @Test
    fun `loot predicates`() {
        valid(PREDICATE, """{type:"any_of",terms:{type:"killed_by_player"}}""", """{type:"all_of",terms:[]}""", """{type:"all_of",terms:["a:b",{type:"survives_explosion"}]}""", """{type:"any_of",terms:"#a:b"}""")
        fails(PREDICATE, """[{type:"killed_by_player"}]""", """{type:"any_of"}""", """{type:"bogus"}""", "{}", """{type:"inverted",term:[{type:"killed_by_player"}]}""")
        assertEquals(mapOf("type" to "minecraft:any_of", "terms" to mapOf("type" to "minecraft:killed_by_player")), decode(PREDICATE, """{type:"any_of",terms:[{type:"killed_by_player"}]}"""))
        valid(PREDICATE, """{type:"int_value_check",value:3,test:{min:1,max:{type:"uniform",min:1,max:2}}}""", """{type:"int_value_check",value:3,test:4}""", """{type:"float_value_check",value:3,test:{}}""")
        valid(PREDICATE, """{type:"location_check",offsetX:1,predicate:{position:{x:{min:1.5}},light:{light:{max:7}},can_see_sky:true}}""", """{type:"match_tool",predicate:{items:"#swords",count:{min:2}}}""")
        fails(PREDICATE, """{type:"match_tool",predicate:{items:"missing"}}""", """{type:"match_tool",predicate:{items:"#missing"}}""", """{type:"table_bonus",enchantment:"fortune",chances:[]}""")
        valid(PREDICATE, """{type:"random_chance_with_enchanted_bonus",unenchanted_chance:0.5,enchanted_chance:{type:"linear",base:1,per_level_above_first:2},enchantment:"looting"}""")
        fails(PREDICATE, """{type:"random_chance_with_enchanted_bonus",unenchanted_chance:1.5,enchanted_chance:1,enchantment:"looting"}""")
        valid(PREDICATE, """{type:"environment_attribute_check",attribute:"gameplay/monsters_burn",value:true}""")
        fails(PREDICATE, """{type:"environment_attribute_check",attribute:"gameplay/monsters_burn",value:"a"}""", """{type:"environment_attribute_check",attribute:"bogus",value:true}""")
    }

    @Test
    fun `entity predicates`() {
        fun entity(predicate: String) = """{type:"entity_properties",entity:"this",predicate:$predicate}"""
        valid(
            PREDICATE, entity("{}"), entity("""{entity_type:"pig",flags:{is_baby:true},vehicle:{team:"a"}}"""), entity("""{"minecraft:type_specific/player":{gamemode:["creative"],level:{min:3},input:{jump:true},advancements:{"a:b":{c:true},"a:d":false}}}"""),
            entity("""{equipment:{head:{items:"stone"}},slots:{"armor.*":{count:1}},periodic_tick:1,nbt:"{a:1}"}"""), entity("""{movement:{speed:{min:1.0,max:2.0}},effects:{speed:{amplifier:1}}}"""),
            entity("""{"type_specific/player":{stats:[{type:"custom",stat:"a:b",value:{min:1}}]}}"""),
        )
        fails(PREDICATE, entity("{bogus:1}"), entity("{periodic_tick:0}"), entity("""{"type_specific/player":{gamemode:["bogus"]}}"""), entity("""{slots:{bogus:{}}}"""), entity("""{distance:{x:{min:2,max:1}}}"""), """{type:"entity_properties",entity:"bogus"}""")
    }

    @Test
    fun `int providers`() {
        valid(INT, """{type:"uniform",min:1,max:{type:"from_float",input:2.5}}""", """{type:"weighted_list",distribution:[{data:1,weight:0},{data:2,weight:1}]}""", """{type:"add",inputs:[1,2,"a:b"]}""", """{type:"add",inputs:3}""")
        fails(
            INT, """{type:"weighted_list",distribution:[{data:1,weight:0}]}""", """{type:"weighted_list",distribution:[]}""", """{type:"weighted_list",distribution:[{data:1,weight:2147483647},{data:1,weight:1}]}""",
            """{type:"enchantment_level",amount:1}""", """{type:"sqrt",input:1}""", """{type:"uniform",min:1}""", """{type:"environment_attribute",attribute:"visual/sun_angle"}""", """[1]""",
        )
        valid(INT, """{type:"score",target:"this",score:"a"}""", """{type:"score",target:{type:"fixed",name:"b"},score:"a",fallback:2}""", """{type:"storage",storage:"a:b",path:"c[0].d"}""")
        fails(INT, """{type:"score",target:"bogus",score:"a"}""", """{type:"storage",storage:"a:b",path:"c[0"}""")
        assertEquals(mapOf("type" to "minecraft:conditional", "condition" to "a:b", "on_true" to 5), decode(INT, """{type:"conditional",condition:"a:b",on_true:{type:"constant",value:5},on_false:0}"""))
    }

    @Test
    fun `float providers`() {
        fails(FLOAT, """{type:"score",target:"this",score:"a"}""", """{type:"weighted_list",distribution:[{data:1.0f,weight:0}]}""", """{type:"binomial",n:1,p:0.5}""", """{type:"floor_div",left:1,right:2}""", """{type:"environment_attribute",attribute:"visual/fog_color"}""")
        valid(FLOAT, """{type:"length",inputs:[1.0,2.0]}""", """{type:"from_int",input:{type:"binomial",n:3,p:0.5}}""", """{type:"environment_attribute",attribute:"visual/sun_angle"}""", """{type:"enchantment_level",amount:{type:"levels_squared",added:1}}""")
        fails(FLOAT, """{type:"enchantment_level",amount:{type:"constant",value:1}}""")
    }

    @Test
    fun `slot sources`() {
        valid(SLOTS, """{type:"slot_range",slots:"armor.*"}""", """[{type:"empty"},"a:b"]""", """{type:"group",terms:[{type:"empty"}]}""", """{type:"limit_slots",limit:1,slot_source:[{type:"empty"}]}""", """{type:"contents",slot_source:"a:b",component:"bundle_contents"}""")
        fails(SLOTS, """[[{type:"empty"}]]""", """{type:"limit_slots",limit:0,slot_source:"a:b"}""", """{type:"contents",slot_source:"a:b",component:"lore"}""", """{type:"slot_range",slots:"bogus"}""", """{type:"slot_range",source:"tool",slots:"armor.*"}""")
        val range = mapOf("type" to "minecraft:slot_range", "slots" to "armor.*")
        assertEquals(range, decode(SLOTS, """{type:"slot_range",slots:"armor.*",source:"container"}"""))
        assertEquals(listOf(range, "a:b"), decode(SLOTS, """{type:"group",terms:[{type:"slot_range",slots:"armor.*"},"a:b"]}"""))
    }

    @Test
    fun `loot modifier forms`() {
        val sequence = """type:"sequence",functions:[{type:"discard"},{type:"explosion_decay"}]"""
        val parts = listOf(mapOf("type" to "minecraft:discard"), mapOf("type" to "minecraft:explosion_decay"))
        valid(MODIFIER, """[{type:"discard"},{type:"explosion_decay"}]""", "{$sequence}")
        fails(MODIFIER, """[[{type:"discard"}]]""", """{type:"sequence",functions:[[{type:"discard"}]]}""", """{type:"limit_count",limit:3}""", """{type:"set_lore",lore:["a"]}""", """{type:"discard",condition:{}}""")
        assertEquals(parts, decode(MODIFIER, """[{type:"discard"},{type:"explosion_decay"}]"""))
        assertEquals(parts, decode(MODIFIER, "{$sequence}"))
        assertEquals(mapOf("type" to "minecraft:sequence", "functions" to parts, "condition" to mapOf("type" to "minecraft:killed_by_player")), decode(MODIFIER, """{$sequence,condition:{type:"killed_by_player"}}"""))
        valid(MODIFIER, """{type:"limit_count",limit:{min:3}}""", """{type:"set_lore",lore:["a"],mode:"append"}""", """{type:"set_lore",lore:["a"],mode:"replace_section",offset:1,size:256}""")
        fails(MODIFIER, """{type:"set_lore",lore:["a"],mode:"replace_section",size:257}""", """{type:"set_lore",lore:["a"],mode:"insert",offset:-1}""", """{type:"set_lore",lore:["a"],mode:"bogus"}""")
    }

    @Test
    fun `book pages`() {
        fun writable(page: String) = """{type:"set_writable_book_pages",mode:"append",pages:[$page]}"""
        fun page(length: Int) = "\"" + "a".repeat(length) + "\""
        valid(MODIFIER, writable(page(1024)), writable("{raw:\"a\",filtered:${page(1024)}}"))
        fails(MODIFIER, writable(page(1025)), writable("{raw:\"a\",filtered:${page(1025)}}"))
        fails(MODIFIER, """{type:"set_writable_book_pages",mode:"append",pages:[${List(101) { "\"a\"" }.joinToString(",")}]}""")

        fun written(length: Int) = mapOf("type" to "set_written_book_pages", "mode" to "append", "pages" to listOf("a".repeat(length)))
        InlineRegistryValues(registries).decode(minecraft(MODIFIER), written(32765))
        assertThrows<IllegalArgumentException> { InlineRegistryValues(registries).decode(minecraft(MODIFIER), written(32766)) }

        valid(MODIFIER, """{type:"set_book_cover",generation:3}""", """{type:"set_book_cover",title:{raw:"a",filtered:"b"},author:"c"}""")
        fails(MODIFIER, """{type:"set_book_cover",generation:4}""", """{type:"set_book_cover",title:${page(33)}}""")
    }

    @Test
    fun `loot modifier fields`() {
        assertEquals(44, (decode(MODIFIER, """{type:"set_fireworks",flight_duration:300}""") as Map<*, *>)["flight_duration"])
        assertEquals(255, (decode(MODIFIER, """{type:"set_fireworks",flight_duration:-1}""") as Map<*, *>)["flight_duration"])
        valid(
            MODIFIER, """{type:"set_item",item:"stone"}""", """{type:"set_fireworks",explosions:{values:[{shape:"star",colors:[1]}],mode:"append"}}""", """{type:"set_custom_model_data",floats:{values:[1.0],mode:"insert"},colors:{values:[1,[1.0,0.0,0.0],"a:b",{type:"uniform",min:1,max:2}],mode:"append"}}""",
            """{type:"apply_bonus",enchantment:"fortune",formula:"ore_drops"}""", """{type:"apply_bonus",enchantment:"fortune",formula:"uniform_bonus_count",parameters:{bonusMultiplier:2}}""",
            """{type:"set_components",components:{max_stack_size:4,"!lore":{}}}""", """{type:"set_attributes",modifiers:[{id:"a:b",attribute:"armor",operation:"add_value",amount:1,slot:["head","chest"]}]}""",
            """{type:"set_banner_pattern",patterns:[{pattern:"creeper",color:"red"}],append:true}""", """{type:"set_loot_table",loot_table_id:"a:b"}""", """{type:"copy_custom_data",source:{type:"storage",source:"a:b"},ops:[{source:"a",target:"b.c",op:"merge"}]}""",
            """{type:"set_contents",component:"container",entries:[{type:"empty"}]}""", """{type:"modify_contents",component:"container",modifier:[{type:"discard"}]}""", """{type:"set_stew_effect",effects:[{type:"speed",duration:5}]}""",
        )
        fails(
            MODIFIER, """{type:"set_item",item:"air"}""", """{type:"set_item",item:"missing"}""", """{type:"apply_bonus",enchantment:"fortune",formula:"uniform_bonus_count"}""", """{type:"set_components",components:{max_stack_size:0}}""",
            """{type:"set_attributes",modifiers:[{id:"a:b",attribute:"armor",operation:"add_value",amount:1,slot:[]}]}""", """{type:"set_loot_table",loot_table_id:{pools:[]}}""", """{type:"set_stew_effect",effects:[{type:"speed",duration:5},{type:"minecraft:speed",duration:6}]}""",
            """{type:"set_instrument",options:{sound_event:"a:b",use_duration:1.0,range:1.0,description:"a"}}""", """{type:"copy_name",source:"tool"}""",
        )
    }

    @Test
    fun `loot tables`() {
        fun entry(entry: String) = "{pools:[{rolls:1,entries:[$entry]}]}"
        valid(TABLE, "{}", entry("""{type:"item",name:"stone"}"""), entry("""{type:"tag",items:"air"}"""), entry("""{type:"loot_table",value:{pools:[]}}"""), entry("""{type:"alternatives",children:[{type:"empty",weight:2}]}"""), entry("""{type:"slots",slot_source:{type:"empty"}}"""))
        fails(TABLE, "{pools:[{entries:[]}]}", entry("""{type:"item",name:"air"}"""), entry("""{type:"bogus"}"""), "[]")
        assertEquals(emptyMap<String, Any>(), decode(TABLE, """{type:"generic"}"""))
        assertEquals(emptyMap<String, Any>(), decode(TABLE, "{type:3}"))
        assertEquals(mapOf("type" to "minecraft:chest"), decode(TABLE, """{type:"chest"}"""))
    }

    @Test
    fun `an inline jukebox song exists only in the network form`() {
        ItemComponentSnbtValidator.ensureAssets()
        val type = "minecraft:jukebox_playable"
        val song = mapOf("sound_event" to "minecraft:a", "description" to "b", "length_in_seconds" to 1.0f, "comparator_output" to 2)
        assertThrows<IllegalArgumentException> { DataFormCodec.patch(mapOf(type to song)) }
        assertEquals(mapOf<String, Any?>(type to "minecraft:pigstep"), DataFormCodec.patch(mapOf(type to "pigstep")))

        val codec = ItemComponentCodecs.JUKEBOX_SONG
        val value = mapOf("sound_event" to Codecs.IdOr(-1, mapOf("sound_name" to "minecraft:a", "fixed_range" to null)), "description" to "b", "duration" to 1.0f, "output" to 2)
        val buffer = OutByteBuffer()
        buffer.writeVarInt(0)
        codec.write(buffer, value)
        val holder = ItemComponentCodecs.CODECS.getValue(type).read(InByteBuffer(buffer.toArray())) as Codecs.IdOr<*>
        assertEquals(-1, holder.id)
        assertEquals("b", (holder.value as Map<*, *>)["description"])
    }

    private companion object {
        const val PREDICATE = "predicate"
        const val MODIFIER = "item_modifier"
        const val TABLE = "loot_table"
        const val SLOTS = "slot_source"
        const val INT = "context_int_provider"
        const val FLOAT = "context_float_provider"
    }
}
