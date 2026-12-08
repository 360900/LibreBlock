/*
 * KUtil
 * Copyright (C) 2021-2022 Moritz Zwerger
 *
 * This program is free software: you can redistribute it and/or modify it under the terms of the GNU General Public License as published by the Free Software Foundation, either version 3 of the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful, but WITHOUT ANY WARRANTY; without even the implied warranty of MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE. See the GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License along with this program. If not, see <https://www.gnu.org/licenses/>.
 */

package de.bixilon.kutil.uri

import java.net.URI

object URIUtil {

    inline fun String.toURI(): URI {
        return URI(this)
    }

    fun URI.checkWeb() {
        if (this.scheme != "http" && this.scheme != "https") {
            throw IllegalArgumentException("URI is not a web address: $this")
        }
    }

    operator fun URI.div(path: String): URI = this.with(path = (this.path?.trimEnd('/') ?: "") + '/' + path.trimStart('/'))

    fun URI.with(scheme: String? = this.scheme, userInfo: String? = this.userInfo, host: String? = this.host, port: Int = this.port, path: String = this.path, query: String? = this.query, fragment: String? = this.fragment): URI {
        return URI(scheme, userInfo, host, port, path, query, fragment)
    }
}
