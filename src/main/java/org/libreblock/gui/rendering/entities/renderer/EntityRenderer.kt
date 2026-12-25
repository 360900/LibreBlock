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

import org.libreblock.data.registries.shapes.aabb.AABB
import de.bixilon.kmath.mat.mat4.f.MMat4f
import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kmath.vec.vec3.f.Vec3f
import de.bixilon.kutil.math.interpolation.DoubleInterpolation.interpolateLinear
import de.bixilon.kutil.time.TimeUtil
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.entities.entities.LivingEntity
import org.libreblock.data.entities.entities.boss.enderdragon.EnderDragon
import org.libreblock.data.entities.entities.player.PlayerEntity
import org.libreblock.data.entities.entities.player.local.LocalPlayerEntity
import org.libreblock.data.entities.entities.properties.EntityAttachments
import org.libreblock.data.text.formatting.color.RGBColor
import org.libreblock.data.world.chunk.light.types.LightLevel
import org.libreblock.gui.rendering.camera.CameraUtil
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.draw.EntityDrawer
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.FeatureManager
import org.libreblock.gui.rendering.entities.feature.flame.FlameFeature
import org.libreblock.gui.rendering.entities.feature.hitbox.HitboxFeature
import org.libreblock.gui.rendering.entities.feature.leash.LeashFeature
import org.libreblock.gui.rendering.entities.feature.shadow.ShadowFeature
import org.libreblock.gui.rendering.entities.feature.text.name.EntityNameFeature
import org.libreblock.gui.rendering.entities.feature.text.score.EntityScoreFeature
import org.libreblock.gui.rendering.entities.model.code.EntityLight
import org.libreblock.gui.rendering.entities.model.code.EntityShadows
import org.libreblock.gui.rendering.entities.portrait.EntityPortrait
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.entities.visibility.EntityVisibilityLevels
import org.libreblock.gui.rendering.entities.visibility.VisibilityManager
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import java.util.concurrent.atomic.AtomicLong
import kotlin.time.Duration
import kotlin.time.TimeSource.Monotonic.ValueTimeMark

abstract class EntityRenderer<E : Entity>(
    val renderer: EntitiesRenderer,
    val entity: E,
) {
    private var update = TimeUtil.NULL
    val features = FeatureManager(this)
    val info = entity.renderInfo
    var distance2 = 0.0

    /** The creation order, so drawables that tie keep one order every frame however the entities were collected. */
    val sequence = SEQUENCE.incrementAndGet()

    /** Set on the copy a pickup animation draws: its translucent drawables go to [EntityLayer.Pickup], after the particle billboards. */
    var pickup = false

    /** Set during the manager's parallel update and read after the workers finish. */
    internal var readyToCollect = false

    val hitbox = HitboxFeature(this).register()
    val leash = LeashFeature(this).register()
    val name = EntityNameFeature(this).register()
    val score = EntityScoreFeature(this).register()
    val flame = FlameFeature(this).register()
    val shadow = ShadowFeature(this).register()

    /** The packed entity light of this frame (rendering/entity-light-shadows A1). */
    var light = LightLevel.MAX
        private set
    val lightColor: RGBColor get() = renderer.context.light.map.buffer[light.index]
    val matrix = MMat4f()
    var visibility = EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE
        protected set

    /** The shadow radius and strength of rendering/entity-models behavior 4. */
    open val shadowRadius: Float get() = EntityShadows.radius(entity)
    open val shadowStrength: Float get() = 1.0f

    /** A renderer gate on the name tag, checked every frame, such as the bite progress of evoker fangs (other/gaps-13 4.6). */
    open val showsName: Boolean get() = true

    open val showsLeash: Boolean get() = true

    /** A player showing the extra ears starts its name tag and score line at pen y minus 10 (other/gaps-14 statement 16). */
    open val nameTagEars: Boolean get() = false

    /** The offset of each copy the entity is drawn as, one name tag per copy (other/gaps-14 Edge case 7). */
    open val copyOffsets: Array<Vec3f> get() = SINGLE

    /** The squared camera distance of the name tag and score line gates: from a block entity's display to its own gate position (other/gaps-14 statement 19.2). */
    val nameDistance2: Double get() = display?.position?.let { Vec3dUtil.distance2(it, renderer.context.camera.view.view.eyePosition) } ?: distance2
    val nameAttributes get() = if (entity is LivingEntity && entity !is EnderDragon) entity.attributes else null
    val nameAttachment get() = EntityAttachments.nameTagHeight(entity)

    /** The renderer's render offset, added to the render position (rendering/entity-models, rendering/entity-flames 11). */
    open val renderOffset: Vec3f get() = Vec3f.EMPTY

    /** The render offset the shadow moves with (rendering/entity-light-shadows B10). */
    open val shadowOffset: Vec3f get() = renderOffset

    /** When set, the position drawn at instead of the entity's, such as an item flying to its collector (rendering/particles rule 145). */
    @Volatile
    var positionOverride: Vec3d? = null

    /** When set, the light extracted once instead of every frame, such as for an item-pickup animation (rendering/entity-light-shadows A13.1). */
    @Volatile
    var lightOverride: LightLevel? = null

    var invisibleOverride: Boolean? = null
    val isInvisible get() = invisibleOverride ?: entity.isInvisible

    /** Set when a block entity draws this entity, such as a spawner's display mob. */
    @Volatile
    var display: EntityDisplay? = null

    /** Set on a private renderer that extracts a GUI portrait: drawn in its own space at the feet, at full light (rendering/entity-light-shadows A13.2). */
    @Volatile
    var portrait: EntityPortrait.Pose? = null

    /** rendering/shaders-core 5: [base] under the perspective model-view layering of [bias] (positive toward the camera), about the eye in world space; a portrait keeps [base]. */
    fun layer(base: MMat4f, bias: Float): MMat4f {
        if (portrait != null) return base
        val camera = renderer.context.camera
        return MMat4f(CameraUtil.layering(bias, Vec3f(camera.view.view.eyePosition - camera.offset.offset))).apply { this *= base.unsafe }
    }

    fun <T : EntityRenderFeature> T.register(): T {
        features += this
        return this
    }

    protected open fun updateMatrix(delta: Duration) {
        if (portrait != null) return matrix.clearAssign()
        val offset = renderer.context.camera.offset.offset
        val position = positionOverride ?: entity.renderInfo.position

        matrix.apply {
            clearAssign()
            translateAssign((position.x - offset.x).toFloat(), (position.y - offset.y).toFloat(), (position.z - offset.z).toFloat())
            display?.let { this *= it.transform }
        }
    }

    fun update(time: ValueTimeMark) {
        val delta = if (this.update == TimeUtil.NULL) Duration.ZERO else (time - update)
        update(time, delta)
        name.extract()
        if (portrait == null) features.compute()
        this.update = time
    }

    open fun update(time: ValueTimeMark, delta: Duration) {
        updateRenderInfo()
        updateMatrix(delta)
        light = if (portrait != null) LightLevel.MAX else display?.light ?: lightOverride ?: getCurrentLight()
        submitModels()
        if (portrait == null) features.update(delta)
    }

    /** Submits the models of this frame, before the features update and take their transforms. */
    protected open fun submitModels() = Unit

    open fun updateRenderInfo() {
        distance2 = Vec3dUtil.distance2(renderer.context.camera.view.view.eyePosition, entity.physics.position)
        if (portrait == null) entity.draw()
    }

    /** A2 to A8 at the entity's partial tick. */
    protected open fun getCurrentLight(): LightLevel = EntityLight.light(entity, entity.renderInfo.partial, entity.session.world::getLight)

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

    /** The flame and both label lines have their own visibility rules, independent of model invisibility. */
    open fun collect(drawer: EntityDrawer) {
        if (!isHidden()) return features.collect(drawer)
        if (flame.isVisible()) flame.collect(drawer)
        if (leash.isVisible()) leash.collect(drawer)
        if (name.isVisible()) name.collect(drawer)
    }

    open fun isHidden() = !isVisibleTo(renderer.context.requireSession().player)

    open fun isVisibleTo(player: PlayerEntity) = invisibleOverride?.let { entity.isVisibleTo(player, it) } ?: entity.isVisibleTo(player)
    open fun isVisible() = visibility >= EntityVisibilityLevels.VISIBLE && display?.drawn != false && isCameraVisible()

    /** Spec rendering/camera rule 38, other/gaps-8 statements 21.3 and 21.4. */
    fun isCameraVisible(): Boolean {
        val camera = renderer.context.requireSession().camera.entity
        return VisibilityManager.cameraVisible(entity === camera, renderer.context.camera.view.view.renderSelf, entity is LivingEntity && entity.isSleeping, entity is LocalPlayerEntity)
    }

    /** Renderers never frustum-culled (spec other/gaps-8 statement 22.2). */
    open val cullingExempt: Boolean get() = false

    /** Whether the features leave out what is outside of the picture, as the entity itself is not culled. */
    open val cullsContent: Boolean get() = false

    /** The renderer's culling box at [partial] before the 0.5 block growth (rendering/entity-models): the interpolated bounding box. */
    open fun cullingBox(partial: Float): AABB? = entity.defaultAABB?.plus(interpolatedPosition(partial))

    /** Whether [cullingVisible] tests [cullingBox] because the renderer changes the box beyond the generic interpolation. */
    protected open val usesCullingBox: Boolean get() = false

    /** Whether the grown [cullingBox] at [partial] touches [frustum] (VisibilityManager statement 22.3), without allocating the interpolated bounding box. */
    open fun cullingVisible(partial: Float, frustum: FrustumCulling): Boolean {
        if (usesCullingBox) return VisibilityManager.visible(frustum, cullingBox(partial), entity.physics.position)
        val box = entity.defaultAABB ?: return VisibilityManager.visible(frustum, null, entity.physics.position)
        val delta = partial.toDouble()
        val old = entity.physics.oldPosition
        val position = entity.physics.position
        val x = interpolateLinear(delta, old.x, position.x)
        val y = interpolateLinear(delta, old.y, position.y)
        val z = interpolateLinear(delta, old.z, position.z)
        return VisibilityManager.cullingBox(box.min.x + x, box.min.y + y, box.min.z + z, box.max.x + x, box.max.y + y, box.max.z + z, position, frustum::containsBox)
    }

    /** A box that keeps the renderer drawn while it is visible even when the culling box is not, such as a guardian's beam (rendering/entity-models behavior 105). */
    open fun attachedBox(): AABB? = null

    protected fun interpolatedPosition(partial: Float): Vec3d = Vec3dUtil.interpolateLinear(partial.toDouble(), entity.physics.oldPosition, entity.physics.position)

    open fun updateVisibility(level: EntityVisibilityLevels) {
        this.visibility = level
        features.updateVisibility(level)
    }
}

private val SINGLE = arrayOf(Vec3f.EMPTY)
private val SEQUENCE = AtomicLong()
