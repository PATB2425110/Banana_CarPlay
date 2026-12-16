package com.dbtool.carplay.ecarx.media

import com.dbtool.carplay.api.media.CarNowPlaying

/** Compare known item identities across partial metadata and lyric updates. */
internal class MediaTrackContinuity {
    private var knownQueue: Int? = null
    private var knownMediaId: String? = null

    fun observe(now: CarNowPlaying): Boolean {
        val queue = now.trackNumber
        val mediaId = now.mediaId?.takeIf(String::isNotBlank)
        val queueChanged = knownQueue != null && queue != null && knownQueue != queue
        val mediaIdChanged = knownMediaId != null && mediaId != null && knownMediaId != mediaId
        // A new item without a queue number must not inherit the old item's number.
        if (queue != null || mediaIdChanged) knownQueue = queue
        if (mediaId != null) knownMediaId = mediaId
        return queueChanged || mediaIdChanged
    }

    fun reset() {
        knownQueue = null
        knownMediaId = null
    }
}
