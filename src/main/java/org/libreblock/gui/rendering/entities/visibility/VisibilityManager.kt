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

package org.libreblock.gui.rendering.entities.visibility

import de.bixilon.kmath.vec.vec3.d.Vec3d
import de.bixilon.kutil.observer.DataObserver.Companion.observe
import de.bixilon.kutil.observer.ObserverOwner
import org.libreblock.config.options.GameOptionsManager
import org.libreblock.config.options.OptionsSpec
import org.libreblock.data.entities.entities.Entity
import org.libreblock.data.registries.shapes.aabb.AABB
import org.libreblock.data.world.chunk.ChunkSize
import org.libreblock.data.world.chunk.light.engine.CheckSet
import org.libreblock.data.world.positions.BlockPosition
import org.libreblock.data.world.view.ViewDistanceChangeEvent
import org.libreblock.gui.rendering.camera.frustum.FrustumCulling
import org.libreblock.gui.rendering.chunk.ChunkRenderer
import org.libreblock.gui.rendering.chunk.fade.ChunkFade
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.util.vec.vec3.Vec3dUtil
import org.libreblock.modding.event.listener.CallbackEventListener.Companion.listen
import java.util.concurrent.atomic.AtomicReferenceArray
import kotlin.math.max
import kotlin.math.min

/** The entity distance gate, the pipeline gates and the frustum test of spec other/gaps-8 Part 4. */
class VisibilityManager(val renderer: EntitiesRenderer) : ObserverOwner {
    override val heldObservers = ObserverOwner.holder()
    private val frustum = renderer.context.camera.frustum
    private var renderDistance = Double.MAX_VALUE
    private var viewScale = 1.0
    private var chunks: ChunkRenderer? = null

    /** The view scale k stored once per frame before the entity pass (statement 20). */
    var scale = 1.0
        private set
    private var camera = Vec3d.EMPTY

    fun init() {
        renderer.context.events.listen<ViewDistanceChangeEvent> { updateViewDistance(server = it.viewDistance) }
        renderer.profile.general::renderDistance.observe(this, true) { updateViewDistance(entity = it) }
    }

    private fun updateViewDistance(entity: Int = renderer.profile.general.renderDistance, server: Int = renderer.session.world.view.viewDistance) {
        this.renderDistance = limit(entity)
        this.viewScale = viewScale(entity, server)
    }

    fun update() {
        frame++
        scale = viewScale * GameOptionsManager.options.entityDistanceScaling.value
        camera = renderer.context.camera.view.view.eyePosition
    }

    /** What [testSection] found for a section in frame [frame]. */
    private class SectionTest(val frame: Int, val section: Long, val visible: Boolean)

    /** Many entities share few sections; a slot is replaced as a whole, so the workers need no lock. */
    private val tests = AtomicReferenceArray<SectionTest?>(SECTION_TESTS)
    private var frame = 0

    private fun sectionVisible(position: BlockPosition): Boolean {
        val dimension = renderer.session.world.dimension
        if (position.y < dimension.minY || position.y > dimension.maxY) return testSection(position)
        val section = position.sectionPosition.raw
        val slot = CheckSet.mix(section).toInt() and (SECTION_TESTS - 1)
        tests.get(slot)?.let { if (it.frame == frame && it.section == section) return it.visible }
        return testSection(position).also { tests.set(slot, SectionTest(frame, section, it)) }
    }

    /** Entities outside the build height are always drawn, others once their section is compiled and has faded in far enough. */
    private fun testSection(position: BlockPosition): Boolean {
        val dimension = renderer.session.world.dimension
        val chunks = chunks ?: renderer.context.renderer[ChunkRenderer]?.also { chunks = it } ?: return true
        return sectionGate(position.y < dimension.minY || position.y > dimension.maxY, chunks.sections.hasMesh(position.sectionPosition), chunks.getSectionVisibility(position))
    }

    private fun AABB.visible() = this in frustum

    /** Statement 22: distance gate, culling exemption, grown culling box, then the leash holder. */
    private fun rendererTest(renderer: EntityRenderer<*>): EntityVisibilityLevels {
        val entity = renderer.entity
        if (!entity.rendersAt(Vec3dUtil.distance2(entity.physics.position, camera), scale)) return EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE
        if (renderer.cullingExempt) return EntityVisibilityLevels.VISIBLE
        val partial = entity.renderInfo.partial()
        if (renderer.cullingVisible(partial, frustum) || renderer.attachedBox()?.visible() == true) return EntityVisibilityLevels.VISIBLE
        val holder = entity.attachment.leashHolder ?: return EntityVisibilityLevels.OUT_OF_FRUSTUM
        val box = cullingBox(renderer.cullingBox(partial), entity.physics.position)
        val holderBox = holder.renderer?.let { it.cullingBox(holder.renderInfo.partial()) } ?: return EntityVisibilityLevels.OUT_OF_FRUSTUM
        if (holderBox.visible() || enclosing(box, holderBox).visible()) return EntityVisibilityLevels.VISIBLE
        return EntityVisibilityLevels.OUT_OF_FRUSTUM
    }

    private fun ridesOn(entity: Entity): Boolean {
        var vehicle = renderer.session.player.attachment.vehicle
        while (vehicle != null) {
            if (vehicle === entity) return true
            vehicle = vehicle.attachment.vehicle
        }
        return false
    }

    /** Statement 21; the camera entity rules (21.3 and 21.4) are the renderer's. */
    fun getVisibilityLevel(renderer: EntityRenderer<*>): EntityVisibilityLevels {
        val entity = renderer.entity
        val riding = ridesOn(entity)
        if (!riding && Vec3dUtil.distance2(entity.physics.position, camera) >= renderDistance) return EntityVisibilityLevels.OUT_OF_VIEW_DISTANCE
        val test = rendererTest(renderer)
        if (test != EntityVisibilityLevels.VISIBLE && !riding) return test
        if (!sectionVisible(entity.physics.positionInfo.position)) return EntityVisibilityLevels.OUT_OF_FRUSTUM
        return EntityVisibilityLevels.VISIBLE
    }

    companion object {
        private const val SECTION_TESTS = 512
        const val GROWTH = 0.5
        const val FALLBACK = 2.0

        /** The squared block limit of the profile's own entity distance; none while it is automatic (below 0), then only the rule of ui/options-video applies. */
        fun limit(chunks: Int) = if (chunks < 0) Double.MAX_VALUE else (chunks * ChunkSize.SECTION_LENGTH).toDouble().let { it * it }

        /** Entity view scale of ui/options-video at entity distance scaling 1. */
        fun viewScale(client: Int, server: Int) = OptionsSpec.entityViewScale(if (client < 0) server else OptionsSpec.effectiveRenderDistance(client, server), 1.0)

        /** Statements 21.3 and 21.4: the camera entity is drawn only detached or sleeping, the local player only as the camera entity. */
        fun cameraVisible(camera: Boolean, detached: Boolean, sleeping: Boolean, localPlayer: Boolean) = if (camera) detached || sleeping else !localPlayer

        /** Statement 21.2. */
        fun sectionGate(outsideBuildHeight: Boolean, compiled: Boolean, fade: Float) = outsideBuildHeight || (compiled && fade >= ChunkFade.ENTITY_VISIBILITY)

        /** Statement 22.3: [box] grown by 0.5 blocks, or the 4 by 4 by 4 box around [position] when it is missing, not a number or of average edge 0. */
        fun cullingBox(box: AABB?, position: Vec3d): AABB = if (box == null) fallback(position, ::AABB) else cullingBox(box.min.x, box.min.y, box.min.z, box.max.x, box.max.y, box.max.z, position, ::AABB)

        /** [cullingBox] of the box from (minX, minY, minZ) to (maxX, maxY, maxZ), handed to [box] instead of allocated. */
        inline fun <T> cullingBox(minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double, position: Vec3d, box: (Double, Double, Double, Double, Double, Double) -> T): T {
            if (invalid(minX, minY, minZ, maxX, maxY, maxZ)) return fallback(position, box)
            return box(minX - GROWTH, minY - GROWTH, minZ - GROWTH, maxX + GROWTH, maxY + GROWTH, maxZ + GROWTH)
        }

        inline fun <T> fallback(position: Vec3d, box: (Double, Double, Double, Double, Double, Double) -> T) = box(position.x - FALLBACK, position.y - FALLBACK, position.z - FALLBACK, position.x + FALLBACK, position.y + FALLBACK, position.z + FALLBACK)

        fun invalid(minX: Double, minY: Double, minZ: Double, maxX: Double, maxY: Double, maxZ: Double) = minX.isNaN() || minY.isNaN() || minZ.isNaN() || maxX.isNaN() || maxY.isNaN() || maxZ.isNaN() || ((maxX - minX) + (maxY - minY) + (maxZ - minZ)) / 3.0 == 0.0

        /** Whether [cullingBox] of [box] touches [frustum]. */
        fun visible(frustum: FrustumCulling, box: AABB?, position: Vec3d) = if (box == null) fallback(position, frustum::containsBox) else cullingBox(box.min.x, box.min.y, box.min.z, box.max.x, box.max.y, box.max.z, position, frustum::containsBox)

        /** Statement 23. */
        fun averageEdge(box: AABB) = ((box.max.x - box.min.x) + (box.max.y - box.min.y) + (box.max.z - box.min.z)) / 3.0

        fun enclosing(a: AABB, b: AABB) = AABB(min(a.min.x, b.min.x), min(a.min.y, b.min.y), min(a.min.z, b.min.z), max(a.max.x, b.max.x), max(a.max.y, b.max.y), max(a.max.z, b.max.z))
    }
}
