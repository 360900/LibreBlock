/*
 * LibreBlock
 * Copyright (C) 2026 LibreBlock contributors
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the
 * GNU General Public License for more details.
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
import kotlin.test.assertEquals
import kotlin.test.assertIs

class InlineFeaturesTest {
    private val elements = mapOf(
        CommandRegistryView.BLOCK_REGISTRY to listOf("air", "stone", "sand", "glow_lichen", "oak_log", "oak_leaves").map(::minecraft),
        minecraft("fluid") to listOf("water", "lava").map(::minecraft),
        minecraft("worldgen/block_state_provider") to listOf(minecraft("known")),
    )
    private val context = CommandParseContext.normal(playerPermissionLevel = { 2 }, registries = object : CommandRegistryView {
        override fun hasLookupRegistry(registry: ResourceLocation) = registry in elements
        override fun elementIds(registry: ResourceLocation) = elements[registry] ?: emptyList()
        override fun tagIds(registry: ResourceLocation) = if (registry == CommandRegistryView.BLOCK_REGISTRY) listOf(minecraft("logs")) else emptyList()
    })
    private val type = InlineOrReferenceArgumentType(minecraft("worldgen/configured_feature"))

    private fun valid(vararg texts: String) {
        for (text in texts) {
            val reader = BrigadierReader(text)
            assertIs<ParsedInlineOrRef.Inline>(type.parse(reader, context), text)
            assertEquals("", reader.remaining)
        }
    }

    private fun fails(vararg texts: String) {
        for (text in texts) {
            val error = assertThrows<CommandSyntaxError>(text) { type.parse(BrigadierReader("$text rest"), context) }
            assertEquals("argument.resource_or_id.failed_to_parse", error.key, text)
            assertEquals(text.length, error.position, text)
        }
    }

    @Test
    fun `an unknown feature id is accepted`() {
        assertIs<ParsedInlineOrRef.Reference>(type.parse(BrigadierReader("foo:bar"), context))
    }

    @Test
    fun `types and simple fields`() {
        valid("""{type:"no_op"}""", """{type:"minecraft:no_op",unknown:1}""", """{type:"bamboo",probability:1}""", """{type:"end_podium"}""", """{type:"end_gateway",exit:[I;1,2,3],exact:true}""", """{type:"end_spike",spikes:[{},{centerX:3,centerZ:-4,guarded:true}]}""")
        fails("{}", "[]", """{type:"bogus"}""", """{type:"other:no_op"}""", """{type:"bamboo"}""", """{type:"bamboo",probability:1.5f}""", """{type:"bamboo",probability:"a"}""", """{type:"end_podium",active:"a"}""", """{type:"end_gateway",exit:[1,2],exact:true}""", """{type:"end_spike",spikes:[{centerX:"a"}]}""")
        valid("""{type:"multiface_growth",block:"glow_lichen",can_be_placed_on:"#logs"}""", """{type:"spring_feature",state:{id:"water"},valid_blocks:["stone","sand"]}""")
        fails("""{type:"multiface_growth",block:"stone",can_be_placed_on:[]}""", """{type:"multiface_growth",block:"glow_lichen",can_be_placed_on:"#bogus"}""", """{type:"spring_feature",state:"water",valid_blocks:[]}""", """{type:"spring_feature",state:{id:"stone"},valid_blocks:[]}""")
    }

    @Test
    fun `block states and providers`() {
        valid("""{type:"iceberg",state:"stone"}""", """{type:"iceberg",state:{id:"stone"}}""", """{type:"iceberg",state:{id:"stone",properties:{bogus:1}}}""")
        fails("""{type:"iceberg",state:{Name:"stone"}}""", """{type:"iceberg",state:"missing"}""")
        fun pile(provider: String) = """{type:"block_pile",state_provider:$provider}"""
        valid(pile("""{id:"stone"}"""), pile("\"known\""), pile("""{type:"simple",state:"stone"}"""), pile("""{type:"weighted",entries:[{data:"stone",weight:0}]}"""), pile("""{type:"rule_based",rules:[{if_true:{type:"true"},then:{id:"sand"}}]}"""))
        fails(pile("\"stone\""), pile("""{type:"simple",state:"stone",id:"stone"}"""), pile("""{type:"weighted",entries:[]}"""), pile("""{type:"bogus"}"""), pile("""{type:"rotated",state:"known",direction:"sideways"}"""))
        val noise = """seed:1L,noise:{base_octave:-2},scale:0.5,states:["stone"]"""
        valid(pile("""{type:"noise",$noise}"""), pile("""{type:"dual_noise",$noise,variety:[1,3],slow_noise:{base_octave:0},slow_scale:1}"""))
        fails(pile("""{type:"noise",${noise.replace("0.5", "0")}}"""), pile("""{type:"dual_noise",$noise,variety:[1,65],slow_noise:{base_octave:0},slow_scale:1}"""))
    }

    @Test
    fun `int and float providers`() {
        fun disk(radius: String) = """{type:"disk",state_provider:{id:"sand"},target:{type:"true"},radius:$radius,half_height:1}"""
        valid(
            disk("8"), disk("""{type:"uniform",min_inclusive:2,max_inclusive:8}"""), disk("""{type:"clamped",source:{type:"uniform",min_inclusive:-5,max_inclusive:50},min_inclusive:0,max_inclusive:8}"""),
            disk("""{type:"weighted_list",distribution:[{data:1,weight:1},{data:2,weight:0}]}"""), disk("""{type:"trapezoid",min:0,max:8,plateau:8}"""), disk("""{type:"clamped_normal",mean:20,deviation:1.5,min_inclusive:1,max_inclusive:2}"""),
        )
        fails(
            disk("9"), disk("""{type:"uniform",min_inclusive:2,max_inclusive:9}"""), disk("""{type:"uniform",min_inclusive:3,max_inclusive:2}"""), disk("""{type:"weighted_list",distribution:[{data:1,weight:1},{data:9,weight:0}]}"""),
            disk("""{type:"weighted_list",distribution:[{data:1,weight:0}]}"""), disk("""{type:"weighted_list",distribution:[{data:1,weight:2147483647},{data:1,weight:1}]}"""), disk("""{type:"trapezoid",min:0,max:8,plateau:9}"""), disk("""{type:"bogus"}"""),
        )
        fun large(scale: String) = """{type:"large_speleothem",base_block:"stone",replaceable_blocks:"stone",column_radius:1,height_scale:$scale,max_column_radius_to_cave_height_ratio:0.5,stalactite_bluntness:1,stalagmite_bluntness:1,wind_speed:0,min_radius_for_wind:0,min_bluntness_for_wind:0}"""
        valid(large("20"), large("""{type:"uniform",min_inclusive:0,max_exclusive:20}"""), large("""{type:"trapezoid",min:0,max:2,plateau:1}"""))
        fails(large("20.5"), large("""{type:"uniform",min_inclusive:1,max_exclusive:1}"""), large("""{type:"uniform",min_inclusive:0,max_exclusive:21}"""), large("""{type:"clamped",source:1,min_inclusive:0,max_inclusive:1}"""))
    }

    @Test
    fun `block predicates`() {
        fun blob(predicate: String) = """{type:"block_blob",state:"stone",can_place_on:$predicate}"""
        valid(
            blob("""{type:"solid",offset:[16,-16,0]}"""), blob("""{type:"unobstructed",offset:[17,0,0]}"""), blob("""{type:"matching_block_tag",tag:"foo:bar"}"""), blob("""{type:"any_of",predicates:[]}"""), blob("""{type:"not",predicate:{type:"true"}}"""),
            blob("""{type:"matching_fluids",fluids:"water",state:{level:"1",falling:{min:"a"}}}"""), blob("""{type:"height_range",min_inclusive:{absolute:5},max_inclusive:{below_top:0}}"""), blob("""{type:"below_heightmap",heightmap:"OCEAN_FLOOR_WG"}"""),
            blob("""{type:"volume_match",min:[0,0,0],max:[0,1,0],match:{type:"replaceable"}}"""),
        )
        fails(
            blob("""{type:"solid",offset:[17,0,0]}"""), blob("""{type:"matching_block_tag",tag:"#foo:bar"}"""), blob("""{type:"matching_fluids",fluids:"stone"}"""), blob("""{type:"height_range",min_inclusive:{absolute:2032},max_inclusive:{below_top:0}}"""),
            blob("""{type:"height_range",min_inclusive:{absolute:0,below_top:0},max_inclusive:{below_top:0}}"""), blob("""{type:"below_heightmap",heightmap:"ocean_floor"}"""), blob("""{type:"volume_match",min:[0,2,0],max:[0,1,0],match:{type:"true"}}"""), blob("\"true\""),
        )
    }

    @Test
    fun `placed features`() {
        fun coral(feature: String) = """{type:"coral_tree",feature:$feature}"""
        fun placement(modifier: String) = coral("""{feature:"foo:bar",placement:[$modifier]}""")
        valid(
            coral("\"foo:bar\""), coral("""{feature:{type:"no_op"},placement:[]}"""), placement("""{type:"in_square"},{type:"count",count:4096}"""), placement("""{type:"height_range",height:{absolute:3}}"""),
            placement("""{type:"height_range",height:{type:"trapezoid",min_inclusive:{absolute:9},max_inclusive:{absolute:3}}}"""), placement("""{type:"fixed_placement",positions:[[1,2,3]]}"""),
        )
        fails(
            coral("\"Foo Bar\""), coral("""{feature:"foo:bar"}"""), coral("""{feature:{type:"bogus"},placement:[]}"""), placement("""{type:"count",count:4097}"""), placement("""{type:"rarity_filter",chance:0}"""),
            placement("""{type:"height_range",height:{type:"biased_to_bottom",min_inclusive:{absolute:0},max_inclusive:{absolute:3},inner:0}}"""), placement("""{type:"randomly_selected",placements:[]}"""),
        )
        valid("""{type:"overlay",features:"#foo:bar"}""", """{type:"overlay",features:"foo:bar"}""", """{type:"overlay",features:["foo:bar",{feature:"a",placement:[]}]}""", """{type:"weighted_random_selector",features:[]}""")
        fails("""{type:"overlay",features:[]}""", """{type:"weighted_random_selector",features:[{data:"a",weight:-1}]}""")
    }

    private fun tree(trunk: String = """{type:"straight_trunk_placer",base_height:4,height_rand_a:2,height_rand_b:0}""", foliage: String = """{type:"blob_foliage_placer",radius:2,offset:0,height:3}""", size: String = """{type:"two_layers_feature_size"}""", decorators: String = "", extra: String = "") =
        """{type:"tree",trunk_provider:{id:"oak_log"},trunk_placer:$trunk,foliage_provider:{id:"oak_leaves"},foliage_placer:$foliage,minimum_size:$size,decorators:[$decorators],below_trunk_provider:{id:"stone"}$extra}"""

    @Test
    fun `tree parts`() {
        val cherry = """type:"cherry_trunk_placer",base_height:7,height_rand_a:1,height_rand_b:0,branch_count:3,branch_horizontal_length:2,branch_end_offset_from_top:-1"""
        valid(
            tree(), tree(extra = ",ignore_vines:\"a\""), tree(trunk = "{$cherry,branch_start_offset_from_top:{min_inclusive:-4,max_inclusive:-3}}"), tree(size = """{type:"three_layers_feature_size",min_clipped_height:4}"""),
            tree(decorators = """{type:"trunk_vine"},{type:"beehive",probability:0.5},{type:"place_on_ground",block_state_provider:{id:"sand"}},{type:"attached_to_logs",probability:1,block_provider:{id:"sand"},directions:["up"]}"""),
        )
        fails(
            tree(trunk = """{type:"straight_trunk_placer",base_height:33,height_rand_a:2,height_rand_b:0}"""), tree(trunk = "{$cherry,branch_start_offset_from_top:{min_inclusive:-3,max_inclusive:-3}}"), tree(foliage = """{type:"blob_foliage_placer",radius:17,offset:0,height:3}"""),
            tree(size = """{type:"two_layers_feature_size",limit:82}"""), tree(decorators = """{type:"attached_to_logs",probability:1,block_provider:{id:"sand"},directions:[]}"""), tree(extra = """,root_placer:{type:"bogus"}"""),
        )
    }

    @Test
    fun `ores, fossils and geodes`() {
        fun ore(target: String) = """{type:"ore",targets:[{target:$target,state:"stone"}],size:3,discard_chance_on_air_exposure:0}"""
        valid(ore("""{predicate_type:"always_true"}"""), ore("""{predicate_type:"random_block_match",block:"stone",probability:5}"""), ore("""{predicate_type:"not",rule:{predicate_type:"tag_match",tag:"a:b"}}"""))
        fails(ore("""{type:"always_true"}"""), ore("""{predicate_type:"block_match",block:"#logs"}"""), ore("""{predicate_type:"height_match",min_inclusive:1}"""))

        fun fossil(processors: String, overlays: String = "\"b\"") = """{type:"fossil",fossil_structures:["a"],overlay_structures:[$overlays],fossil_processors:$processors,overlay_processors:"a:b",max_empty_corners_allowed:7}"""
        val rule = """input_predicate:{predicate_type:"always_true"},location_predicate:{predicate_type:"always_true"},output_state:"stone""""
        valid(
            fossil("[]"), fossil("""{processors:[{processor_type:"nop"}]}"""), fossil("""[{processor_type:"rule",rules:[{$rule}]}]"""), fossil("""[{processor_type:"rule",rules:[{$rule,position_predicate:3,block_entity_modifier:{type:"bogus"}}]}]"""),
            fossil("""[{processor_type:"capped",delegate:{processor_type:"block_rot",integrity:0.5},limit:1}]"""),
        )
        fails(fossil("[]", "\"b\",\"c\""), fossil("""[{processor_type:"bogus"}]"""), fossil("""[{processor_type:"capped",delegate:{processor_type:"nop"},limit:0}]"""), fossil("""[{processor_type:"rule",rules:[{output_state:"stone"}]}]"""))

        val blocks = """{filling_provider:{id:"air"},inner_layer_provider:{id:"stone"},alternate_inner_layer_provider:{id:"stone"},middle_layer_provider:{id:"stone"},outer_layer_provider:{id:"stone"},inner_placements:["stone"],cannot_replace:"#logs",invalid_blocks:[]}"""
        fun geode(layers: String, crack: String = "{}") = """{type:"geode",blocks:$blocks,layers:$layers,crack:$crack,invalid_blocks_threshold:1}"""
        valid(geode("{}"), geode("{filling:50}", "{crack_point_offset:10}"))
        fails(geode("{filling:0}"), geode("{}", "{crack_point_offset:11}"), """{type:"geode",blocks:$blocks,layers:{},crack:{}}""")
    }

    @Test
    fun `templates`() {
        fun template(entry: String) = """{type:"template",templates:[{data:$entry,weight:1}]}"""
        valid(template("""{id:"a:b"}"""), template("""{id:"a:b",rotations:["180","none"]}"""))
        fails(template("\"a:b\""), template("""{id:"a:b",rotations:["90"]}"""), """{type:"template",templates:[],processors:3}""")
    }
}
