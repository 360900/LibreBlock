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

package org.libreblock.gui.rendering.entities.draw

import de.bixilon.kutil.concurrent.lock.Lock
import de.bixilon.kutil.concurrent.lock.LockUtil.locked
import org.libreblock.data.abilities.Gamemodes
import org.libreblock.gui.rendering.entities.EntitiesRenderer
import org.libreblock.gui.rendering.input.key.manager.binding.BindingsManager
import org.libreblock.gui.rendering.entities.feature.EntityRenderFeature
import org.libreblock.gui.rendering.entities.feature.FeatureDrawable
import org.libreblock.gui.rendering.entities.feature.OutlinedFeature
import org.libreblock.gui.rendering.entities.feature.OutlinedMeshFeature
import org.libreblock.gui.rendering.entities.feature.text.BillboardTextFeature
import org.libreblock.gui.rendering.entities.feature.text.WorldText
import org.libreblock.gui.rendering.entities.model.code.ModelDrawFeature
import org.libreblock.gui.rendering.entities.renderer.EntityRenderer
import org.libreblock.gui.rendering.post.EntityOutline
import org.libreblock.gui.rendering.entities.visibility.EntityLayer
import org.libreblock.gui.rendering.system.base.layer.LayerTransparency

class EntityDrawer(
    val renderer: EntitiesRenderer,
) {
    private val lock = Lock.lock()
    private val layers = HashMap<EntityLayer, ArrayList<FeatureDrawable>>()

    var size = 0
        private set

    fun registerLayers() {
        for (layer in EntityLayer.LAYERS) {
            renderer.layers.register(layer, null, { layers[layer]?.draw(layer) })
        }
    }

    private fun ArrayList<FeatureDrawable>.sort(order: EntityLayer.EntitySortOrders) {
        this.sortWith { a, b ->
            var sort = a.compareTo(b)
            if (sort != 0) return@sortWith sort

            sort = a.distance2.compareTo(b.distance2) * order.sign
            if (sort != 0) return@sortWith sort

            return@sortWith a.sequence.compareTo(b.sequence)

        }
    }

    private val FeatureDrawable.sequence get() = (this as? EntityRenderFeature)?.renderer?.sequence ?: 0L

    /** Every translucent drawable of a pickup animation copy, whatever its entity, draws in [EntityLayer.Pickup], after the particle billboards; its name tags keep the world text phases. */
    private fun EntityLayer.forPickup(drawable: FeatureDrawable): EntityLayer {
        if (this != EntityLayer.Translucent && this != EntityLayer.TranslucentBelow && this != EntityLayer.TranslucentBlocks || drawable is BillboardTextFeature.Pass) return this
        return if ((drawable as? EntityRenderFeature)?.renderer?.pickup == true) EntityLayer.Pickup else this
    }

    private fun ArrayList<FeatureDrawable>.draw(layer: EntityLayer) {
        if (layer === EntityLayer.SeeThrough) return forEach { it.draw() }
        var index = 0
        while (index < size) {
            val first = this[index]
            if (first is ModelDrawFeature.Bucket) {
                val models = ArrayList<ModelDrawFeature.Bucket>()
                while (index < size) {
                    val model = this[index] as? ModelDrawFeature.Bucket ?: break
                    if (model.compareTo(first) != 0) break
                    models += model
                    index++
                }
                ModelBatches.draw(models, ordered = layer.transparency == LayerTransparency.TRANSLUCENT)
                continue
            }
            if (first !is WorldText) {
                first.draw()
                index++
                continue
            }
            val texts = ArrayList<WorldText>()
            while (index < size) {
                val text = this[index] as? WorldText ?: break
                if (text.compareTo(first) != 0) break
                texts += text
                index++
            }
            for ((text, page) in WorldText.merge(texts)) text.draw(page)
        }
    }

    fun prepare() {
        var size = 0
        for ((layer, features) in this.layers) {
            for (feature in features) {
                feature.prepare()
                size++
            }
            features.sort(layer.sort)
        }
        this.size = size
    }


    /**
     * Skeletal draws of this frame that carry a nonzero outline colour, with that colour.
     */
    fun outlines(): List<Pair<OutlinedFeature.Outline, Int>> {
        val outlines = ArrayList<Pair<OutlinedFeature.Outline, Int>>()
        outlined<OutlinedFeature>({ it.renderer }) { feature, color -> for (instance in feature.outlineInstances) outlines += instance to color }
        return outlines
    }

    /** Item and block meshes of this frame that carry a nonzero outline colour, with that colour. */
    fun meshOutlines(): List<Pair<OutlinedMeshFeature, Int>> {
        val outlines = ArrayList<Pair<OutlinedMeshFeature, Int>>()
        outlined<OutlinedMeshFeature>({ it.renderer }) { feature, color -> outlines += feature to color }
        return outlines
    }

    private inline fun <reified F> outlined(owner: (F) -> EntityRenderer<*>, add: (F, Int) -> Unit) {
        val localSpectator = renderer.session.player.gamemode == Gamemodes.SPECTATOR
        val outlinesKeyHeld = renderer.context.input.bindings.isDown(BindingsManager.SPECTATOR_OUTLINES)
        for (layer in EntityLayer.LAYERS) { // in draw order, the map has none
            val features = this.layers[layer] ?: continue
            for (feature in features) {
                if (feature !is F) continue
                val owner = owner(feature)
                if (owner.pickup) continue
                val color = EntityOutline.color(owner.entity, localSpectator, outlinesKeyHeld)
                if (color != 0) add(feature, color)
            }
        }
    }


    fun clear() {
        // don't remove array lists (reduce useless allocations)
        for ((_, features) in this.layers) {
            features.clear()
        }
    }

    operator fun plusAssign(drawable: FeatureDrawable) = lock.locked {
        val layer = drawable.layer.forPickup(drawable)
        this.layers.getOrPut(layer) { ArrayList(100) } += drawable
    }
}
