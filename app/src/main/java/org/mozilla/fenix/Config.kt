/* This Source Code Form is subject to the terms of the Mozilla Public
 * License, v. 2.0. If a copy of the MPL was not distributed with this
 * file, You can obtain one at http://mozilla.org/MPL/2.0/. */

package org.mozilla.fenix

enum class ReleaseChannel {
    Debug,
    ZenoDebug,
    Nightly,
    Beta,
    Release,
    ZenoRelease
    ;

    val isReleased: Boolean
        get() = when (this) {
            Debug -> false
            ZenoDebug -> false
            else -> true
        }

    /**
     * True if this is a debug release channel, false otherwise.
     *
     * This constant should often be used instead of [BuildConfig.DEBUG], which indicates if the `debuggable` flag is
     * set which can be true even on released channel builds (e.g. performance).
     */
    val isDebug: Boolean
        get() = !this.isReleased

    val isReleaseOrBeta: Boolean
        get() = this == Release || this == Beta || this == ZenoRelease

    val isRelease: Boolean
        get() = when (this) {
            Release -> true
            ZenoRelease -> true
            else -> false
        }

    val isBeta: Boolean
        get() = this == Beta

    val isNightlyOrDebug: Boolean
        get() = this == Debug || this == Nightly || this == ZenoDebug

    /**
     * Is this a Zeno release channel?
     */
    val isZeno: Boolean
        get() = when (this) {
            ZenoDebug -> true
            ZenoRelease -> true
            else -> false
        }
}

object Config {
    val channel = when (BuildConfig.BUILD_TYPE) {
        "debug" -> ReleaseChannel.Debug
        "nightly", "benchmark" -> ReleaseChannel.Nightly
        "beta" -> ReleaseChannel.Beta
        "release" -> ReleaseChannel.Release
        "zenoDebug" -> ReleaseChannel.ZenoDebug
        "zenoRelease" -> ReleaseChannel.ZenoRelease
        else -> {
            throw IllegalStateException("Unknown build type: ${BuildConfig.BUILD_TYPE}")
        }
    }
}
