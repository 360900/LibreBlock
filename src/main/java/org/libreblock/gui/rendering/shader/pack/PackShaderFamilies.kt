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

package org.libreblock.gui.rendering.shader.pack

import org.libreblock.gui.rendering.shader.pack.text.PackText

/** Every pair of shader files that packs can replace, except those of post effects */
object PackShaderFamilies {
    private val ALWAYS: (PackShaderOptions) -> Boolean = { true }

    /** Also for what the client draws with its own shaders in any case */
    private val FIRST_USE: (PackShaderOptions) -> Boolean = { false }

    private val POSITION = PackInput("Position", PackInputType.VEC3, 0)
    private fun color(offset: Int) = PackInput("Color", PackInputType.VEC4, offset, normalized = true)
    private fun uv(offset: Int) = PackInput("UV0", PackInputType.VEC2, offset)
    private fun light(offset: Int) = PackInput("UV2", PackInputType.IVEC2, offset)

    /** The vertices of the pairs: their inputs and size in bytes */
    class Format(val stride: Int, vararg val inputs: PackInput)

    val BLOCK = Format(28, POSITION, color(12), uv(16), light(24))
    val ENTITY = Format(36, POSITION, color(12), uv(16), PackInput("UV1", PackInputType.IVEC2, 24), light(28), PackInput("Normal", PackInputType.NORMAL, 32))
    val SPECIAL = Format(44, POSITION, color(12), uv(16), PackInput("UV1", PackInputType.IVEC2, 24), light(28), PackInput("UV3", PackInputType.VEC2, 32), PackInput("Normal", PackInputType.NORMAL, 40))
    val PARTICLE = Format(28, POSITION, uv(12), color(20), light(24))
    val PLAIN = Format(12, POSITION)
    val COLOR = Format(16, POSITION, color(12))
    val COLOR_LIGHT = Format(20, POSITION, color(12), light(16))
    val TEXTURE = Format(20, POSITION, uv(12))
    val TEXTURE_COLOR = Format(24, POSITION, uv(12), color(20))
    val POINT = Format(20, POSITION, color(12), PackInput("LineWidth", PackInputType.FLOAT, 16))
    val LINE = Format(24, POSITION, color(12), PackInput("Normal", PackInputType.NORMAL, 16), PackInput("LineWidth", PackInputType.FLOAT, 20))
    val NONE = Format(0)

    private val G = listOf(PackBlock.GLOBALS)
    private val M = G + PackBlock.PROJECTION + PackBlock.TRANSFORMS
    private val MF = M + PackBlock.FOG
    private const val S0 = "Sampler0"
    private const val OVERLAY = "Sampler1"
    private const val LIGHTMAP = "Sampler2"
    private val ADDITIVE = defines("OIT_ADDITIVE")

    private fun defines(vararg names: String) = names.associateWith { "" }
    private fun cutout(value: String?) = if (value == null) emptyMap() else mapOf("ALPHA_CUTOUT" to value)

    /** This variant, then with [oit] its three of the improved transparency pass */
    private fun PackShaderVariant.stages(oit: Boolean = true) = if (oit) listOf(this) + List(3) { transparent(it + 1) } else listOf(this)

    private fun variant(
        name: String, format: Format, blocks: List<PackBlock>, vararg samplers: String, defines: Map<String, String> = emptyMap(), pass: Map<String, String> = emptyMap(),
        color: List<String> = emptyList(), pipelines: Int = 1, required: (PackShaderOptions) -> Boolean = ALWAYS,
    ) =
        PackShaderVariant(name, defines, format.inputs.asList(), blocks, samplers.asList(), colorSamplers = color, passDefines = pass, pipelines = pipelines, required = required)

    /** The variant called [name] and its three of the improved transparency pass, if it has them */
    fun PackShaderFamily.staged(name: String): List<PackShaderVariant> {
        val index = variants.indexOfFirst { it.name == name }
        return listOf(variants[index]) + variants.drop(index + 1).take(3).filter { it.stage != 0 }
    }

    val TERRAIN = PackShaderFamily("terrain", NONE.stride, buildList {
        val increments = mapOf("PER_FACE_INCREMENT" to "2", "PER_BAKED_FACE_INCREMENT" to "8", "PER_BAKED_FACE_VERTEX_INCREMENT" to "2")
        val blocks = listOf(PackBlock.GLOBALS, PackBlock.FOG, PackBlock.PROJECTION, PackBlock.TERRAIN, PackBlock.SECTION)
        for ((layer, cutout) in listOf("solid" to null, "cutout" to "0.5", "translucent" to "0.1")) for (mask in if (layer == "translucent") listOf(false, true) else listOf(false)) {
            fun variant(fog: Boolean, clouds: Boolean, ending: String, required: (PackShaderOptions) -> Boolean): PackShaderVariant {
                val color = LinkedHashMap<String, String>()
                val samplers = arrayListOf(LIGHTMAP)
                if (fog) { color["IMPROVED_FOG"] = ""; samplers += "SkySampler" }
                if (clouds) { color["CLOUDS_IN_FOG"] = ""; samplers += listOf("CloudsSampler", "CloudsDepthSampler") }
                return PackShaderVariant(
                    "terrain_$layer${if (fog) "_improved_fog" else ""}$ending",
                    increments + cutout(cutout) + if (mask) defines("CHECK_WATER_MASK") else emptyMap(),
                    emptyList(), blocks, listOf(S0, "TerrainVertexBuffer") + if (mask) listOf("WaterMaskSampler") else emptyList(),
                    colorDefines = color, colorSamplers = samplers, required = required,
                )
            }
            for (fog in listOf(false, true)) for (clouds in listOf(false, true)) {
                this += variant(fog, clouds, if (clouds) "_with_clouds" else "") { it.improvedFog == fog && it.transparency == clouds }.stages(layer == "translucent")
            }
            for (fog in listOf(false, true)) this += variant(fog, false, "_wireframe", FIRST_USE)
        }
    })

    val BLOCKS = PackShaderFamily("block", BLOCK.stride, listOf("solid" to null, "cutout" to "0.5", "translucent" to "0.1").flatMap { (layer, cutout) ->
        variant("block_$layer", BLOCK, MF, S0, defines = cutout(cutout), color = listOf(LIGHTMAP)).stages(layer == "translucent")
    })

    /** [name] with the light define, the defines of the colour variants and others; `GLINT` and `DISSOLVE` bring their samplers */
    private fun entity(
        name: String, light: String? = null, cutout: Boolean = true, color: List<String> = emptyList(), others: List<String> = emptyList(),
        pass: Map<String, String> = emptyMap(), oit: Boolean = false, required: (PackShaderOptions) -> Boolean = ALWAYS,
    ): List<PackShaderVariant> {
        val samplers = arrayListOf(S0)
        if ("GLINT" in others) samplers += "GlintSampler"
        if ("DISSOLVE" in others) samplers += "DissolveMaskSampler"
        val colorSamplers = ArrayList<String>(2)
        if ("NO_OVERLAY" !in color) colorSamplers += OVERLAY
        if ("EMISSIVE" !in color) colorSamplers += LIGHTMAP
        val blocks = if (light == "NO_CARDINAL_LIGHTING") MF else MF + PackBlock.LIGHTING
        val defines = listOfNotNull(light).associateWith { "" } + cutout(if (cutout) "0.1" else null) + others.associateWith { "" }
        return PackShaderVariant(
            "entity_$name", defines, ENTITY.inputs.asList(), blocks, samplers, colorDefines = color.associateWith { "" }, colorSamplers = colorSamplers,
            passDefines = pass, required = required,
        ).stages(oit)
    }

    private const val PER_FACE = "PER_FACE_LIGHTING"
    private const val UNLIT = "NO_CARDINAL_LIGHTING"
    private val BARE = listOf("NO_OVERLAY")

    val ENTITIES = PackShaderFamily("entity", ENTITY.stride, listOf(
        entity("solid", cutout = false),
        entity("solid_glint", cutout = false, others = listOf("GLINT")),
        entity("cutout", PER_FACE),
        entity("cutout_cull"),
        entity("cutout_dissolve", PER_FACE, others = listOf("DISSOLVE")),
        entity("armor_cutout_no_cull", PER_FACE, color = BARE),
        entity("armor_cutout_no_cull_glint", PER_FACE, color = BARE, others = listOf("GLINT")),
        entity("armor_decal_cutout_no_cull", PER_FACE, color = BARE),
        entity("wolf_armor_cracks", PER_FACE, color = BARE, required = FIRST_USE),
        entity("end_crystal_beam", color = BARE, required = FIRST_USE),
        entity("banner_pattern", cutout = false, color = BARE),
        entity("translucent", PER_FACE, oit = true),
        entity("translucent_cull", oit = true),
        entity("translucent_emissive", PER_FACE, color = listOf("EMISSIVE"), oit = true),
        entity("breeze_wind", UNLIT, color = BARE, others = listOf("APPLY_TEXTURE_MATRIX"), oit = true),
        entity("eyes", UNLIT, color = BARE + "EMISSIVE", oit = true),
        entity("energy_swirl", UNLIT, color = BARE + "EMISSIVE", others = listOf("APPLY_TEXTURE_MATRIX"), pass = ADDITIVE, oit = true),
    ).flatten())

    /** Only the special glint variants have the longer vertices */
    val ITEMS = PackShaderFamily("item", ENTITY.stride, listOf("cutout", "translucent").flatMap { layer ->
        listOf("" to emptyList(), "_glint" to listOf("GLINT"), "_glint_special" to listOf("GLINT", "GLINT_SPECIAL")).flatMap { (glint, defines) ->
            val format = if ("GLINT_SPECIAL" in defines) SPECIAL else ENTITY
            PackShaderVariant(
                "item_$layer$glint", cutout("0.1") + defines.associateWith { "" }, format.inputs.asList(), MF + PackBlock.LIGHTING,
                if (defines.isEmpty()) listOf(S0) else listOf(S0, "GlintSampler"), colorSamplers = listOf(OVERLAY, LIGHTMAP), stride = format.stride,
            ).stages(layer == "translucent")
        }
    })

    val GLINT = PackShaderFamily("glint", TEXTURE.stride, listOf(variant("glint", TEXTURE, MF, S0)))
    val SHADOW = PackShaderFamily("rendertype_entity_shadow", ENTITY.stride, variant("entity_shadow", ENTITY, MF, S0).stages())
    val BEAM = PackShaderFamily("rendertype_beacon_beam", BLOCK.stride, variant("beacon_beam__opaque", BLOCK, MF, S0).stages(false) + variant("beacon_beam__translucent", BLOCK, MF, S0).stages())
    val CRUMBLING = PackShaderFamily("rendertype_crumbling", BLOCK.stride, variant("crumbling", BLOCK, listOf(PackBlock.PROJECTION, PackBlock.TRANSFORMS, PackBlock.FOG), S0).stages())
    val PARTICLES = PackShaderFamily("particle", PARTICLE.stride, listOf("opaque", "translucent", "weather").flatMap { variant("particles_$it", PARTICLE, MF, S0, color = listOf(LIGHTMAP)).stages(it != "opaque") })
    val LIGHTNING = PackShaderFamily("rendertype_lightning", COLOR.stride, listOf("quads", "triangles").flatMap { variant("additive_visual_effect__$it", COLOR, MF, pass = ADDITIVE).stages() })
    val PORTAL = PackShaderFamily(
        "rendertype_end_portal", PLAIN.stride,
        listOf("end_portal" to 15, "end_gateway" to 16, "end_portal_gui" to 15).map { (name, layers) ->
            variant(name, PLAIN, MF, S0, OVERLAY, defines = mapOf("PORTAL_LAYERS" to "$layers"), required = if (name == "end_portal_gui") FIRST_USE else ALWAYS)
        },
    )
    val LEASH = PackShaderFamily("rendertype_leash", COLOR_LIGHT.stride, listOf(variant("leash", COLOR_LIGHT, MF, LIGHTMAP)))
    val LINES = PackShaderFamily(
        "rendertype_lines", LINE.stride,
        listOf("solid" to false, "solid_with_depth_bias" to true, "translucent" to false, "translucent_no_depth_write" to true).flatMap { (name, oit) -> variant("lines_$name", LINE, MF).stages(oit) },
    )
    val POSITION_COLOR = PackShaderFamily(
        "position_color", COLOR.stride,
        listOf(variant("sunrise_sunset", COLOR, M)) + listOf("quads", "triangle_fan").flatMap { variant("debug_primitive_$it", COLOR, M, required = FIRST_USE).stages() },
    )
    val POINTS = PackShaderFamily("debug_point", POINT.stride, variant("debug_primitive_points", POINT, M, required = FIRST_USE).stages(), fragment = "position_color")
    val WORLD_BORDER = PackShaderFamily("world_border", TEXTURE.stride, variant("world_border", TEXTURE, M, S0, pass = ADDITIVE).stages())
    val SKY = PackShaderFamily("sky", PLAIN.stride, listOf(variant("sky_disc", PLAIN, MF)))
    val SKY_OCCLUDER = PackShaderFamily("sky_occluder", NONE.stride, listOf(variant("sky_occluder", NONE, MF + PackBlock.SKY_OCCLUDER)))
    val CELESTIAL = PackShaderFamily("position_tex", TEXTURE.stride, listOf(variant("celestial", TEXTURE, M, S0)))
    val STARS = PackShaderFamily("stars", PLAIN.stride, listOf(variant("stars", PLAIN, M)))
    val TEXTURED = PackShaderFamily(
        "position_tex_color", TEXTURE_COLOR.stride,
        listOf("end_sky", "screen_effect").map { variant(it, TEXTURE_COLOR, M, S0) } +
            listOf("textured", "textured_premultiplied_alpha", "opaque_textured_background", "nausea_overlay", "vignette", "crosshair").map { variant("gui_$it", TEXTURE_COLOR, M, S0, pipelines = 2, required = FIRST_USE) },
    )
    val INTERFACE = PackShaderFamily("gui", COLOR.stride, listOf("gui", "gui_invert", "gui_text_highlight").map { variant(it, COLOR, M, pipelines = 2) })
    val CLOUDS = PackShaderFamily("clouds", NONE.stride, listOf("clouds" to true, "clouds_flat" to false).map { (name, fancy) -> variant(name, NONE, MF + PackBlock.CLOUDS, "CloudFaces") { it.fancyClouds == fancy } })
    val PANORAMA = PackShaderFamily("panorama", PLAIN.stride, listOf(variant("panorama", PLAIN, M, S0)))
    val OUTLINE = PackShaderFamily("rendertype_outline", BLOCK.stride, listOf("outline_cull", "outline_no_cull").map { PackShaderVariant(it, emptyMap(), BLOCK.inputs.take(3), M, listOf(S0)) })
    val WATER_MASK = PackShaderFamily("rendertype_water_mask", PLAIN.stride, listOf(variant("water_mask", PLAIN, M)))
    val SPRITE = PackShaderFamily("animate_sprite_blit", NONE.stride, listOf(variant("animate_sprite_blit", NONE, G + PackBlock.SPRITE, "Sprite")), vertex = "animate_sprite")
    val SPRITE_BLEND = PackShaderFamily("animate_sprite_interpolate", NONE.stride, listOf(variant("animate_sprite_interpolate", NONE, G + PackBlock.SPRITE, "CurrentSprite", "NextSprite")), vertex = "animate_sprite")

    private const val SCREEN = "screentriangle"
    private fun screen(name: String, vararg variants: PackShaderVariant) = PackShaderFamily(name, NONE.stride, variants.asList(), vertex = SCREEN)
    private fun pass(name: String, blocks: List<PackBlock>, vararg attachments: String) = screen(
        name, PackShaderVariant(name, PackShaderVariant.TRANSPARENT, emptyList(), blocks, emptyList(), attachments = attachments.toSet()),
    )

    val BLIT = screen("blit_screen", variant("entity_outline_blit", NONE, G, "InSampler"), variant("blit_sky", NONE, G, "InSampler"))
    val LIGHTMAPS = screen("lightmap", variant("lightmap", NONE, G + PackBlock.LIGHTMAP))
    val INTEGRATE_DEPTH = screen("integrate_depth", variant("integrate_depth", NONE, emptyList(), "InSampler"))
    val DEPTH_BOUNDS = pass("blit_depth_bounds", G, "DepthBoundsSampler")
    val DEPTH_BOUNDS_CULL = pass("oit_depth_bounds_cull", G + PackBlock.PROJECTION, "DepthBoundsSampler")
    val COMPOSITE = pass("oit_composite", G + PackBlock.PROJECTION, "DepthBoundsSampler", "AccumulateSampler", "Bins0", "Bins1")
    val CLOUD_BLIT = screen("blit_clouds", *variant("blit_clouds", NONE, emptyList(), "InSampler", "InDepthSampler") { it.transparency }.stages().toTypedArray())

    /** Those that the client draws with. The others are drawn with its own shaders, so that a pack is not refused for one of them. */
    val DRAWN = listOf(
        PackText.FAMILY, ENTITIES, ITEMS, GLINT, SHADOW, TERRAIN, BEAM, CRUMBLING, PARTICLES, LIGHTNING, PORTAL, LEASH, LINES, POSITION_COLOR, WORLD_BORDER, SKY,
        SKY_OCCLUDER, CELESTIAL, STARS, TEXTURED, CLOUDS, LIGHTMAPS, INTEGRATE_DEPTH,
    )
}
