/*
 * SPDX-FileCopyrightText: 2025 Loowiz <loowiz@envs.net>
 *
 *  SPDX-License-Identifier: AGPL-3.0-only
 */

package com.example.photoswooper.data.models

import android.net.Uri
import android.os.Build
import android.os.Parcelable
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import com.example.photoswooper.R
import com.example.photoswooper.data.database.MediaEntity
import kotlinx.parcelize.Parcelize
import java.math.RoundingMode
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

enum class MediaType {
    PHOTO,
    VIDEO
}

enum class MediaStatus(@param:DrawableRes val iconDrawableId: Int) {
    UNSET(R.drawable.x),
    DELETE(R.drawable.trash),
    KEEP(R.drawable.bookmark_simple),
    SNOOZE(R.drawable.hourglass_high),
    HIDE(R.drawable.checks) // Used when an item is deleted so shouldnt be attempted to be fetched
}

/**
 * Class used within the application for media currently in the list to be swiped on
 *
 * @param id The ID of the media, as assigned by MediaStore
 * @param uri The uri for the media in the MediaStore.
 * @param fileHash The calculated fileHash of the media file (currently unused due to memory usage issues. See [com.example.photoswooper.utils.calculateMediaHash])
 * @param location The geographical location where the photo/video was taken. Stored in an array as [lat, long]
 * @param filePath The absolute filepath of the media file
 * @param title The title of the media file, usually just set as the file name
 * @param resolution The resolution of the photo/video stored as a string e.g. 1920x1080
 * @param decodingError Whether an error has occurred when trying to load/display the media to the user in [com.example.photoswooper.ui.components.SwipeableMediaWithIndicatorIcons]
 * */
@Parcelize
data class Media(
    val id: Long,
    val uri: Uri,
    val fileHash: String,
    val dateTaken: Long?,
    val size: Long,
    val type: MediaType,
    val location: DoubleArray?,
    val album: String?,
    val filePath: String?,
    val description: String?,
    val title: String?,
    val resolution: String?,
    val status: MediaStatus,
    val decodingError: String? = null,
) : Parcelable {
    fun getFormattedDate(): String {
        return if (dateTaken != null) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                LocalDateTime.ofInstant(Instant.ofEpochMilli(dateTaken), ZoneId.systemDefault()).toString()
                    .substringBefore("T")
            } else {
                DateFormat.format("yyyy-MM-dd", dateTaken).toString()
            }
        } else {
            ""
        }
    }

    fun getFormattedLocation() = location?.joinToString(", ") {
        it.toBigDecimal().setScale(3, RoundingMode.HALF_UP).toString()
    }

    fun getMediaStatusEntity(statisticsEnabled: Boolean): MediaEntity {
        return MediaEntity(
            fileHash = fileHash,
            mediaStoreId = id,
            status = status,
            type = type,
            size = size,
            dateModified = if (statisticsEnabled) System.currentTimeMillis() else 0,
        )
    }

    /* Recommended override: location is an Array so contentEquals should be used for that, not just equals */
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (javaClass != other?.javaClass) return false

        other as Media

        if (id != other.id) return false
        if (dateTaken != other.dateTaken) return false
        if (size != other.size) return false
        if (uri != other.uri) return false
        if (fileHash != other.fileHash) return false
        if (!location.contentEquals(other.location)) return false
        if (album != other.album) return false
        if (description != other.description) return false
        if (title != other.title) return false
        if (resolution != other.resolution) return false
        if (status != other.status) return false

        return true
    }

    /* Recommended override: location is an Array so contentEquals should be used for that, not just equals */
    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + (dateTaken?.hashCode() ?: 0)
        result = 31 * result + size.hashCode()
        result = 31 * result + uri.hashCode()
        result = 31 * result + fileHash.hashCode()
        result = 31 * result + (location?.contentHashCode() ?: 0)
        result = 31 * result + (album?.hashCode() ?: 0)
        result = 31 * result + (description?.hashCode() ?: 0)
        result = 31 * result + (title?.hashCode() ?: 0)
        result = 31 * result + (resolution?.hashCode() ?: 0)
        result = 31 * result + status.hashCode()
        return result
    }
}