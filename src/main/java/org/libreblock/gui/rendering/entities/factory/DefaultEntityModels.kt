/*
 * LibreBlock
 * Copyright (C) 2020-2024 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.factory

import de.bixilon.kutil.latch.AbstractLatch
import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.gui.rendering.entities.renderer.boss.EndCrystalRenderer
import org.libreblock.gui.rendering.entities.renderer.boss.EnderDragonRenderer
import org.libreblock.gui.rendering.entities.renderer.boss.WitherRenderer
import org.libreblock.gui.rendering.entities.renderer.boss.WitherSkullRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.CushionRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.DragonFireballRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.EvokerFangsRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.ExperienceOrbRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.FishingBobberRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.ItemFrameRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.LeashKnotRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.LightningBoltRenderer
import org.libreblock.gui.rendering.entities.renderer.decoration.PaintingRenderer
import org.libreblock.gui.rendering.entities.renderer.display.BlockDisplayRenderer
import org.libreblock.gui.rendering.entities.renderer.display.ItemDisplayRenderer
import org.libreblock.gui.rendering.entities.renderer.display.TextDisplayRenderer
import org.libreblock.gui.rendering.entities.renderer.item.FallingBlockEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.ItemEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.item.OminousItemSpawnerRenderer
import org.libreblock.gui.rendering.entities.renderer.item.PrimedTNTEntityRenderer
import org.libreblock.gui.rendering.entities.renderer.living.animal.CopperGolemRenderer
import org.libreblock.gui.rendering.entities.renderer.living.animal.SnifferRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.CodRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.NautilusRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.PufferfishRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.SalmonRenderer
import org.libreblock.gui.rendering.entities.renderer.living.aquatic.TropicalFishRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.AllayRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.AxolotlRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.BatRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.BeeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.DolphinRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.FrogRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.ParrotRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.SquidRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.TadpoleRenderer
import org.libreblock.gui.rendering.entities.renderer.living.creature.TurtleRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.ArmorStandRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.EndermanRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.GiantRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.IllagerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.PiglinRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.SkeletonRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.VillagerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WanderingTraderRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.WitchRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.ZombieRenderer
import org.libreblock.gui.rendering.entities.renderer.living.humanoid.ZombieVillagerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.BlazeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.BreezeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.CreakingRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.CreeperRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.EndermiteRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.GhastRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.GuardianRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.HappyGhastRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.HoglinRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.MagmaCubeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.PhantomRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.RavagerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.ShulkerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.SilverfishRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.SlimeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.SpiderRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.SulfurCubeRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.VexRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.WardenRenderer
import org.libreblock.gui.rendering.entities.renderer.living.monster.ZoglinRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.CamelRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.EquineRenderer
import org.libreblock.gui.rendering.entities.renderer.living.mount.LlamaRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.MannequinRenderer
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.ArmadilloRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.CatRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.FarmSkins
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.FoxRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.GoatRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.IronGolemRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.OcelotRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PandaRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.PolarBearRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.RabbitRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.SnowGolemRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.StriderRenderer
import org.libreblock.gui.rendering.entities.renderer.living.quadruped.WolfRenderer
import org.libreblock.gui.rendering.entities.renderer.projectile.ArrowRenderer
import org.libreblock.gui.rendering.entities.renderer.projectile.LlamaSpitRenderer
import org.libreblock.gui.rendering.entities.renderer.projectile.ShulkerBulletRenderer
import org.libreblock.gui.rendering.entities.renderer.projectile.ThrownItemRenderer
import org.libreblock.gui.rendering.entities.renderer.projectile.TridentRenderer
import org.libreblock.gui.rendering.entities.renderer.projectile.WindChargeRenderer
import org.libreblock.gui.rendering.entities.renderer.vehicle.BoatRenderer
import org.libreblock.gui.rendering.entities.renderer.vehicle.MinecartRenderer
import org.libreblock.gui.rendering.models.loader.ModelLoader
import org.libreblock.util.logging.Log
import org.libreblock.util.logging.LogLevels
import org.libreblock.util.logging.LogMessageType

object DefaultEntityModels : DefaultFactory<RegisteredEntityModelFactory<*>>(
    PlayerRenderer, MannequinRenderer.MANNEQUIN,
    PrimedTNTEntityRenderer, FallingBlockEntityRenderer, ItemEntityRenderer, OminousItemSpawnerRenderer,
    BlockDisplayRenderer.FACTORY, ItemDisplayRenderer.FACTORY, TextDisplayRenderer.FACTORY,
    ZombieRenderer.ZOMBIE, ZombieRenderer.HUSK, ZombieRenderer.DROWNED, ZombieRenderer.FROSTBITE,
    SkeletonRenderer.SKELETON, SkeletonRenderer.STRAY, SkeletonRenderer.WITHER_SKELETON, SkeletonRenderer.BOGGED, SkeletonRenderer.PARCHED,
    EndermanRenderer.ENDERMAN, ArmorStandRenderer.ARMOR_STAND, GiantRenderer.GIANT,
    VillagerRenderer.VILLAGER, WanderingTraderRenderer.WANDERING_TRADER, ZombieVillagerRenderer.ZOMBIE_VILLAGER, WitchRenderer.WITCH,
    IllagerRenderer.PILLAGER, IllagerRenderer.VINDICATOR, IllagerRenderer.EVOKER, IllagerRenderer.ILLUSIONER,
    PiglinRenderer.PIGLIN, PiglinRenderer.PIGLIN_BRUTE, PiglinRenderer.ZOMBIFIED_PIGLIN,
    FarmSkins.COW_FACTORY, FarmSkins.MOOSHROOM_FACTORY, FarmSkins.PIG_FACTORY, FarmSkins.SHEEP_FACTORY, FarmSkins.CHICKEN_FACTORY,
    RabbitRenderer.FACTORY, WolfRenderer.FACTORY, CatRenderer.FACTORY, OcelotRenderer.FACTORY, FoxRenderer.FACTORY,
    IronGolemRenderer.FACTORY, SnowGolemRenderer.FACTORY, StriderRenderer.FACTORY, ArmadilloRenderer.FACTORY, GoatRenderer.FACTORY,
    PandaRenderer.FACTORY, PolarBearRenderer.FACTORY,
    EquineRenderer.HORSE, EquineRenderer.DONKEY, EquineRenderer.MULE, EquineRenderer.SKELETON_HORSE, EquineRenderer.ZOMBIE_HORSE,
    CamelRenderer.CAMEL, CamelRenderer.CAMEL_HUSK, LlamaRenderer.LLAMA, LlamaRenderer.TRADER_LLAMA,
    CreeperRenderer.FACTORY, SpiderRenderer.SPIDER, SpiderRenderer.CAVE_SPIDER, SilverfishRenderer.FACTORY, EndermiteRenderer.FACTORY,
    SlimeRenderer.FACTORY, MagmaCubeRenderer.FACTORY, SulfurCubeRenderer.FACTORY, GhastRenderer.FACTORY, HappyGhastRenderer.FACTORY,
    GuardianRenderer.GUARDIAN, GuardianRenderer.ELDER, WardenRenderer.FACTORY, BreezeRenderer.FACTORY, CreakingRenderer.FACTORY,
    BlazeRenderer.FACTORY, PhantomRenderer.FACTORY, VexRenderer.FACTORY, RavagerRenderer.FACTORY, ShulkerRenderer.FACTORY,
    HoglinRenderer.FACTORY, ZoglinRenderer.FACTORY,
    EnderDragonRenderer.FACTORY, WitherRenderer.FACTORY, WitherSkullRenderer.FACTORY,
    BatRenderer.FACTORY, BeeRenderer.FACTORY, AllayRenderer.FACTORY, ParrotRenderer.FACTORY, SquidRenderer.SQUID, SquidRenderer.GLOW_SQUID,
    DolphinRenderer.FACTORY, TurtleRenderer.FACTORY, TadpoleRenderer.FACTORY, FrogRenderer.FACTORY, AxolotlRenderer.FACTORY,
    NautilusRenderer.NAUTILUS, NautilusRenderer.ZOMBIE_NAUTILUS, CodRenderer.FACTORY, SalmonRenderer.FACTORY, TropicalFishRenderer.FACTORY, PufferfishRenderer.FACTORY,
    SnifferRenderer.FACTORY, CopperGolemRenderer.FACTORY, CushionRenderer.FACTORY,
    *BoatRenderer.FACTORIES.toTypedArray(), *MinecartRenderer.FACTORIES.toTypedArray(),
    ArrowRenderer.ARROW, ArrowRenderer.SPECTRAL_ARROW, TridentRenderer.FACTORY, ShulkerBulletRenderer.FACTORY,
    WindChargeRenderer.WIND_CHARGE, WindChargeRenderer.BREEZE_WIND_CHARGE, LlamaSpitRenderer.FACTORY, EndCrystalRenderer.FACTORY,
    LeashKnotRenderer.FACTORY, EvokerFangsRenderer.FACTORY, *ThrownItemRenderer.FACTORIES.toTypedArray(),
    DragonFireballRenderer.FACTORY, ExperienceOrbRenderer.FACTORY, FishingBobberRenderer.FACTORY, LightningBoltRenderer, PaintingRenderer.FACTORY,
    ItemFrameRenderer, ItemFrameRenderer.GlowFactory,
) {

    fun load(loader: ModelLoader, latch: AbstractLatch?) {
        Log.log(LogMessageType.LOADING, LogLevels.VERBOSE) { "Loading entity models..." }

        for (type in loader.context.requireSession().registries.entityType) {
            val factory = this[type.identifier] ?: continue
            factory.register(loader)
            type.modelFactory = factory
        }
    }
}
