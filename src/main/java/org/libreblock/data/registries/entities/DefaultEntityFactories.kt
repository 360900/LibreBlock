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
package org.libreblock.data.registries.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.entities.*
import org.libreblock.data.entities.entities.ambient.Bat
import org.libreblock.data.entities.entities.animal.*
import org.libreblock.data.entities.entities.animal.hoglin.Hoglin
import org.libreblock.data.entities.entities.animal.horse.*
import org.libreblock.data.entities.entities.animal.water.*
import org.libreblock.data.entities.entities.boss.enderdragon.EndCrystal
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.boss.wither.WitherBoss
import org.libreblock.data.entities.entities.decoration.*
import org.libreblock.data.entities.entities.decoration.armorstand.ArmorStand
import org.libreblock.data.entities.entities.display.BlockDisplayEntity
import org.libreblock.data.entities.entities.display.ItemDisplayEntity
import org.libreblock.data.entities.entities.display.TextDisplayEntity
import org.libreblock.data.entities.entities.item.FallingBlockEntity
import org.libreblock.data.entities.entities.item.ItemEntity
import org.libreblock.data.entities.entities.item.PrimedTNT
import org.libreblock.data.entities.entities.monster.*
import org.libreblock.data.entities.entities.monster.piglin.AbstractPiglin
import org.libreblock.data.entities.entities.monster.piglin.Piglin
import org.libreblock.data.entities.entities.monster.piglin.PiglinBrute
import org.libreblock.data.entities.entities.monster.raid.*
import org.libreblock.data.entities.entities.npc.villager.AbstractVillager
import org.libreblock.data.entities.entities.npc.villager.Villager
import org.libreblock.data.entities.entities.npc.villager.WanderingTrader
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.RemotePlayerEntity
import org.libreblock.data.entities.entities.projectile.*
import org.libreblock.data.entities.entities.vehicle.*
import org.libreblock.data.entities.entities.vehicle.boat.Boat
import org.libreblock.data.entities.entities.vehicle.boat.ChestBoat
import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.KUtil.toResourceLocation
import java.util.*

@SuppressWarnings("deprecation")
object DefaultEntityFactories : DefaultFactory<EntityFactory<*>>(
    Allay,
    AreaEffectCloud,
    ArmorStand,
    Arrow,
    Axolotl,
    Bat,
    Bee,
    Blaze,
    Boat,
    Camel,
    Cat,
    CaveSpider,
    Chicken,
    Cod,
    Cow,
    Creeper,
    Dolphin,
    Donkey,
    DragonFireball,
    Drowned,
    ElderGuardian,
    EndCrystal,
    EnderDragon,
    Enderman,
    Endermite,
    Evoker,
    EvokerFangs,
    ExperienceOrb,
    ThrownEyeOfEnder,
    FallingBlockEntity,
    FireworkRocketEntity,
    Fox,
    Frog,
    Goat,
    Ghast,
    Giant,
    Guardian,
    Hoglin,
    Horse,
    Husk,
    Illusioner,
    IronGolem,
    ItemEntity,
    GlowItemFrame,
    ItemFrame,
    LargeFireball,
    LeashFenceKnotEntity,
    LightningBolt,
    Llama,
    LlamaSpit,
    MagmaCube,
    Marker,
    Minecart,
    ChestMinecart,
    ChestBoat,
    CommandBlockMinecart,
    FurnaceMinecart,
    HopperMinecart,
    SpawnerMinecart,
    TNTMinecart,
    Mule,
    Mooshroom,
    Ocelot,
    Painting,
    Panda,
    Parrot,
    Phantom,
    Pig,
    Piglin,
    PiglinBrute,
    Pillager,
    PolarBear,
    PrimedTNT,
    PufferFish,
    Rabbit,
    Ravager,
    Salmon,
    Sheep,
    Shulker,
    ShulkerBullet,
    Silverfish,
    Skeleton,
    SkeletonHorse,
    Slime,
    SmallFireball,
    SnowGolem,
    ThrownSnowball,
    SpectralArrow,
    Spider,
    Squid,
    Stray,
    Strider,
    Tadpole,
    ThrownEgg,
    ThrownEnderPearl,
    ThrownExperienceBottle,
    ThrownPotion,
    ThrownTrident,
    TraderLlama,
    TropicalFish,
    Turtle,
    Vex,
    Villager,
    Vindicator,
    WanderingTrader,
    Warden,
    Witch,
    WitherBoss,
    WitherSkeleton,
    WitherSkull,
    Wolf,
    Zoglin,
    Zombie,
    ZombieHorse,
    ZombieVillager,
    ZombifiedPiglin,
    RemotePlayerEntity,
    FishingBobber,
    GlowSquid,
    EvokerFangs,

    BlockDisplayEntity,
    ItemDisplayEntity,
    TextDisplayEntity,
    InteractionEntity,

    Sniffer,
    Breeze, WindCharge,
) {

    fun buildEntity(factory: EntityFactory<out Entity>, session: PlaySession, position: Vec3d, rotation: EntityRotation, data: EntityData?, uuid: UUID?): Entity? {
        val entityType = session.registries.entityType[factory.identifier] ?: throw UnknownEntityException("Can not find entity type data in ${session.version}: ${factory.identifier} for $factory")
        return factory.build(session, entityType, data ?: EntityData(session), position, rotation, uuid)
    }

    val ABSTRACT_ENTITY_DATA_CLASSES = mapOf(
        minecraft("player") to PlayerEntity::class,
        "Entity".toResourceLocation() to Entity::class,
        "LivingEntity".toResourceLocation() to LivingEntity::class,
        "PersistentProjectileEntity".toResourceLocation() to AbstractArrow::class,
        "MobEntity".toResourceLocation() to Mob::class,
        "PassiveEntity".toResourceLocation() to AgeableMob::class,
        "TameableEntity".toResourceLocation() to TamableAnimal::class,
        "Animal".toResourceLocation() to Animal::class,
        "FishEntity".toResourceLocation() to AbstractFish::class,
        "AbstractDonkeyEntity".toResourceLocation() to AbstractChestedHorse::class,
        "AbstractHorseEntity".toResourceLocation() to AbstractHorse::class,
        "HorseBaseEntity".toResourceLocation() to AbstractHorse::class,
        "SpellcastingIllagerEntity".toResourceLocation() to SpellcasterIllager::class,
        "RaiderEntity".toResourceLocation() to Raider::class,
        "AbstractFireballEntity".toResourceLocation() to Fireball::class,
        "AbstractMinecartEntity".toResourceLocation() to AbstractMinecart::class,
        "AbstractPiglinEntity".toResourceLocation() to AbstractPiglin::class,
        "ThrownItemEntity".toResourceLocation() to ThrowableItemProjectile::class,
        "MerchantEntity".toResourceLocation() to AbstractVillager::class,
    )

    /** Types without a dedicated class, spawned with the closest existing one. */
    private val FALLBACKS: Map<String, EntityFactory<*>> = mapOf(
        "acacia_boat" to Boat, "birch_boat" to Boat, "cherry_boat" to Boat, "dark_oak_boat" to Boat,
        "jungle_boat" to Boat, "mangrove_boat" to Boat, "oak_boat" to Boat, "pale_oak_boat" to Boat,
        "poplar_boat" to Boat, "spruce_boat" to Boat, "bamboo_raft" to Boat,
        "acacia_chest_boat" to ChestBoat, "birch_chest_boat" to ChestBoat, "cherry_chest_boat" to ChestBoat,
        "dark_oak_chest_boat" to ChestBoat, "jungle_chest_boat" to ChestBoat, "mangrove_chest_boat" to ChestBoat,
        "oak_chest_boat" to ChestBoat, "pale_oak_chest_boat" to ChestBoat, "poplar_chest_boat" to ChestBoat,
        "spruce_chest_boat" to ChestBoat, "bamboo_chest_raft" to ChestBoat,
        "armadillo" to Sheep,
        "bogged" to Skeleton,
        "breeze_wind_charge" to WindCharge,
        "camel_husk" to Camel,
        "copper_golem" to IronGolem,
        "creaking" to Giant,
        "cushion" to Marker,
        "frostbite" to Zombie,
        "happy_ghast" to Ghast,
        "ice_ball" to ThrownSnowball,
        "lingering_potion" to ThrownPotion, "splash_potion" to ThrownPotion,
        "mannequin" to ArmorStand,
        "nautilus" to Squid,
        "ominous_item_spawner" to ItemEntity,
        "parched" to Skeleton,
        "sulfur_cube" to MagmaCube,
        "zombie_nautilus" to Zombie,
    )

    init {
        for ((name, factory) in FALLBACKS) add(minecraft(name), factory)
    }
}
