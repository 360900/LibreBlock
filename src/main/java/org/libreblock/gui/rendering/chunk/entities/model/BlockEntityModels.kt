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

import de.bixilon.kmath.vec.vec2.i.Vec2i
import de.bixilon.kmath.vec.vec3.f.Vec3f
import org.libreblock.data.direction.Directions
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation

/** Models of rendering/block-entity-models, in model pixels. */
object BlockEntityModels {
    private val ALL = Directions.VALUES.toSet()
    private val NO_EAST = ALL - Directions.EAST
    private val NO_WEST = ALL - Directions.WEST

    private fun cube(
        texture: String,
        resolution: Vec2i,
        u: Int,
        v: Int,
        from: Vec3f,
        size: Vec3f,
        faces: Set<Directions> = ALL,
        inflate: Float = 0.0f,
        mirror: Boolean = false,
    ) = ModelCube(minecraft(texture), resolution, Vec2i(u, v), from, size, inflate, mirror, faces)

    private val CHEST_RESOLUTION = Vec2i(64, 64)

    private fun chestBottom(faces: Set<Directions>, from: Vec3f, size: Vec3f) =
        ModelPart(cubes = listOf(cube("entity/chest/normal", CHEST_RESOLUTION, 0, 19, from, size, faces)))

    private fun chestLid(faces: Set<Directions>, from: Vec3f, size: Vec3f, lockFrom: Vec3f, lockSize: Vec3f) =
        ModelPart(
            pivot = Vec3f(0.0f, 9.0f, 1.0f),
            cubes = listOf(cube("entity/chest/normal", CHEST_RESOLUTION, 0, 0, from, size, faces)),
            children = mapOf(
                "lock" to ModelPart(
                    cubes = listOf(cube("entity/chest/normal", CHEST_RESOLUTION, 0, 0, lockFrom, lockSize, faces)),
                ),
            ),
        )

    val CHEST_SINGLE = BlockEntityModel(
        mapOf(
            "bottom" to chestBottom(ALL, Vec3f(1.0f, 0.0f, 1.0f), Vec3f(14.0f, 10.0f, 14.0f)),
            "lid" to chestLid(ALL, Vec3f(1.0f, 0.0f, 0.0f), Vec3f(14.0f, 5.0f, 14.0f), Vec3f(7.0f, -2.0f, 14.0f), Vec3f(2.0f, 4.0f, 1.0f)),
        ),
    )

    val CHEST_RIGHT = BlockEntityModel(
        mapOf(
            "bottom" to chestBottom(NO_EAST, Vec3f(1.0f, 0.0f, 1.0f), Vec3f(15.0f, 10.0f, 14.0f)),
            "lid" to chestLid(NO_EAST, Vec3f(1.0f, 0.0f, 0.0f), Vec3f(15.0f, 5.0f, 14.0f), Vec3f(15.0f, -2.0f, 14.0f), Vec3f(1.0f, 4.0f, 1.0f)),
        ),
    )

    val CHEST_LEFT = BlockEntityModel(
        mapOf(
            "bottom" to chestBottom(NO_WEST, Vec3f(0.0f, 0.0f, 1.0f), Vec3f(15.0f, 10.0f, 14.0f)),
            "lid" to chestLid(NO_WEST, Vec3f(0.0f, 0.0f, 0.0f), Vec3f(15.0f, 5.0f, 14.0f), Vec3f(0.0f, -2.0f, 14.0f), Vec3f(1.0f, 4.0f, 1.0f)),
        ),
    )

    private val SHULKER_RESOLUTION = Vec2i(64, 64)
    val SHULKER = BlockEntityModel(
        mapOf(
            "lid" to ModelPart(
                pivot = Vec3f(0.0f, 24.0f, 0.0f),
                cubes = listOf(cube("entity/shulker/shulker", SHULKER_RESOLUTION, 0, 0, Vec3f(-8.0f, -16.0f, -8.0f), Vec3f(16.0f, 12.0f, 16.0f))),
            ),
            "base" to ModelPart(
                pivot = Vec3f(0.0f, 24.0f, 0.0f),
                cubes = listOf(cube("entity/shulker/shulker", SHULKER_RESOLUTION, 0, 28, Vec3f(-8.0f, -8.0f, -8.0f), Vec3f(16.0f, 8.0f, 16.0f))),
            ),
        ),
    )

    private val BANNER_RESOLUTION = Vec2i(64, 64)
    val BANNER_STANDING = BlockEntityModel(
        mapOf(
            "body" to ModelPart(
                cubes = listOf(
                    cube("entity/banner/banner_base", BANNER_RESOLUTION, 44, 0, Vec3f(-1.0f, -42.0f, -1.0f), Vec3f(2.0f, 42.0f, 2.0f)),
                    cube("entity/banner/banner_base", BANNER_RESOLUTION, 0, 42, Vec3f(-10.0f, -44.0f, -1.0f), Vec3f(20.0f, 2.0f, 2.0f)),
                ),
            ),
        ),
    )

    val BANNER_WALL = BlockEntityModel(
        mapOf(
            "body" to ModelPart(
                cubes = listOf(
                    cube("entity/banner/banner_base", BANNER_RESOLUTION, 0, 42, Vec3f(-10.0f, -20.5f, 9.5f), Vec3f(20.0f, 2.0f, 2.0f)),
                ),
            ),
        ),
    )

    val BANNER_FLAG_STANDING = BlockEntityModel(
        mapOf(
            "flag" to ModelPart(
                pivot = Vec3f(0.0f, -44.0f, 0.0f),
                cubes = listOf(cube("entity/banner/banner_base", BANNER_RESOLUTION, 0, 0, Vec3f(-10.0f, 0.0f, -2.0f), Vec3f(20.0f, 40.0f, 1.0f))),
            ),
        ),
    )

    val BANNER_FLAG_WALL = BlockEntityModel(
        mapOf(
            "flag" to ModelPart(
                pivot = Vec3f(0.0f, -20.5f, 10.5f),
                cubes = listOf(cube("entity/banner/banner_base", BANNER_RESOLUTION, 0, 0, Vec3f(-10.0f, 0.0f, -2.0f), Vec3f(20.0f, 40.0f, 1.0f))),
            ),
        ),
    )

    private val BELL_RESOLUTION = Vec2i(32, 32)
    val BELL = BlockEntityModel(
        mapOf(
            "body" to ModelPart(
                pivot = Vec3f(8.0f, 12.0f, 8.0f),
                cubes = listOf(cube("entity/bell/bell_body", BELL_RESOLUTION, 0, 0, Vec3f(-3.0f, -6.0f, -3.0f), Vec3f(6.0f, 7.0f, 6.0f))),
                children = mapOf(
                    "base" to ModelPart(
                        pivot = Vec3f(-8.0f, -12.0f, -8.0f),
                        cubes = listOf(cube("entity/bell/bell_body", BELL_RESOLUTION, 0, 13, Vec3f(4.0f, 4.0f, 4.0f), Vec3f(8.0f, 2.0f, 8.0f))),
                    ),
                ),
            ),
        ),
    )

    private val POT_BASE_RESOLUTION = Vec2i(32, 32)
    private val POT_SIDE_RESOLUTION = Vec2i(16, 16)
    val POT_BASE = BlockEntityModel(
        mapOf(
            "neck" to ModelPart(
                pivot = Vec3f(0.0f, 37.0f, 16.0f),
                rotation = Vec3f(kotlin.math.PI.toFloat(), 0.0f, 0.0f),
                cubes = listOf(
                    cube("entity/decorated_pot/decorated_pot_base", POT_BASE_RESOLUTION, 0, 0, Vec3f(4.0f, 17.0f, 4.0f), Vec3f(8.0f, 3.0f, 8.0f), inflate = -0.1f),
                    cube("entity/decorated_pot/decorated_pot_base", POT_BASE_RESOLUTION, 0, 5, Vec3f(5.0f, 20.0f, 5.0f), Vec3f(6.0f, 1.0f, 6.0f), inflate = 0.2f),
                ),
            ),
            "top" to ModelPart(
                pivot = Vec3f(1.0f, 16.0f, 1.0f),
                cubes = listOf(cube("entity/decorated_pot/decorated_pot_base", POT_BASE_RESOLUTION, -14, 13, Vec3f(0.0f, 0.0f, 0.0f), Vec3f(14.0f, 0.0f, 14.0f))),
            ),
            "bottom" to ModelPart(
                pivot = Vec3f(1.0f, 0.0f, 1.0f),
                cubes = listOf(cube("entity/decorated_pot/decorated_pot_base", POT_BASE_RESOLUTION, -14, 13, Vec3f(0.0f, 0.0f, 0.0f), Vec3f(14.0f, 0.0f, 14.0f))),
            ),
        ),
    )

    fun potSide(texture: String, pivot: Vec3f, rotation: Vec3f) = BlockEntityModel(
        mapOf(
            "side" to ModelPart(
                pivot = pivot,
                rotation = rotation,
                cubes = listOf(cube(texture, POT_SIDE_RESOLUTION, 1, 0, Vec3f(0.0f, 0.0f, 0.0f), Vec3f(14.0f, 16.0f, 0.0f), setOf(Directions.NORTH))),
            ),
        ),
    )

    val POT_FRONT = potSide("entity/decorated_pot/decorated_pot_side", Vec3f(1.0f, 16.0f, 15.0f), Vec3f(kotlin.math.PI.toFloat(), 0.0f, 0.0f))
    val POT_BACK = potSide("entity/decorated_pot/decorated_pot_side", Vec3f(15.0f, 16.0f, 1.0f), Vec3f(0.0f, 0.0f, kotlin.math.PI.toFloat()))
    val POT_LEFT = potSide("entity/decorated_pot/decorated_pot_side", Vec3f(1.0f, 16.0f, 1.0f), Vec3f(0.0f, -kotlin.math.PI.toFloat() / 2, kotlin.math.PI.toFloat()))
    val POT_RIGHT = potSide("entity/decorated_pot/decorated_pot_side", Vec3f(15.0f, 16.0f, 15.0f), Vec3f(0.0f, kotlin.math.PI.toFloat() / 2, kotlin.math.PI.toFloat()))

    private val BOOK_RESOLUTION = Vec2i(64, 32)

    /** The plain image the enchanting screen draws its book with, apart from the blocks atlas sprite of the placed books. */
    val BOOK_TEXTURE = minecraft("textures/entity/enchantment/enchanting_table_book.png")
    val BOOK = BlockEntityModel(
        mapOf(
            "left_lid" to ModelPart(
                pivot = Vec3f(0.0f, 0.0f, -1.0f),
                cubes = listOf(cube("entity/enchantment/enchanting_table_book", BOOK_RESOLUTION, 0, 0, Vec3f(-6.0f, -5.0f, -0.005f), Vec3f(6.0f, 10.0f, 0.005f))),
            ),
            "right_lid" to ModelPart(
                pivot = Vec3f(0.0f, 0.0f, 1.0f),
                cubes = listOf(cube("entity/enchantment/enchanting_table_book", BOOK_RESOLUTION, 16, 0, Vec3f(0.0f, -5.0f, -0.005f), Vec3f(6.0f, 10.0f, 0.005f))),
            ),
            "seam" to ModelPart(
                rotation = Vec3f(0.0f, kotlin.math.PI.toFloat() / 2, 0.0f),
                cubes = listOf(cube("entity/enchantment/enchanting_table_book", BOOK_RESOLUTION, 12, 0, Vec3f(-1.0f, -5.0f, 0.0f), Vec3f(2.0f, 10.0f, 0.005f))),
            ),
            "left_pages" to ModelPart(
                cubes = listOf(cube("entity/enchantment/enchanting_table_book", BOOK_RESOLUTION, 0, 10, Vec3f(0.0f, -4.0f, -0.99f), Vec3f(5.0f, 8.0f, 1.0f))),
            ),
            "right_pages" to ModelPart(
                cubes = listOf(cube("entity/enchantment/enchanting_table_book", BOOK_RESOLUTION, 12, 10, Vec3f(0.0f, -4.0f, -0.01f), Vec3f(5.0f, 8.0f, 1.0f))),
            ),
            "flip1" to ModelPart(
                cubes = listOf(cube("entity/enchantment/enchanting_table_book", BOOK_RESOLUTION, 24, 10, Vec3f(0.0f, -4.0f, 0.0f), Vec3f(5.0f, 8.0f, 0.005f))),
            ),
            "flip2" to ModelPart(
                cubes = listOf(cube("entity/enchantment/enchanting_table_book", BOOK_RESOLUTION, 24, 10, Vec3f(0.0f, -4.0f, 0.0f), Vec3f(5.0f, 8.0f, 0.005f))),
            ),
        ),
    )

    private val CONDUIT_RESOLUTION = Vec2i(32, 16)
    private val WIND_RESOLUTION = Vec2i(64, 32)
    val CONDUIT_SHELL = BlockEntityModel(
        mapOf("shell" to ModelPart(cubes = listOf(cube("entity/conduit/base", CONDUIT_RESOLUTION, 0, 0, Vec3f(-3.0f, -3.0f, -3.0f), Vec3f(6.0f, 6.0f, 6.0f))))),
    )
    val CONDUIT_CAGE = BlockEntityModel(
        mapOf("shell" to ModelPart(cubes = listOf(cube("entity/conduit/cage", CONDUIT_RESOLUTION, 0, 0, Vec3f(-4.0f, -4.0f, -4.0f), Vec3f(8.0f, 8.0f, 8.0f))))),
    )
    val CONDUIT_WIND = BlockEntityModel(
        mapOf("wind" to ModelPart(cubes = listOf(cube("entity/conduit/wind", WIND_RESOLUTION, 0, 0, Vec3f(-8.0f, -8.0f, -8.0f), Vec3f(16.0f, 16.0f, 16.0f))))),
    )
    val CONDUIT_EYE = BlockEntityModel(
        mapOf("eye" to ModelPart(cubes = listOf(cube("entity/conduit/open_eye", Vec2i(16, 16), 0, 0, Vec3f(-4.0f, -4.0f, 0.0f), Vec3f(8.0f, 8.0f, 0.0f), inflate = 0.01f)))),
    )

    private val SKULL_RESOLUTION = Vec2i(64, 32)
    val SKULL = BlockEntityModel(
        mapOf("head" to ModelPart(cubes = listOf(cube("entity/skeleton/skeleton", SKULL_RESOLUTION, 0, 0, Vec3f(-4.0f, -8.0f, -4.0f), Vec3f(8.0f, 8.0f, 8.0f))))),
    )
    val HUMANOID_HEAD = BlockEntityModel(
        mapOf(
            "head" to ModelPart(
                cubes = listOf(cube("entity/player/slim/steve", Vec2i(64, 64), 0, 0, Vec3f(-4.0f, -8.0f, -4.0f), Vec3f(8.0f, 8.0f, 8.0f))),
                children = mapOf("hat" to ModelPart(cubes = listOf(cube("entity/player/slim/steve", Vec2i(64, 64), 32, 0, Vec3f(-4.0f, -8.0f, -4.0f), Vec3f(8.0f, 8.0f, 8.0f), inflate = 0.25f)))),
            ),
        ),
    )

    private val SHIELD_RESOLUTION = Vec2i(64, 64)
    val SHIELD = BlockEntityModel(
        mapOf(
            "plate" to ModelPart(cubes = listOf(cube("entity/shield/shield_base_nopattern", SHIELD_RESOLUTION, 0, 0, Vec3f(-6.0f, -11.0f, -2.0f), Vec3f(12.0f, 22.0f, 1.0f)))),
            "handle" to ModelPart(cubes = listOf(cube("entity/shield/shield_base_nopattern", SHIELD_RESOLUTION, 26, 0, Vec3f(-1.0f, -3.0f, -1.0f), Vec3f(2.0f, 6.0f, 6.0f)))),
        ),
    )

    private const val TRIDENT_TEXTURE = "entity/trident/trident"
    private val TRIDENT_RESOLUTION = Vec2i(32, 32)

    /** The trident of rendering/entity-models (Trident), for the `minecraft:trident` special item model. */
    val TRIDENT = BlockEntityModel(
        mapOf(
            "pole" to ModelPart(
                cubes = listOf(cube(TRIDENT_TEXTURE, TRIDENT_RESOLUTION, 0, 6, Vec3f(-0.5f, 2.0f, -0.5f), Vec3f(1.0f, 25.0f, 1.0f))),
                children = mapOf(
                    "base" to ModelPart(cubes = listOf(cube(TRIDENT_TEXTURE, TRIDENT_RESOLUTION, 4, 0, Vec3f(-1.5f, 0.0f, -0.5f), Vec3f(3.0f, 2.0f, 1.0f)))),
                    "left_spike" to ModelPart(cubes = listOf(cube(TRIDENT_TEXTURE, TRIDENT_RESOLUTION, 4, 3, Vec3f(-2.5f, -3.0f, -0.5f), Vec3f(1.0f, 4.0f, 1.0f)))),
                    "middle_spike" to ModelPart(cubes = listOf(cube(TRIDENT_TEXTURE, TRIDENT_RESOLUTION, 0, 0, Vec3f(-0.5f, -4.0f, -0.5f), Vec3f(1.0f, 4.0f, 1.0f)))),
                    "right_spike" to ModelPart(cubes = listOf(cube(TRIDENT_TEXTURE, TRIDENT_RESOLUTION, 4, 3, Vec3f(1.5f, -3.0f, -0.5f), Vec3f(1.0f, 4.0f, 1.0f), mirror = true))),
                ),
            ),
        ),
    )


    private val DRAGON_RESOLUTION = Vec2i(256, 256)
    val DRAGON_HEAD = BlockEntityModel(
        mapOf(
            "head" to ModelPart(
                pivot = Vec3f(0.0f, -7.986666f * 0.75f, 0.0f),
                scale = Vec3f(0.75f),
                cubes = listOf(
                    cube("entity/enderdragon/dragon", DRAGON_RESOLUTION, 176, 44, Vec3f(-6.0f, -1.0f, -24.0f), Vec3f(12.0f, 5.0f, 16.0f)),
                    cube("entity/enderdragon/dragon", DRAGON_RESOLUTION, 112, 30, Vec3f(-8.0f, -8.0f, -10.0f), Vec3f(16.0f, 16.0f, 16.0f)),
                    cube("entity/enderdragon/dragon", DRAGON_RESOLUTION, 0, 0, Vec3f(-5.0f, -12.0f, -4.0f), Vec3f(2.0f, 4.0f, 6.0f), mirror = true),
                    cube("entity/enderdragon/dragon", DRAGON_RESOLUTION, 112, 0, Vec3f(-5.0f, -3.0f, -22.0f), Vec3f(2.0f, 2.0f, 4.0f), mirror = true),
                    cube("entity/enderdragon/dragon", DRAGON_RESOLUTION, 0, 0, Vec3f(3.0f, -12.0f, -4.0f), Vec3f(2.0f, 4.0f, 6.0f)),
                    cube("entity/enderdragon/dragon", DRAGON_RESOLUTION, 112, 0, Vec3f(3.0f, -3.0f, -22.0f), Vec3f(2.0f, 2.0f, 4.0f)),
                ),
                children = mapOf(
                    "jaw" to ModelPart(
                        pivot = Vec3f(0.0f, 4.0f, -8.0f),
                        cubes = listOf(cube("entity/enderdragon/dragon", DRAGON_RESOLUTION, 176, 65, Vec3f(-6.0f, 0.0f, -16.0f), Vec3f(12.0f, 4.0f, 16.0f))),
                    ),
                ),
            ),
        ),
    )

    private val PIGLIN_RESOLUTION = Vec2i(64, 64)
    val PIGLIN_HEAD = BlockEntityModel(
        mapOf(
            "head" to ModelPart(
                cubes = listOf(
                    cube("entity/piglin/piglin", PIGLIN_RESOLUTION, 0, 0, Vec3f(-5.0f, -8.0f, -4.0f), Vec3f(10.0f, 8.0f, 8.0f)),
                    cube("entity/piglin/piglin", PIGLIN_RESOLUTION, 31, 1, Vec3f(-2.0f, -4.0f, -5.0f), Vec3f(4.0f, 4.0f, 1.0f)),
                    cube("entity/piglin/piglin", PIGLIN_RESOLUTION, 2, 4, Vec3f(2.0f, -2.0f, -5.0f), Vec3f(1.0f, 2.0f, 1.0f)),
                    cube("entity/piglin/piglin", PIGLIN_RESOLUTION, 2, 0, Vec3f(-3.0f, -2.0f, -5.0f), Vec3f(1.0f, 2.0f, 1.0f)),
                ),
                children = mapOf(
                    "left_ear" to ModelPart(
                        pivot = Vec3f(4.5f, -6.0f, 0.0f),
                        rotation = Vec3f(0.0f, 0.0f, -kotlin.math.PI.toFloat() / 6),
                        cubes = listOf(cube("entity/piglin/piglin", PIGLIN_RESOLUTION, 51, 6, Vec3f(0.0f, 0.0f, -2.0f), Vec3f(1.0f, 5.0f, 4.0f))),
                    ),
                    "right_ear" to ModelPart(
                        pivot = Vec3f(-4.5f, -6.0f, 0.0f),
                        rotation = Vec3f(0.0f, 0.0f, kotlin.math.PI.toFloat() / 6),
                        cubes = listOf(cube("entity/piglin/piglin", PIGLIN_RESOLUTION, 39, 6, Vec3f(-1.0f, 0.0f, -2.0f), Vec3f(1.0f, 5.0f, 4.0f))),
                    ),
                ),
            ),
        ),
    )

    private val COPPER_GOLEM_RESOLUTION = Vec2i(64, 64)
    private fun golemCube(texture: String, u: Int, v: Int, from: Vec3f, size: Vec3f, inflate: Float = 0.0f) =
        cube(texture, COPPER_GOLEM_RESOLUTION, u, v, from, size, inflate = inflate)

    fun copperGolemStanding(texture: String) = BlockEntityModel(
        mapOf(
            "root" to ModelPart(
                rotation = Vec3f(0.0f, 0.0f, kotlin.math.PI.toFloat()),
                children = mapOf(
                    "body" to ModelPart(
                        pivot = Vec3f(0.0f, -5.0f, 0.0f),
                        cubes = listOf(golemCube(texture, 0, 15, Vec3f(-4.0f, -6.0f, -3.0f), Vec3f(8.0f, 6.0f, 6.0f))),
                        children = mapOf(
                            "head" to ModelPart(
                                pivot = Vec3f(0.0f, -6.0f, 0.0f),
                                cubes = listOf(
                                    golemCube(texture, 0, 0, Vec3f(-4.0f, -5.0f, -5.0f), Vec3f(8.0f, 5.0f, 10.0f), 0.015f),
                                    golemCube(texture, 56, 0, Vec3f(-1.0f, -2.0f, -6.0f), Vec3f(2.0f, 3.0f, 2.0f)),
                                    golemCube(texture, 37, 8, Vec3f(-1.0f, -9.0f, -1.0f), Vec3f(2.0f, 4.0f, 2.0f), -0.015f),
                                    golemCube(texture, 37, 0, Vec3f(-2.0f, -13.0f, -2.0f), Vec3f(4.0f, 4.0f, 4.0f), -0.015f),
                                ),
                            ),
                            "right_arm" to ModelPart(pivot = Vec3f(-4.0f, -6.0f, 0.0f), cubes = listOf(golemCube(texture, 36, 16, Vec3f(-3.0f, -1.0f, -2.0f), Vec3f(3.0f, 10.0f, 4.0f)))),
                            "left_arm" to ModelPart(pivot = Vec3f(4.0f, -6.0f, 0.0f), cubes = listOf(golemCube(texture, 50, 16, Vec3f(0.0f, -1.0f, -2.0f), Vec3f(3.0f, 10.0f, 4.0f)))),
                        ),
                    ),
                    "right_leg" to ModelPart(pivot = Vec3f(0.0f, -5.0f, 0.0f), cubes = listOf(golemCube(texture, 0, 27, Vec3f(-4.0f, 0.0f, -2.0f), Vec3f(4.0f, 5.0f, 4.0f)))),
                    "left_leg" to ModelPart(pivot = Vec3f(0.0f, -5.0f, 0.0f), cubes = listOf(golemCube(texture, 16, 27, Vec3f(0.0f, 0.0f, -2.0f), Vec3f(4.0f, 5.0f, 4.0f)))),
                ),
            ),
        ),
    )

    fun copperGolemRunning(texture: String) = BlockEntityModel(
        mapOf(
            "root" to ModelPart(
                rotation = Vec3f(0.0f, 0.0f, kotlin.math.PI.toFloat()),
                children = mapOf(
                    "body" to ModelPart(
                        pivot = Vec3f(-1.064f, -5.0f, 0.0f),
                        children = mapOf(
                            "body_mass" to ModelPart(
                                pivot = Vec3f(1.1f, 0.1f, 0.7f),
                                rotation = Vec3f(0.1204f, -0.0064f, -0.0779f),
                                cubes = listOf(golemCube(texture, 0, 15, Vec3f(-4.02f, -6.116f, -3.5f), Vec3f(8.0f, 6.0f, 6.0f))),
                            ),
                            "head" to ModelPart(
                                pivot = Vec3f(0.7f, -5.6f, -1.8f),
                                cubes = listOf(
                                    golemCube(texture, 0, 0, Vec3f(-4.0f, -5.1f, -5.0f), Vec3f(8.0f, 5.0f, 10.0f)),
                                    golemCube(texture, 56, 0, Vec3f(-1.02f, -2.1f, -6.0f), Vec3f(2.0f, 3.0f, 2.0f)),
                                    golemCube(texture, 37, 8, Vec3f(-1.02f, -9.1f, -1.0f), Vec3f(2.0f, 4.0f, 2.0f), -0.015f),
                                    golemCube(texture, 37, 0, Vec3f(-2.0f, -13.1f, -2.0f), Vec3f(4.0f, 4.0f, 4.0f), -0.015f),
                                ),
                            ),
                            "right_arm" to ModelPart(
                                pivot = Vec3f(-4.0f, -6.0f, 0.0f),
                                children = mapOf(
                                    "arm" to ModelPart(
                                        pivot = Vec3f(0.7f, -0.248f, -1.62f),
                                        rotation = Vec3f(1.0036f, 0.0f, 0.0f),
                                        cubes = listOf(golemCube(texture, 36, 16, Vec3f(-3.052f, -1.11f, -2.036f), Vec3f(3.0f, 10.0f, 4.0f))),
                                    ),
                                ),
                            ),
                            "left_arm" to ModelPart(
                                pivot = Vec3f(4.0f, -6.0f, 0.0f),
                                children = mapOf(
                                    "arm" to ModelPart(
                                        pivot = Vec3f(0.732f, 0.0f, 0.0f),
                                        rotation = Vec3f(-0.8715f, -0.0535f, -0.0449f),
                                        cubes = listOf(golemCube(texture, 50, 16, Vec3f(0.032f, -1.1f, -2.0f), Vec3f(3.0f, 10.0f, 4.0f))),
                                    ),
                                ),
                            ),
                        ),
                    ),
                    "right_leg" to ModelPart(
                        pivot = Vec3f(-3.064f, -5.0f, 0.0f),
                        children = mapOf(
                            "leg" to ModelPart(
                                pivot = Vec3f(1.048f, 0.0f, -0.9f),
                                rotation = Vec3f(-0.8727f, 0.0f, 0.0f),
                                cubes = listOf(golemCube(texture, 0, 27, Vec3f(-1.856f, -0.1f, -1.09f), Vec3f(4.0f, 5.0f, 4.0f))),
                            ),
                        ),
                    ),
                    "left_leg" to ModelPart(
                        pivot = Vec3f(0.936f, -5.0f, 0.0f),
                        children = mapOf(
                            "leg" to ModelPart(
                                pivot = Vec3f(1.0f, 0.0f, 0.0f),
                                rotation = Vec3f(0.7854f, 0.0f, 0.0f),
                                cubes = listOf(golemCube(texture, 16, 27, Vec3f(-2.088f, -0.1f, -2.0f), Vec3f(4.0f, 5.0f, 4.0f))),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    fun copperGolemSitting(texture: String) = BlockEntityModel(
        mapOf(
            "root" to ModelPart(
                rotation = Vec3f(0.0f, 0.0f, kotlin.math.PI.toFloat()),
                children = mapOf(
                    "body" to ModelPart(
                        pivot = Vec3f(0.0f, -3.0f, 2.325f),
                        cubes = listOf(
                            golemCube(texture, 3, 19, Vec3f(-3.0f, -4.0f, -4.525f), Vec3f(6.0f, 1.0f, 6.0f)),
                            golemCube(texture, 0, 15, Vec3f(-4.0f, -3.0f, -3.525f), Vec3f(8.0f, 6.0f, 6.0f)),
                        ),
                        children = mapOf(
                            "body_child" to ModelPart(
                                pivot = Vec3f(0.0f, -1.0f, -4.325f),
                                rotation = Vec3f(0.0f, 0.0f, -3.1416f),
                                cubes = listOf(golemCube(texture, 3, 18, Vec3f(-4.0f, -3.0f, -2.2f), Vec3f(8.0f, 6.0f, 3.0f))),
                            ),
                            "head" to ModelPart(
                                pivot = Vec3f(0.0f, -6.0f, -0.2f),
                                cubes = listOf(
                                    golemCube(texture, 37, 8, Vec3f(-1.0f, -7.0f, -3.3f), Vec3f(2.0f, 4.0f, 2.0f), -0.015f),
                                    golemCube(texture, 37, 0, Vec3f(-2.0f, -11.0f, -4.3f), Vec3f(4.0f, 4.0f, 4.0f), -0.015f),
                                    golemCube(texture, 0, 0, Vec3f(-4.0f, -3.0f, -7.325f), Vec3f(8.0f, 5.0f, 10.0f)),
                                    golemCube(texture, 56, 0, Vec3f(-1.0f, 0.0f, -8.325f), Vec3f(2.0f, 3.0f, 2.0f)),
                                ),
                            ),
                            "right_arm" to ModelPart(
                                pivot = Vec3f(-4.0f, -5.6f, -1.8f),
                                rotation = Vec3f(0.4363f, 0.0f, 0.0f),
                                children = mapOf(
                                    "arm" to ModelPart(
                                        pivot = Vec3f(0.0f, 0.0893f, 0.1198f),
                                        rotation = Vec3f(-1.0472f, 0.0f, 0.0f),
                                        cubes = listOf(golemCube(texture, 36, 16, Vec3f(-3.075f, -0.9733f, -1.9966f), Vec3f(3.0f, 10.0f, 4.0f))),
                                    ),
                                ),
                            ),
                            "left_arm" to ModelPart(
                                pivot = Vec3f(4.0f, -5.6f, -1.7f),
                                rotation = Vec3f(0.4363f, 0.0f, 0.0f),
                                children = mapOf(
                                    "arm" to ModelPart(
                                        pivot = Vec3f(0.0f, -0.0015f, -0.0808f),
                                        rotation = Vec3f(-1.0472f, 0.0f, 0.0f),
                                        cubes = listOf(golemCube(texture, 50, 16, Vec3f(0.075f, -1.0443f, -1.8997f), Vec3f(3.0f, 10.0f, 4.0f))),
                                    ),
                                ),
                            ),
                        ),
                    ),
                    "right_leg" to ModelPart(
                        pivot = Vec3f(-2.1f, -2.1f, -2.075f),
                        children = mapOf(
                            "leg" to ModelPart(
                                pivot = Vec3f(0.05f, -1.9f, 1.075f),
                                rotation = Vec3f(-1.5708f, 0.0f, 0.0f),
                                cubes = listOf(golemCube(texture, 0, 27, Vec3f(-2.0f, 0.975f, 0.0f), Vec3f(4.0f, 5.0f, 4.0f))),
                            ),
                        ),
                    ),
                    "left_leg" to ModelPart(
                        pivot = Vec3f(2.0f, -2.0f, -2.075f),
                        children = mapOf(
                            "leg" to ModelPart(
                                pivot = Vec3f(0.05f, -2.0f, 1.075f),
                                rotation = Vec3f(-1.5708f, 0.0f, 0.0f),
                                cubes = listOf(golemCube(texture, 16, 27, Vec3f(-2.0f, 0.975f, 0.0f), Vec3f(4.0f, 5.0f, 4.0f))),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    fun copperGolemStar(texture: String) = BlockEntityModel(
        mapOf(
            "root" to ModelPart(
                rotation = Vec3f(0.0f, 0.0f, kotlin.math.PI.toFloat()),
                children = mapOf(
                    "body" to ModelPart(
                        pivot = Vec3f(0.0f, -5.0f, 0.0f),
                        cubes = listOf(golemCube(texture, 0, 15, Vec3f(-4.0f, -6.0f, -3.0f), Vec3f(8.0f, 6.0f, 6.0f))),
                        children = mapOf(
                            "head" to ModelPart(
                                pivot = Vec3f(0.0f, -6.0f, 0.0f),
                                cubes = listOf(
                                    golemCube(texture, 0, 0, Vec3f(-4.0f, -5.0f, -5.0f), Vec3f(8.0f, 5.0f, 10.0f)),
                                    golemCube(texture, 56, 0, Vec3f(-1.0f, -2.0f, -6.0f), Vec3f(2.0f, 3.0f, 2.0f)),
                                    golemCube(texture, 37, 8, Vec3f(-1.0f, -9.0f, -1.0f), Vec3f(2.0f, 4.0f, 2.0f), -0.015f),
                                    golemCube(texture, 37, 0, Vec3f(-2.0f, -13.0f, -2.0f), Vec3f(4.0f, 4.0f, 4.0f), -0.015f),
                                ),
                            ),
                            "right_arm" to ModelPart(
                                pivot = Vec3f(-4.0f, -6.0f, 0.0f),
                                children = mapOf(
                                    "arm" to ModelPart(
                                        pivot = Vec3f(1.0f, 1.0f, 0.0f),
                                        rotation = Vec3f(0.0f, 0.0f, 1.9199f),
                                        cubes = listOf(golemCube(texture, 36, 16, Vec3f(-1.5f, -5.0f, -2.0f), Vec3f(3.0f, 10.0f, 4.0f))),
                                    ),
                                    "right_item" to ModelPart(pivot = Vec3f(-1.0f, 7.4f, -1.0f)),
                                ),
                            ),
                            "left_arm" to ModelPart(
                                pivot = Vec3f(4.0f, -6.0f, 0.0f),
                                children = mapOf(
                                    "arm" to ModelPart(
                                        pivot = Vec3f(-1.0f, 1.0f, 0.0f),
                                        rotation = Vec3f(0.0f, 0.0f, -1.9199f),
                                        cubes = listOf(golemCube(texture, 50, 16, Vec3f(-1.5f, -5.0f, -2.0f), Vec3f(3.0f, 10.0f, 4.0f))),
                                    ),
                                ),
                            ),
                        ),
                    ),
                    "right_leg" to ModelPart(
                        pivot = Vec3f(-3.0f, -5.0f, 0.0f),
                        children = mapOf(
                            "leg" to ModelPart(
                                pivot = Vec3f(0.35f, 2.0f, 0.01f),
                                rotation = Vec3f(0.0f, 0.0f, 0.2618f),
                                cubes = listOf(golemCube(texture, 0, 27, Vec3f(-2.0f, -2.5f, -2.0f), Vec3f(4.0f, 5.0f, 4.0f))),
                            ),
                        ),
                    ),
                    "left_leg" to ModelPart(
                        pivot = Vec3f(1.0f, -5.0f, 0.0f),
                        children = mapOf(
                            "leg" to ModelPart(
                                pivot = Vec3f(1.65f, 2.0f, 0.0f),
                                rotation = Vec3f(0.0f, 0.0f, -0.2618f),
                                cubes = listOf(golemCube(texture, 16, 27, Vec3f(-2.0f, -2.5f, -2.0f), Vec3f(4.0f, 5.0f, 4.0f))),
                            ),
                        ),
                    ),
                ),
            ),
        ),
    )

    fun copperGolem(pose: String, texture: String) = when (pose) {
        "running" -> copperGolemRunning(texture)
        "sitting" -> copperGolemSitting(texture)
        "star" -> copperGolemStar(texture)
        else -> copperGolemStanding(texture)
    }

    fun retexture(model: BlockEntityModel, texture: String): BlockEntityModel = retexture(model, minecraft(texture))

    fun retexture(model: BlockEntityModel, texture: ResourceLocation): BlockEntityModel = model.copy(
        parts = model.parts.mapValues { (_, part) -> part.retexture(texture) },
    )

    private fun ModelPart.retexture(texture: ResourceLocation): ModelPart = copy(
        cubes = cubes.map { it.copy(texture = texture) },
        children = children.mapValues { (_, child) -> child.retexture(texture) },
    )

    fun textureName(name: ResourceLocation) = name
}
