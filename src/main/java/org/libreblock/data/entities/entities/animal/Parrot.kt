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
package org.libreblock.data.entities.entities.animal

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.enums.EnumUtil
import de.bixilon.kutil.enums.ValuesEnum
import org.libreblock.data.entities.EntityEffects.entitySound
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.entities.data.EntityDataField
import org.libreblock.data.entities.entities.SynchronizedEntityData
import org.libreblock.data.entities.entities.animation.FlapAnimation
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.data.registries.identified.ResourceLocation
import org.libreblock.data.registries.blocks.MinecraftBlocks
import org.libreblock.data.world.difficulty.Difficulties
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.positions.BlockPositionUtil.center
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.protocol.network.session.play.PlaySession

class Parrot(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation) : ShoulderRidingAnimal(session, entityType, data, position, rotation) {
    override fun leashOffset(partial: Float): Vec3d = leashOffset(0.5f * eyeHeight, 0.4f * dimensions.x)

    override val isBaby: Boolean get() = false

    override val walkOmnidirectional: Boolean get() = true

    var jukeboxPosition: BlockPosition? = null
    var jukeboxPlaying = false

    fun setJukebox(position: BlockPosition, playing: Boolean) {
        jukeboxPosition = position
        jukeboxPlaying = playing
    }

    val flap = FlapAnimation()

    /** Parrot movement step (entity/mob-client-ticks 43). */
    override fun movementStep() {
        val jukebox = jukeboxPosition
        if (jukebox == null || Vec3dUtil.distance2(physics.position, jukebox.center) >= DANCE_DISTANCE * DANCE_DISTANCE || session.world[jukebox]?.block?.identifier != MinecraftBlocks.JUKEBOX) {
            jukeboxPlaying = false
            jukeboxPosition = null
        }
        imitate()
        super.movementStep()
        flap.tick(this, !physics.onGround && attachment.vehicle == null)
    }

    /** An imitation is not heard from the client, only its draws matter. */
    private fun imitate() {
        val random = session.world.random
        if (random.nextInt(400) != 0 || !isAlive || isSilent || random.nextInt(2) != 0) return
        val area = physics.aabb?.grow(IMITATE_DISTANCE) ?: return
        val mobs = session.world.entities.filter { it.type.identifier in IMITATED && !it.isSilent && it.physics.aabb?.intersects(area) == true }
        if (mobs.isEmpty()) return
        val mob = mobs[random.nextInt(mobs.size)]
        entitySound(imitationSound(mob.type.identifier), IMITATE_VOLUME, (random.nextFloat() - random.nextFloat()) * 0.2f + 1.0f)
    }

    /** One ambient sound in a thousand imitates a random mob, except on peaceful. */
    override fun playAmbientSound() {
        val random = session.world.random
        if (session.world.difficulty?.difficulty != Difficulties.PEACEFUL && random.nextInt(1000) == 0) random.nextInt(IMITATED.size)
        super.playAmbientSound()
    }

    @get:SynchronizedEntityData
    val variant: ParrotVariants
        get() = ParrotVariants.VALUES[data.get(VARIANT_DATA, 0).coerceIn(0, 4)]

    enum class ParrotVariants {
        RED_BLUE,
        BLUE,
        GREEN,
        YELLOW_BLUE,
        GREY,
        ;

        companion object : ValuesEnum<ParrotVariants> {
            override val VALUES: Array<ParrotVariants> = values()
            override val NAME_MAP: Map<String, ParrotVariants> = EnumUtil.getEnumValues(VALUES)
        }
    }

    companion object : EntityFactory<Parrot> {
        override val identifier = minecraft("parrot")
        private val VARIANT_DATA = EntityDataField("PARROT_VARIANT")
        const val DANCE_DISTANCE = 3.46
        private const val IMITATE_DISTANCE = 20.0
        const val IMITATE_VOLUME = 0.7f
        val IMITATED = setOf(
            "blaze", "bogged", "breeze", "camel_husk", "cave_spider", "creaking", "creeper", "drowned", "elder_guardian", "ender_dragon", "endermite",
            "evoker", "frostbite", "ghast", "guardian", "hoglin", "husk", "illusioner", "magma_cube", "parched", "phantom", "piglin",
            "piglin_brute", "pillager", "ravager", "shulker", "silverfish", "skeleton", "slime", "spider", "stray", "vex", "vindicator",
            "warden", "witch", "wither", "wither_skeleton", "zoglin", "zombie", "zombie_horse", "zombie_nautilus", "zombie_villager",
        ).mapTo(HashSet()) { minecraft(it) }

        fun imitationSound(mob: ResourceLocation) = minecraft("entity.parrot.imitate.${if (mob.path == "cave_spider") "spider" else mob.path}")

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): Parrot {
            return Parrot(session, entityType, data, position, rotation)
        }
    }
}
