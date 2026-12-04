package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MmsDao {
  @Query("SELECT * FROM tracks WHERE isOnline = 0 ORDER BY title ASC")
  fun observeOfflineTracks(): Flow<List<TrackEntity>>

  @Query("SELECT * FROM tracks WHERE isOnline = 1 ORDER BY playCount DESC, title ASC")
  fun observeOnlineTracks(): Flow<List<TrackEntity>>

  @Query("SELECT * FROM tracks WHERE isFavorite = 1 ORDER BY lastPlayedAt DESC, title ASC")
  fun observeFavoriteTracks(): Flow<List<TrackEntity>>

  @Query("SELECT * FROM tracks WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 20")
  fun observeRecentlyPlayedTracks(): Flow<List<TrackEntity>>

  @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
  suspend fun getTrackById(id: String): TrackEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTrack(track: TrackEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertTracks(tracks: List<TrackEntity>)

  @Query("UPDATE tracks SET isFavorite = :favorite WHERE id = :trackId")
  suspend fun setTrackFavorite(trackId: String, favorite: Boolean)

  @Query("UPDATE tracks SET lastPlayedAt = :timestamp, playCount = playCount + 1 WHERE id = :trackId")
  suspend fun markTrackPlayed(trackId: String, timestamp: Long = System.currentTimeMillis())

  @Query("DELETE FROM tracks WHERE isOnline = 0")
  suspend fun clearOfflineTracks()

  @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
  fun observePlaylists(): Flow<List<PlaylistEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertPlaylist(playlist: PlaylistEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun addTrackToPlaylist(ref: PlaylistTrackCrossRef)

  @Query(
    """
    SELECT t.* FROM tracks t
    INNER JOIN playlist_tracks pt ON t.id = pt.trackId
    WHERE pt.playlistId = :playlistId
    ORDER BY pt.addedAt DESC
    """
  )
  fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>>

  @Query("SELECT * FROM books ORDER BY lastOpenedAt DESC, title ASC")
  fun observeAllBooks(): Flow<List<BookEntity>>

  @Query("SELECT * FROM books WHERE isDownloaded = 1 ORDER BY lastOpenedAt DESC, title ASC")
  fun observeDownloadedBooks(): Flow<List<BookEntity>>

  @Query("SELECT * FROM books WHERE lastOpenedAt > 0 ORDER BY lastOpenedAt DESC LIMIT 12")
  fun observeRecentlyReadBooks(): Flow<List<BookEntity>>

  @Query("SELECT * FROM books ORDER BY lastOpenedAt DESC, title ASC")
  suspend fun getAllBooksSnapshot(): List<BookEntity>

  @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
  suspend fun getBookById(bookId: String): BookEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBook(book: BookEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertBooks(books: List<BookEntity>)

  @Query(
    """
    UPDATE books SET
      isDownloaded = :downloaded,
      localFilePath = :localPath
    WHERE id = :bookId
    """
  )
  suspend fun updateBookDownload(bookId: String, downloaded: Boolean, localPath: String?)

  @Query(
    """
    UPDATE books SET
      lastReadPage = :page,
      lastReadChapter = :chapter,
      totalPagesOrChapters = :total,
      lastOpenedAt = :timestamp
    WHERE id = :bookId
    """
  )
  suspend fun updateBookProgress(
    bookId: String,
    page: Int,
    chapter: Int,
    total: Int,
    timestamp: Long = System.currentTimeMillis(),
  )

  @Query("SELECT * FROM book_annotations WHERE bookId = :bookId ORDER BY createdAt DESC")
  fun observeAnnotations(bookId: String): Flow<List<BookAnnotationEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAnnotation(annotation: BookAnnotationEntity)

  @Query("DELETE FROM tracks WHERE (durationMs > 0 AND durationMs < :minDurationMs) OR (isOnline = 0 AND durationMs < :minDurationMs)")
  suspend fun deleteShortTracks(minDurationMs: Long = MIN_SONG_DURATION_MS)

  @Query("DELETE FROM tracks WHERE isOnline = 1 AND id NOT LIKE 'orig_%' AND id NOT LIKE 'json_%'")
  suspend fun purgeNonOriginalOnlineTracks()

  @Query("DELETE FROM books WHERE id = :bookId")
  suspend fun deleteBookById(bookId: String)

  @Query("DELETE FROM book_annotations WHERE id = :id")
  suspend fun deleteAnnotation(id: Long)

  @Query("SELECT * FROM videos WHERE isOnline = 0 ORDER BY addedAt DESC, title ASC")
  fun observeOfflineVideos(): Flow<List<VideoEntity>>

  @Query("SELECT * FROM videos WHERE isOnline = 1 ORDER BY addedAt DESC, title ASC")
  fun observeOnlineVideos(): Flow<List<VideoEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertVideo(video: VideoEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertVideos(videos: List<VideoEntity>)

  @Query("UPDATE videos SET lastPositionMs = :positionMs WHERE id = :videoId")
  suspend fun updateVideoProgress(videoId: String, positionMs: Long)

  @Query("UPDATE videos SET subtitleUri = :subtitleUri WHERE id = :videoId")
  suspend fun updateVideoSubtitle(videoId: String, subtitleUri: String?)

  @Query("DELETE FROM videos WHERE id = :videoId")
  suspend fun deleteVideoById(videoId: String)
}

