package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "tracks")
data class TrackEntity(
  @PrimaryKey val id: String,
  val title: String,
  val artist: String,
  val album: String,
  val folder: String,
  val durationMs: Long,
  val mediaUri: String,
  val artworkUri: String?,
  val isOnline: Boolean,
  val category: String,
  val language: String,
  val isFavorite: Boolean = false,
  val lastPlayedAt: Long = 0L,
  val playCount: Int = 0,
  val lyrics: String? = null,
  val cachedAt: Long = System.currentTimeMillis(),
  val resolvedStreamUrl: String? = null,
  val resolvedStreamAt: Long = 0L,
)

@Entity(tableName = "cached_search_queries")
data class CachedSearchQueryEntity(
  @PrimaryKey val cacheKey: String,
  val category: String,
  val language: String,
  val queryText: String,
  val resultCount: Int = 0,
  val cachedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "search_cache_tracks",
  primaryKeys = ["cacheKey", "trackId"],
  indices = [
    Index(value = ["cacheKey"]),
    Index(value = ["trackId"]),
  ],
)
data class SearchCacheTrackCrossRef(
  val cacheKey: String,
  val trackId: String,
  val rankOrder: Int = 0,
  val cachedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val name: String,
  val description: String = "",
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "playlist_tracks", primaryKeys = ["playlistId", "trackId"])
data class PlaylistTrackCrossRef(
  val playlistId: Long,
  val trackId: String,
  val addedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "books")
data class BookEntity(
  @PrimaryKey val id: String,
  val title: String,
  val author: String,
  val language: String,
  val category: String,
  val description: String,
  val coverUrl: String?,
  val downloadUrl: String?,
  val format: String, // "EPUB", "PDF", "TXT", "AUDIOBOOK"
  val isAudiobook: Boolean = false,
  val audiobookStreamUrlsJson: String? = null,
  val localFilePath: String? = null,
  val isDownloaded: Boolean = false,
  val lastReadPage: Int = 0,
  val lastReadChapter: Int = 0,
  val totalPagesOrChapters: Int = 1,
  val lastOpenedAt: Long = 0L,
  val sourceLicense: String = "Public Domain / Open Access",
)

@Entity(tableName = "book_annotations")
data class BookAnnotationEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0,
  val bookId: String,
  val chapterIndex: Int,
  val pageOrParagraphIndex: Int,
  val snippet: String,
  val isBookmark: Boolean,
  val isHighlight: Boolean,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "videos")
data class VideoEntity(
  @PrimaryKey val id: String,
  val title: String,
  val mediaUri: String,
  val artworkUri: String? = null,
  val durationMs: Long = 0L,
  val folder: String = "Device Videos",
  val isOnline: Boolean = false,
  val category: String = "Offline",
  val resolutionLabel: String = "HD",
  val subtitleUri: String? = null,
  val lastPositionMs: Long = 0L,
  val addedAt: Long = System.currentTimeMillis(),
)

const val MIN_SONG_DURATION_MS = 60_000L

