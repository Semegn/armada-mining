package com.armadamining.app

import com.armadamining.core.Clock
import com.armadamining.core.Supabase
import com.armadamining.core.thumbPath

/**
 * Sample photos are private files; Supabase gives links that work for an hour. Links are kept for
 * most of that hour, so scrolling a list back and forth doesn't ask for them again.
 */
class PhotoLinks(private val supabase: Supabase) {
    private class Link(val url: String, val until: Long)

    private val links = HashMap<String, Link>()

    private fun kept(path: String): String? = links[path]?.takeIf { it.until > Clock.now() }?.url

    private fun keep(path: String, url: String) { links[path] = Link(url, Clock.now() + 50 * 60_000) }

    /** The previews of some photos. A photo saved before previews existed has none (null). */
    suspend fun previews(photos: List<String>): Map<String, String?> {
        val missing = photos.filter { kept(thumbPath(it)) == null }
        if (missing.isNotEmpty()) supabase.signedUrls(missing.map(::thumbPath))?.forEachIndexed { i, url -> if (url != null) keep(thumbPath(missing[i]), url) }
        return photos.associateWith { kept(thumbPath(it)) }
    }

    suspend fun full(photo: String): String? = kept(photo) ?: supabase.signedUrl(photo)?.also { keep(photo, it) }
}
