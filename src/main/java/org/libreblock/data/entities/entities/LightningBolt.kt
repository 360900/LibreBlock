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
package org.libreblock.data.entities.entities

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.concurrent.pool.DefaultThreadPool
import de.bixilon.kutil.concurrent.pool.runnable.ThreadPoolRunnable
import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.SoundCategories
import org.libreblock.data.entities.EntityRotation
import org.libreblock.data.entities.data.EntityData
import org.libreblock.data.registries.entities.EntityFactory
import org.libreblock.data.registries.entities.EntityType
import org.libreblock.data.registries.identified.Namespaces.minecraft
import org.libreblock.protocol.network.session.play.PlaySession
import org.libreblock.util.math.LegacyRandom

class LightningBolt(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d) : Entity(session, entityType, data, position, EntityRotation(0.0f, 0.0f)) {
    val flashes = Flashes(LegacyRandom(random.nextLong()))
    override val defaultAABB get() = null
    private var removing = false

    override fun rendersAt(distance2: Double, viewScale: Double) = visible(distance2, viewScale)

    override fun tick() {
        super.tick()
        val world = session.world
        val set = flashes.tick(isSilent) { thunder, impact ->
            world.audio?.play(THUNDER, physics.position, 10000.0f, thunder, SoundCategories.WEATHER)
            world.audio?.play(IMPACT, physics.position, 2.0f, impact, SoundCategories.WEATHER)
        }
        if (set) world.environment.flash = 2
        if (!flashes.removed || removing) return
        removing = true
        DefaultThreadPool += ThreadPoolRunnable(forcePool = true) { world.entities.remove(this) }
    }

    /** The bolt's life, restarts and seed (rendering/sky, rule 56). */
    class Flashes(private val nextLong: () -> Long, private val nextInt: (Int) -> Int, private val nextFloat: () -> Float) {
        constructor(random: LegacyRandom) : this(random::nextLong, random::nextInt, random::nextFloat)

        var seed = nextLong()
            private set
        var additional = nextInt(3) + 1
            private set
        var life = 2
            private set
        var removed = false
            private set

        /** Advances one tick; [sound] receives the thunder and impact pitches. Returns whether the sky flash counter is set. */
        fun tick(silent: Boolean, sound: (Float, Float) -> Unit): Boolean {
            if (removed) return false
            if (life == 2 && !silent) {
                val thunder = 0.8f + 0.2f * nextFloat()
                val impact = 0.5f + 0.2f * nextFloat()
                sound(thunder, impact)
            }
            life--
            if (life < 0) {
                if (additional == 0) {
                    removed = true
                } else if (life < -nextInt(10)) {
                    additional--
                    life = 1
                    seed = nextLong()
                }
            }
            return !removed && life >= 0
        }
    }

    companion object : EntityFactory<LightningBolt> {
        override val identifier = minecraft("lightning_bolt")
        private val THUNDER = minecraft("entity.lightning_bolt.thunder")
        private val IMPACT = minecraft("entity.lightning_bolt.impact")

        /** Rendering/sky rule 56: drawn while the squared distance is below the square of 64 blocks times the view scale, whatever the 0 by 0 box. */
        fun visible(distance2: Double, viewScale: Double) = OptionsSpec.entityVisible(distance2, 1.0, viewScale)

        override fun build(session: PlaySession, entityType: EntityType, data: EntityData, position: Vec3d, rotation: EntityRotation): LightningBolt {
            return LightningBolt(session, entityType, data, position)
        }
    }
}
