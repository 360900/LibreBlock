/*
 * LibreBlock
 * Copyright (C) 2020-2026 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.data.entities.block

import org.libreblock.data.entities.block.banner.BannerBlockEntity
import org.libreblock.data.entities.block.container.BlastFurnaceBlockEntity
import org.libreblock.data.entities.block.container.BrewingStandBlockEntity
import org.libreblock.data.entities.block.container.ChiseledBookshelfBlockEntity
import org.libreblock.data.entities.block.container.CrafterBlockEntity
import org.libreblock.data.entities.block.container.FurnaceBlockEntity
import org.libreblock.data.entities.block.container.HopperBlockEntity
import org.libreblock.data.entities.block.container.LecternBlockEntity
import org.libreblock.data.entities.block.container.SimpleContainerFactory
import org.libreblock.data.entities.block.container.SmokerBlockEntity
import org.libreblock.data.entities.block.container.storage.ChestBlockEntity
import org.libreblock.data.entities.block.container.storage.EnderChestBlockEntity
import org.libreblock.data.entities.block.container.storage.ShulkerBoxBlockEntity
import org.libreblock.data.entities.block.container.storage.TrappedChestBlockEntity
import org.libreblock.data.entities.block.jukebox.JukeboxBlockEntity
import org.libreblock.data.entities.block.redstone.command.CommandBlockEntity
import org.libreblock.data.entities.block.redstone.piston.PistonBlockEntity
import org.libreblock.data.entities.block.sign.HangingSignBlockEntityFactory
import org.libreblock.data.entities.block.skull.SkullBlockEntity
import org.libreblock.data.entities.block.structure.StructureBlockEntity
import org.libreblock.data.entities.block.sulfur.PotentSulfurBlockEntity
import org.libreblock.data.entities.block.test.TestBlockBlockEntity
import org.libreblock.data.entities.block.test.TestInstanceBlockBlockEntity
import org.libreblock.data.entities.block.trial.TrialSpawnerBlockEntity
import org.libreblock.data.entities.block.vault.VaultBlockEntity
import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft

object DefaultBlockDataFactory : DefaultFactory<BlockEntityFactory<out BlockEntity>>(
    FurnaceBlockEntity,
    ChestBlockEntity,
    TrappedChestBlockEntity,
    EnderChestBlockEntity,
    JukeboxBlockEntity,
    SimpleContainerFactory(minecraft("dispenser"), 9),
    SimpleContainerFactory(minecraft("dropper"), 9),
    org.libreblock.data.entities.block.sign.SignBlockEntity,
    HangingSignBlockEntityFactory,
    MobSpawnerBlockEntity,
    CreakingHeartBlockEntity,
    PistonBlockEntity,
    BrewingStandBlockEntity,
    EnchantingTableBlockEntity,
    EndPortalBlockEntity,
    BeaconBlockEntity,
    SkullBlockEntity,
    DataBlockEntityFactory(minecraft("daylight_detector")),
    HopperBlockEntity,
    ComparatorBlockEntity,
    BannerBlockEntity,
    StructureBlockEntity,
    EndGatewayBlockEntity,
    CommandBlockEntity,
    ShulkerBoxBlockEntity,
    ConduitBlockEntity,
    SimpleContainerFactory(minecraft("barrel"), 27),
    SmokerBlockEntity,
    BlastFurnaceBlockEntity,
    LecternBlockEntity,
    BellBlockEntity,
    JigsawBlockEntity,
    CampfireBlockEntity,
    BeehiveBlockEntity,
    SculkSensorBlockEntity,
    CalibratedSculkSensorBlockEntity,
    SculkCatalystBlockEntity,
    SculkShriekerBlockEntity,
    ChiseledBookshelfBlockEntity,
    ShelfBlockEntity,
    BrushableBlockEntity,
    DecoratedPotBlockEntity,
    CrafterBlockEntity,
    TrialSpawnerBlockEntity,
    VaultBlockEntity,
    TestBlockBlockEntity,
    TestInstanceBlockBlockEntity,
    CopperGolemStatueBlockEntity,
    PotentSulfurBlockEntity,
)
