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

package org.libreblock.gui.eros.main.profiles.type

import de.bixilon.kutil.cast.CastUtil.unsafeCast
import de.bixilon.kutil.collections.map.bi.AbstractMutableBiMap
import de.bixilon.kutil.observer.map.MapChange
import de.bixilon.kutil.observer.map.bi.BiMapObserver.Companion.observeBiMap
import org.libreblock.config.profile.profiles.Profile
import org.libreblock.config.profile.storage.StorageProfileManager
import org.libreblock.data.language.IntegratedLanguage
import org.libreblock.data.registries.identified.Namespaces.libreblock
import org.libreblock.gui.eros.card.AbstractCardController
import org.libreblock.gui.eros.card.CardFactory
import org.libreblock.gui.eros.util.JavaFXUtil
import org.libreblock.gui.eros.util.JavaFXUtil.text
import javafx.fxml.FXML
import javafx.scene.text.TextFlow
import org.kordamp.ikonli.javafx.FontIcon
import kotlin.reflect.KProperty0

class ProfilesTypeCardController : AbstractCardController<StorageProfileManager<*>>() {
    @FXML private lateinit var iconFX: FontIcon
    @FXML private lateinit var headerFX: TextFlow
    @FXML private lateinit var textFX: TextFlow

    override fun updateItem(item: StorageProfileManager<*>?, empty: Boolean) {
        val previous = this.item
        super.updateItem(item, empty)
        item ?: return
        if (previous === item) {
            return
        }


        iconFX.isVisible = true

        iconFX.iconCode = item.type.icon
        headerFX.text = IntegratedLanguage.LANGUAGE.forceTranslate(item.type.identifier)

        recalculate(item)
        item::profiles.observeBiMapFX(this) { recalculate(item) }
    }

    private fun recalculate(item: StorageProfileManager<*>) {
        textFX.text = "${item.profiles.size} profiles"
    }


    override fun clear() {
        iconFX.isVisible = false
        headerFX.children.clear()
        textFX.children.clear()
    }

    companion object : CardFactory<ProfilesTypeCardController> {
        override val LAYOUT = libreblock("eros/main/profiles/profiles_type_card.fxml")


        private fun <K> KProperty0<AbstractMutableBiMap<K, *>>.observeBiMapFX(owner: Any, observer: (MapChange<K, Profile>) -> Unit) {
            this.unsafeCast<KProperty0<AbstractMutableBiMap<K, Profile>>>().observeBiMap(owner) { JavaFXUtil.runLater { observer(it) } }
        }
    }
}
