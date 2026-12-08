/*
 * LibreBlock
 * Copyright (C) 2021 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 *
 * This software is not affiliated with Mojang AB, the original developer of Minecraft.
 */

package org.libreblock.gui.rendering.particle

import org.libreblock.data.registries.factory.DefaultFactory
import org.libreblock.gui.rendering.particle.types.Particle
import org.libreblock.gui.rendering.particle.types.norender.ExplosionEmitterParticle
import org.libreblock.gui.rendering.particle.types.render.texture.advanced.block.BlockDustParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.NoteParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.PortalParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.animated.EndRodParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.campfire.CampfireSmokeParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.cloud.CloudParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.cloud.SneezeParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.damage.CritParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.damage.DamageIndicatorParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.damage.EnchantedHitParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.dust.DustParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.emotion.AngryVillagerParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.emotion.HeartParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.enchant.EnchantParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.enchant.NautilusParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.explosion.ExplosionParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.explosion.PoofParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.fire.SmokeParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.lava.LavaParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.FlameParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.SmallFlameParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.slowing.SoulFireFlameParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.spell.AmbientEntityEffectParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.spell.EntityEffectParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.spell.WitchParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.suspend.ComposterParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.suspend.DolphinParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.suspend.HappyVillagerParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.suspend.MyceliumParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.water.BubbleParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.water.CrimsonSporeParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.water.UnderwaterParticle
import org.libreblock.gui.rendering.particle.types.render.texture.simple.water.WarpedSporeParticle

object DefaultParticleFactory : DefaultFactory<ParticleFactory<out Particle>>(
    ExplosionEmitterParticle,
    ExplosionParticle,
    CampfireSmokeParticle.CosyFactory,
    CampfireSmokeParticle.SignalFactory,
    LavaParticle,
    SmokeParticle,
    DolphinParticle,
    DustParticle,
    EntityEffectParticle,
    AmbientEntityEffectParticle,
    BlockDustParticle,
    EnchantedHitParticle,
    WitchParticle,
    EnchantParticle,
    NautilusParticle,
    FlameParticle,
    SmallFlameParticle,
    SoulFireFlameParticle,
    CloudParticle,
    SneezeParticle,
    ComposterParticle,
    HappyVillagerParticle,
    MyceliumParticle,
    DamageIndicatorParticle,
    CritParticle,
    CrimsonSporeParticle,
    WarpedSporeParticle,
    NoteParticle,
    PortalParticle,
    HeartParticle,
    AngryVillagerParticle,
    EndRodParticle,
    BubbleParticle,
    UnderwaterParticle,
    PoofParticle,
)
