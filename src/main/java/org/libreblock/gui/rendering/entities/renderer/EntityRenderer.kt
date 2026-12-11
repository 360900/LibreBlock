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

package org.libreblock.gui.rendering.entities.renderer

import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kutil.math.interpolation.Interpolator
import de.bixilon.kutil.time.TimeUtil
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.text.formatting.color.ChatColors
import org.libreblock.data.text.formatting.color.ColorInterpolation
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs.FLIP_ROTATION
import org.libreblock.gui.rendering.entities.easteregg.EntityEasterEggs.isFlipped
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.FeatureManager
import org.libreblock.gui.rendering.entities.feature.hitbox.HitboxFeature
import org.libreblock.gui.rendering.entities.feature.text.name.EntityNameFeature
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

abstract class EntityRenderer<E : Entity>(
    val renderer: EntitiesRenderer,
    val entity: E,
) {
    private var update = TimeUtil.NULL
    val features = FeatureManager(this)
    val info = entity.renderInfo
    var distance2 = 0.0

    val hitbox = HitboxFeature(this).register()
    val name = EntityNameFeature(this).register()
    val light = Interpolator(ChatColors.WHITE.rgb(), ColorInterpolation::interpolateRGB)
    val matrix = MMat4f()
    var visibility = EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE
        protected set

    /** Set when a block entity draws this entity, such as a spawner's display mob. */
    @Volatile
    var display: EntityDisplay? = null

    fun <T : EntityRenderFeature> T.register(): T {
        features += this
        return this
    }

    protected open fun updateMatrix(delta: Duration) {
        val offset = renderer.context.camera.offset.offset
        val position = entity.renderInfo.position

        matrix.apply {
            clearAssign()
            translateAssign((position.x - offset.x).toFloat(), (position.y - offset.y).toFloat(), (position.z - offset.z).toFloat())
            display?.let { this *= it.transform }

            if (entity.isFlipped()) {
                translateYAssign(entity.dimensions.y + 0.2f)
                rotateRadAssign(FLIP_ROTATION)
            }
        }
    }

    fun update(time: ValueTimeMark) {
        val delta = if (this.update == TimeUtil.NULL) Duration.ZERO else (time - update)
        update(time, delta)
        this.update = time
    }

    open fun update(time: ValueTimeMark, delta: Duration) {
        updateLight(delta)
        updateRenderInfo(time)
        updateMatrix(delta)
        features.update(delta)
    }

    open fun updateRenderInfo(time: ValueTimeMark) {
        entity.draw(time)
        this.distance2 = Vec3dUtil.distance2(entity.renderInfo.eyePosition, renderer.session.camera.entity.renderInfo.eyePosition)
    }

    private fun getCurrentLight(): LightLevel {
        val positionInfo = entity.physics.positionInfo
        if (positionInfo.chunk == null) return LightLevel.MAX
        var light = positionInfo.chunk.light[positionInfo.position.inChunkPosition]

        if (entity.isOnFire) {
            light = light.with(block = LightLevel.MAX_LEVEL)
        }

        return light
    }

    protected open fun updateLight(delta: Duration) {
        if (this.light.delta >= 1.0f) {
            val rgb = renderer.context.light.map.buffer[getCurrentLight().index]
            this.light.push(rgb)
        }
        light.add((delta / 1.seconds).toFloat(), 0.1f) // TODO: 1 second?
    }

    open fun enqueueUnload() {
        features.enqueueUnload()
    }

    open fun unload() {
        features.unload()
    }

    @Deprecated("What, why and how?")
    open fun invalidate() {
        features.invalidate()
    }

    open fun collect(drawer: EntityDrawer) {
        features.collect(drawer)
    }

    open fun isVisibleTo(camera: Entity) = entity.isVisibleTo(camera)
    open fun isVisible() = visibility >= EntityVisibilityLevels.OCCLUDED && display?.drawn != false && isVisibleTo(renderer.context.requireSession().camera.entity) && isCameraVisible() // some features are visible through walls, TODO: optimize this case

    /** Spec rendering/camera rule 38. */
    fun isCameraVisible(): Boolean {
        val camera = renderer.context.requireSession().camera.entity
        if (entity === camera) return renderer.context.camera.view.view.renderSelf || (entity is LivingEntity && entity.isSleeping)
        return entity !is LocalPlayerEntity
    }

    open fun updateVisibility(level: EntityVisibilityLevels) {
        this.visibility = level
        features.updateVisibility(level)
    }
}
