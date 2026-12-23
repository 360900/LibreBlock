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

package org.libreblock.gui.rendering.chunk.entities.model

import org.libreblock.data.colors.DyeColors
import org.libreblock.data.registries.blocks.properties.ChestTypes
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.gui.rendering.textures.atlas.TextureAtlasType

object BlockEntityModelRegistry {
    val BANNER_PATTERNS = listOf(
        "base", "square_bottom_left", "square_bottom_right", "square_top_left", "square_top_right",
        "stripe_bottom", "stripe_top", "stripe_left", "stripe_right", "stripe_center", "stripe_middle",
        "stripe_downright", "stripe_downleft", "small_stripes", "cross", "straight_cross",
        "triangle_bottom", "triangle_top", "triangles_bottom", "triangles_top", "diagonal_left",
        "diagonal_up_right", "diagonal_up_left", "diagonal_right", "circle", "rhombus",
        "half_vertical", "half_horizontal", "half_vertical_right", "half_horizontal_bottom",
        "border", "curly_border", "gradient", "gradient_up", "bricks", "globe", "creeper", "skull",
        "flower", "mojang", "piglin", "flow", "guster",
    )

    val POT_PATTERNS = listOf(
        "angler", "archer", "arms_up", "blade", "brewer", "burn", "danger", "explorer", "flow", "friend",
        "guster", "heart", "heartbreak", "howl", "miner", "mourner", "plenty", "prize", "scrape", "sheaf",
        "shelter", "skull", "snort",
    )

    val BLANK_POT_SIDE = minecraft("entity/decorated_pot/decorated_pot_side")

    val SKULL_KINDS = listOf("skeleton", "wither_skeleton", "zombie", "creeper", "dragon", "piglin")

    private val GOLEM_OXIDATIONS = listOf("unaffected", "exposed", "weathered", "oxidized")
    private val GOLEM_POSES = listOf("standing", "running", "sitting", "star")

    fun chest(material: BlockEntityRenderLogic.ChestMaterial, type: ChestTypes): ResourceLocation =
        libreblock("block/entities/chest/${material.name.lowercase()}/${type.name.lowercase()}")

    fun shulker(color: DyeColors?): ResourceLocation =
        libreblock("block/entities/shulker/${color?.name?.lowercase() ?: "base"}")

    fun bannerBody(wall: Boolean) = libreblock("block/entities/banner/body_${if (wall) "wall" else "ground"}")

    fun bannerFlag(wall: Boolean, pattern: String) = bannerFlag(wall, BlockEntityRenderLogic.bannerPatternSprite(pattern))

    private fun bannerFlag(wall: Boolean, sprite: ResourceLocation) =
        ResourceLocation(sprite.namespace, "block/entities/banner/flag_${if (wall) "wall" else "ground"}/${sprite.path}")

    fun bannerFlagBase(wall: Boolean) = libreblock("block/entities/banner/flag_base_${if (wall) "wall" else "ground"}")

    fun bell() = libreblock("block/entities/bell")
    fun potBase() = libreblock("block/entities/pot/base")

    /** The model of a pot side with the pattern of an asset id, or blank. */
    fun potSide(pattern: String?, side: String) = potSide(pattern?.let { BlockEntityRenderLogic.potPatternSprite(it) } ?: BLANK_POT_SIDE, side)

    private fun potSide(sprite: ResourceLocation, side: String) = ResourceLocation(sprite.namespace, "block/entities/pot/side/$side/${sprite.path}")

    fun book() = libreblock("block/entities/book")
    fun conduitShell() = libreblock("block/entities/conduit/shell")
    fun conduitCage() = libreblock("block/entities/conduit/cage")
    fun conduitWind(vertical: Boolean = false) = libreblock("block/entities/conduit/wind${if (vertical) "_vertical" else ""}")
    fun conduitEye(open: Boolean) = libreblock("block/entities/conduit/eye_${if (open) "open" else "closed"}")
    fun skull(kind: String) = libreblock("block/entities/skull/$kind")
    fun playerHead(index: Int) = libreblock("block/entities/skull/player/$index")

    /** The default skin texture the player head model [index] is built with. */
    fun playerHeadTexture(index: Int) = "entity/player/${if (index < 9) "slim" else "wide"}/${arrayOf("alex", "ari", "efe", "kai", "makena", "noor", "steve", "sunny", "zuri")[index % 9]}"
    fun shield() = libreblock("block/entities/shield")
    fun golem(pose: String, oxidation: String) = libreblock("block/entities/copper_golem/${oxidation}/${pose}")

    fun poseDefinition(pose: String, oxidation: String) =
        org.libreblock.gui.rendering.chunk.entities.model.BlockEntityModels.copperGolem(pose, BlockEntityRenderLogic.golemTexture(oxidation))

    fun register(loader: ModelLoader) {
        val skeletal = loader.skeletal

        for (material in BlockEntityRenderLogic.ChestMaterial.entries) {
            for (type in ChestTypes.entries) {
                if (material == BlockEntityRenderLogic.ChestMaterial.ENDER && type != ChestTypes.SINGLE) continue
                val sprite = BlockEntityRenderLogic.chestSprite(material, type)
                skeletal.register(chest(material, type), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityRenderLogic.chestModel(type), sprite)))
            }
        }

        skeletal.register(shulker(null), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.SHULKER, "entity/shulker/shulker")))
        for (color in DyeColors) {
            skeletal.register(shulker(color), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.SHULKER, "entity/shulker/shulker_${color.name.lowercase()}")))
        }

        skeletal.register(bannerBody(false), SkeletalModelBuilder.build(BlockEntityModels.BANNER_STANDING))
        skeletal.register(bannerBody(true), SkeletalModelBuilder.build(BlockEntityModels.BANNER_WALL))
        skeletal.register(bannerFlagBase(false), SkeletalModelBuilder.build(BlockEntityModels.BANNER_FLAG_STANDING))
        skeletal.register(bannerFlagBase(true), SkeletalModelBuilder.build(BlockEntityModels.BANNER_FLAG_WALL))
        val bannerSprites = BANNER_PATTERNS.mapTo(linkedSetOf()) { BlockEntityRenderLogic.bannerPatternSprite(it) }
        loader.context.textures.atlases?.get(TextureAtlasType.BANNER_PATTERNS)?.sprites?.keys?.filterTo(bannerSprites) { it.path.startsWith("entity/banner/") }
        for (sprite in bannerSprites) {
            val texture = loader.context.textures.static.sprite(TextureAtlasType.BANNER_PATTERNS, sprite)
            val override = mapOf(sprite to texture)
            skeletal.register(bannerFlag(false, sprite), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.BANNER_FLAG_STANDING, sprite)), override)
            skeletal.register(bannerFlag(true, sprite), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.BANNER_FLAG_WALL, sprite)), override)
        }

        skeletal.register(bell(), SkeletalModelBuilder.build(BlockEntityModels.BELL))
        skeletal.register(potBase(), SkeletalModelBuilder.build(BlockEntityModels.POT_BASE))
        val potSprites = POT_PATTERNS.mapTo(linkedSetOf(BLANK_POT_SIDE)) { BlockEntityRenderLogic.potPatternSprite("${it}_pottery_pattern") }
        loader.context.textures.atlases?.get(TextureAtlasType.DECORATED_POT)?.sprites?.keys?.filterTo(potSprites) { it.path.startsWith("entity/decorated_pot/") }
        for ((side, model) in listOf("front" to BlockEntityModels.POT_FRONT, "back" to BlockEntityModels.POT_BACK, "left" to BlockEntityModels.POT_LEFT, "right" to BlockEntityModels.POT_RIGHT)) {
            for (sprite in potSprites) skeletal.register(potSide(sprite, side), SkeletalModelBuilder.build(BlockEntityModels.retexture(model, sprite)))
        }

        skeletal.register(book(), SkeletalModelBuilder.build(BlockEntityModels.BOOK))
        loader.context.textures.static.standalone(BlockEntityModels.BOOK_TEXTURE)
        skeletal.register(conduitShell(), SkeletalModelBuilder.build(BlockEntityModels.CONDUIT_SHELL))
        skeletal.register(conduitCage(), SkeletalModelBuilder.build(BlockEntityModels.CONDUIT_CAGE))
        skeletal.register(conduitWind(false), SkeletalModelBuilder.build(BlockEntityModels.CONDUIT_WIND))
        skeletal.register(conduitWind(true), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.CONDUIT_WIND, "entity/conduit/wind_vertical")))
        skeletal.register(conduitEye(true), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.CONDUIT_EYE, "entity/conduit/open_eye")))
        skeletal.register(conduitEye(false), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.CONDUIT_EYE, "entity/conduit/closed_eye")))

        val skullTextures = mapOf(
            "skeleton" to "entity/skeleton/skeleton",
            "wither_skeleton" to "entity/skeleton/wither_skeleton",
            "creeper" to "entity/creeper/creeper",
        )
        for (kind in SKULL_KINDS) {
            val model = when (kind) {
                "dragon" -> BlockEntityModels.DRAGON_HEAD
                "piglin" -> BlockEntityModels.PIGLIN_HEAD
                "zombie" -> BlockEntityModels.retexture(BlockEntityModels.HUMANOID_HEAD, "entity/zombie/zombie")
                else -> BlockEntityModels.retexture(BlockEntityModels.SKULL, skullTextures[kind]!!)
            }
            skeletal.register(skull(kind), SkeletalModelBuilder.build(model))
        }
        for (index in 0 until 18) {
            skeletal.register(playerHead(index), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.HUMANOID_HEAD, playerHeadTexture(index))))
        }

        skeletal.register(shield(), SkeletalModelBuilder.build(BlockEntityModels.SHIELD))
        for (pattern in BANNER_PATTERNS) {
            skeletal.register(libreblock("block/entities/shield/pattern/$pattern"), SkeletalModelBuilder.build(BlockEntityModels.retexture(BlockEntityModels.SHIELD, "entity/shield/$pattern")))
        }

        for (oxidation in GOLEM_OXIDATIONS) {
            val texture = BlockEntityRenderLogic.golemTexture(oxidation)
            for (pose in GOLEM_POSES) {
                skeletal.register(golem(pose, oxidation), SkeletalModelBuilder.build(BlockEntityModels.copperGolem(pose, texture)))
            }
        }
    }
}
