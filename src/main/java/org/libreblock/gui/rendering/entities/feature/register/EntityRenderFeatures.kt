/*
 * LibreBlock
 * Copyright (C) 2020-2023 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.entities.feature.register

import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.feature.beam.BeamRegister
import org.libreblock.gui.rendering.entities.feature.block.BlockRegister
import org.libreblock.gui.rendering.entities.feature.flame.FlameRegister
import org.libreblock.gui.rendering.entities.feature.hitbox.HitboxManager
import org.libreblock.gui.rendering.entities.feature.leash.LeashRegister
import org.libreblock.gui.rendering.entities.feature.shadow.ShadowRegister
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextRegister
import org.libreblock.gui.rendering.entities.feature.text.score.ScoreRegister
import org.libreblock.gui.rendering.entities.renderer.decoration.LightningRegister
import org.libreblock.gui.rendering.entities.renderer.living.player.PlayerRegister
import org.libreblock.util.Initializable

class EntityRenderFeatures(renderer: EntitiesRenderer) : Initializable {
    val features: MutableList<FeatureRegister> = mutableListOf()

    val hitbox = HitboxManager(renderer).register()
    val player = PlayerRegister(renderer).register()
    val text = BillboardTextRegister(renderer).register()
    val score = ScoreRegister(renderer).register()
    val block = BlockRegister(renderer).register()
    val lightning = LightningRegister(renderer).register()
    val shadow = ShadowRegister(renderer).register()
    val flame = FlameRegister(renderer).register()
    val leash = LeashRegister(renderer).register()
    val beam = BeamRegister(renderer).register()


    override fun init() {
        for (feature in features) {
            feature.init()
        }
    }

    override fun postInit() {
        for (feature in features) {
            feature.postInit()
        }
    }

    fun update() {
        for (feature in features) {
            feature.update()
        }
    }

    fun unload() {
        for (feature in features) {
            feature.unload()
        }
    }

    operator fun plusAssign(register: FeatureRegister) {
        this.features += register
    }

    private fun <T : FeatureRegister> T.register(): T {
        this@EntityRenderFeatures += this
        return this
    }
}
