package com.vuhpquang.zentask.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A newer release that has a build for this platform. */
data class AvailableUpdate(val version: String, val downloadUrl: String, val notes: String)

/**
 * In-app updates read the latest GitHub release of [REPO] (tag `vX.Y.Z`, marked Latest). Each platform
 * downloads its own asset from that release, attached by `scripts/release.sh`.
 */
object AppUpdates {
    const val REPO = "vuhpquang/zentask"
    const val LATEST_URL = "https://api.github.com/repos/$REPO/releases/latest"

    /** Recent releases, newest first: the watch looks for its own `wear-v…` tag among them. */
    const val RELEASES_URL = "https://api.github.com/repos/$REPO/releases?per_page=100"

    /** One release by its tag: `TAGGED_URL + "desktop-v1.0.0"`. */
    const val TAGGED_URL = "https://api.github.com/repos/$REPO/releases/tags/"

    /**
     * The Wear OS app has its own version line (owner, 2026-12-19: Watch app 0.1.0): tags `wear-vX.Y.Z`, never marked
     * Latest, so the Mac and phone updaters (which read [LATEST_URL]) never see them.
     */
    const val WEAR_TAG_PREFIX = "wear-v"

    /**
     * The Windows and Linux desktop app has its own version line too (`desktop-vX.Y.Z` tags, never Latest), like the watch.
     */
    const val DESKTOP_TAG_PREFIX = "desktop-v"

    /** Checksums of the desktop release files (`sha256sum` format), attached next to them. */
    const val DESKTOP_CHECKSUMS_FILE = "SHA256SUMS"

    /** The Ed25519 signature of [DESKTOP_CHECKSUMS_FILE], made on the owner's Mac and attached after the build. */
    const val DESKTOP_CHECKSUMS_SIGNATURE = "SHA256SUMS.sig"

    enum class Platform { MAC, ANDROID, WINDOWS, LINUX, WEAR }

    /** The release asset name for [platform] at [version]. */
    fun assetName(platform: Platform, version: String): String = when (platform) {
        Platform.MAC -> "ZenTask-$version.zip"
        Platform.ANDROID -> "ZenTask-$version-android.apk"
        Platform.WINDOWS -> "ZenTask-$version-windows.msi"
        Platform.LINUX -> "ZenTask-$version-linux.deb"
        Platform.WEAR -> "ZenTask-Wear-$version.apk"
    }

    /** Numeric dotted comparison; anything after "-" is ignored. */
    fun isNewer(candidate: String, current: String): Boolean {
        fun parts(v: String) = v.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val a = parts(candidate)
        val b = parts(current)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** The update in [releaseJson] (the `/releases/latest` body) for [platform], or null when there's none. */
    fun parse(releaseJson: String, platform: Platform, currentVersion: String): AvailableUpdate? {
        val release = json.decodeFromString(Release.serializer(), releaseJson)
        val version = release.tag.trimStart('v', 'V')
        if (!isNewer(version, currentVersion)) return null
        val asset = release.assets.firstOrNull { it.name == assetName(platform, version) } ?: return null
        return AvailableUpdate(version, asset.url, release.body.orEmpty())
    }

    /**
     * The newest published release in [releasesJson] (the `/releases` list) whose tag starts with [tagPrefix] and that
     * carries [platform]'s asset, if it is newer than [currentVersion]. Drafts and pre-releases are skipped.
     */
    fun parseTagged(releasesJson: String, tagPrefix: String, platform: Platform, currentVersion: String): AvailableUpdate? {
        val releases = json.decodeFromString(kotlinx.serialization.builtins.ListSerializer(Release.serializer()), releasesJson)
        val newest = releases
            .filter { !it.draft && !it.prerelease && it.tag.startsWith(tagPrefix) }
            .maxWithOrNull { a, b -> if (isNewer(a.tag.removePrefix(tagPrefix), b.tag.removePrefix(tagPrefix))) 1 else -1 }
            ?: return null
        val version = newest.tag.removePrefix(tagPrefix)
        if (!isNewer(version, currentVersion)) return null
        val asset = newest.assets.firstOrNull { it.name == assetName(platform, version) } ?: return null
        return AvailableUpdate(version, asset.url, newest.body.orEmpty())
    }

    /** What a release says about itself, from [releaseJson] (the `/releases/tags/…` body). */
    fun notes(releaseJson: String): String = json.decodeFromString(Release.serializer(), releaseJson).body.orEmpty()

    private val json = Json { ignoreUnknownKeys = true }

    @Serializable
    private data class Release(
        @SerialName("tag_name") val tag: String,
        val body: String? = null,
        val assets: List<Asset> = emptyList(),
        val draft: Boolean = false,
        val prerelease: Boolean = false,
    )

    @Serializable
    private data class Asset(val name: String, @SerialName("browser_download_url") val url: String)
}
