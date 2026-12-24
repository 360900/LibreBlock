/*
 * LibreBlock
 * Copyright (C) 2020-2025 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.registries.blocks.factory

import org.libreblock.data.registries.blocks.types.light.torch.RedstoneTorchBlock
import org.libreblock.data.registries.blocks.types.light.torch.AbstractTorchBlock
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.blocks.types.pixlyzer.*
import org.libreblock.data.registries.blocks.types.pixlyzer.button.StoneButtonBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.button.WoodenButtonBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.*
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.end.EndGatewayBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.end.EndPortalBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.redstone.CommandBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.redstone.DaylightDetectorBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.redstone.PistonBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.redstone.SculkSensorBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.sign.StandingSignBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.entity.sign.WallSignBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.plant.CropBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.plant.PlantBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.plant.SweetBerryBushBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.redstone.ComparatorBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.redstone.RepeaterBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.wall.LeverBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.water.KelpBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.water.KelpPlantBlock
import org.libreblock.data.registries.blocks.types.pixlyzer.water.SeagrassBlock
import org.libreblock.data.registries.factory.clazz.DefaultClassFactory

@Deprecated("BlockFactories")
object PixLyzerBlockFactories : DefaultClassFactory<PixLyzerBlockFactory<*>>(
    PixLyzerBlock,
    LeverBlock,
    NoteBlock,
    RepeaterBlock,
    ComparatorBlock,
    CampfireBlock,
    KelpBlock,
    KelpPlantBlock,
    SeagrassBlock,
    StoneButtonBlock,
    WoodenButtonBlock,
    PlantBlock,
    CropBlock,
    CraftingTableBlock,

    WallSignBlock,
    StandingSignBlock,
    MobSpawnerBlock,
    PistonBlock,
    EnchantingTableBlock,
    EndPortalBlock,
    BeaconBlock,
    SkullBlock,
    DaylightDetectorBlock,
    BannerBlock,
    StructureBlock,
    EndGatewayBlock,
    CommandBlock,
    BedBlock,
    ConduitBlock,
    LecternBlock,
    BellBlock,
    JigsawBlock,
    CampfireBlock,
    BeehiveBlock,
    SculkSensorBlock,

    TrapdoorBlock,
    SweetBerryBushBlock,
    LadderBlock,
) {

    /** The blocks whose class carries movement rules; the built-in block table has no class names. */
    fun of(identifier: ResourceLocation): PixLyzerBlockFactory<*>? = when {
        identifier == MinecraftBlocks.SWEET_BERRY_BUSH -> SweetBerryBushBlock
        identifier == MinecraftBlocks.LADDER -> LadderBlock
        identifier.path.endsWith("_trapdoor") -> TrapdoorBlock
        else -> null
    }
}
