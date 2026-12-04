package com.example.data.remote

import com.squareup.moshi.Json
import com.squareup.moshi.JsonClass
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Path
import retrofit2.http.Query
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.concurrent.TimeUnit

// ---- Internet Archive Open Audio & Texts API ----

@JsonClass(generateAdapter = true)
data class ArchiveSearchResponse(
  val response: ArchiveResponseBody?,
)

@JsonClass(generateAdapter = true)
data class ArchiveResponseBody(
  val numFound: Int = 0,
  val docs: List<ArchiveDoc> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class ArchiveDoc(
  val identifier: String = "",
  val title: String? = null,
  val creator: Any? = null,
  val language: Any? = null,
  val description: Any? = null,
  val subject: Any? = null,
  val downloads: Int = 0,
) {
  fun creatorText(): String =
    when (creator) {
      is String -> creator
      is List<*> -> creator.firstOrNull()?.toString() ?: "Independent Artist"
      else -> "Open Archive"
    }

  fun descriptionText(): String =
    when (description) {
      is String -> description
      is List<*> -> description.firstOrNull()?.toString() ?: ""
      else -> ""
    }

  fun languageText(): String =
    when (language) {
      is String -> language
      is List<*> -> language.firstOrNull()?.toString() ?: "English"
      else -> "English"
    }
}

@JsonClass(generateAdapter = true)
data class ArchiveMetadataResponse(
  val files: List<ArchiveFile> = emptyList(),
  val dir: String? = null,
  val server: String? = null,
)

@JsonClass(generateAdapter = true)
data class ArchiveFile(
  val name: String = "",
  val format: String? = null,
  val length: String? = null,
  val size: String? = null,
  val title: String? = null,
)

interface ArchiveApi {
  @GET("advancedsearch.php")
  suspend fun search(
    @Query("q") query: String,
    @Query("fl[]") fields: List<String> = listOf("identifier", "title", "creator", "language", "description", "downloads"),
    @Query("sort[]") sort: String = "downloads desc",
    @Query("rows") rows: Int = 20,
    @Query("page") page: Int = 1,
    @Query("output") output: String = "json",
  ): ArchiveSearchResponse

  @GET("metadata/{identifier}")
  suspend fun getMetadata(@Path("identifier") identifier: String): ArchiveMetadataResponse
}

// ---- Gutendex (Project Gutenberg Open eBooks API) ----

@JsonClass(generateAdapter = true)
data class GutendexResponse(
  val count: Int = 0,
  val results: List<GutendexBook> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class GutendexBook(
  val id: Int = 0,
  val title: String = "",
  val authors: List<GutendexAuthor> = emptyList(),
  val subjects: List<String> = emptyList(),
  val languages: List<String> = emptyList(),
  val formats: Map<String, String> = emptyMap(),
  @Json(name = "download_count") val downloadCount: Int = 0,
)

@JsonClass(generateAdapter = true)
data class GutendexAuthor(
  val name: String = "",
)

interface GutendexApi {
  @GET("books")
  suspend fun searchBooks(
    @Query("search") search: String? = null,
    @Query("topic") topic: String? = null,
    @Query("languages") languages: String? = null,
    @Query("page") page: Int = 1,
  ): GutendexResponse
}

// ---- LibriVox Open Audiobooks API ----

@JsonClass(generateAdapter = true)
data class LibriVoxResponse(
  val books: List<LibriVoxBook> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class LibriVoxBook(
  val id: String = "",
  val title: String = "",
  val description: String = "",
  val language: String = "English",
  @Json(name = "url_rss") val urlRss: String? = null,
  @Json(name = "url_iarchive") val urlArchive: String? = null,
  @Json(name = "totaltime") val totalTime: String? = null,
  val authors: List<LibriVoxAuthor> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class LibriVoxAuthor(
  @Json(name = "first_name") val firstName: String? = null,
  @Json(name = "last_name") val lastName: String? = null,
) {
  fun fullName(): String = listOfNotNull(firstName, lastName).joinToString(" ").trim().ifEmpty { "LibriVox Reader" }
}

interface LibriVoxApi {
  @GET("api/feed/audiobooks/")
  suspend fun getAudiobooks(
    @Query("format") format: String = "json",
    @Query("extended") extended: Int = 1,
    @Query("limit") limit: Int = 20,
    @Query("genre") genre: String? = null,
    @Query("title") title: String? = null,
  ): LibriVoxResponse
}

// ---- Audius Open Music Streaming API ----

@JsonClass(generateAdapter = true)
data class AudiusTracksResponse(
  val data: List<AudiusTrack> = emptyList(),
)

@JsonClass(generateAdapter = true)
data class AudiusTrack(
  val id: String = "",
  val title: String = "",
  val genre: String? = null,
  val duration: Int = 180,
  val user: AudiusUser? = null,
  val artwork: AudiusArtwork? = null,
)

@JsonClass(generateAdapter = true)
data class AudiusUser(
  val name: String = "Artist",
)

@JsonClass(generateAdapter = true)
data class AudiusArtwork(
  @Json(name = "480x480") val medium: String? = null,
  @Json(name = "150x150") val small: String? = null,
)

interface AudiusApi {
  @GET("v1/tracks/trending")
  suspend fun getTrending(
    @Query("genre") genre: String? = null,
    @Query("app_name") appName: String = "MMS_Studio",
  ): AudiusTracksResponse

  @GET("v1/tracks/search")
  suspend fun searchTracks(
    @Query("query") query: String,
    @Query("app_name") appName: String = "MMS_Studio",
  ): AudiusTracksResponse
}

object NetworkModule {
  private val moshi: Moshi by lazy {
    Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
  }

  val okHttpClient: OkHttpClient by lazy {
    val logging = HttpLoggingInterceptor().apply { level = HttpLoggingInterceptor.Level.BASIC }
    OkHttpClient.Builder()
      .connectTimeout(20, TimeUnit.SECONDS)
      .readTimeout(35, TimeUnit.SECONDS)
      .followRedirects(true)
      .addInterceptor { chain ->
        val req = chain.request().newBuilder().header("User-Agent", "MMS-Android/1.0").build()
        chain.proceed(req)
      }
      .addInterceptor(logging)
      .build()
  }

  val archiveApi: ArchiveApi by lazy {
    Retrofit.Builder()
      .baseUrl("https://archive.org/")
      .client(okHttpClient)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(ArchiveApi::class.java)
  }

  val gutendexApi: GutendexApi by lazy {
    Retrofit.Builder()
      .baseUrl("https://gutendex.com/")
      .client(okHttpClient)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(GutendexApi::class.java)
  }

  val libriVoxApi: LibriVoxApi by lazy {
    Retrofit.Builder()
      .baseUrl("https://librivox.org/")
      .client(okHttpClient)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(LibriVoxApi::class.java)
  }

  val audiusApi: AudiusApi by lazy {
    Retrofit.Builder()
      .baseUrl("https://discoveryprovider.audius.co/")
      .client(okHttpClient)
      .addConverterFactory(MoshiConverterFactory.create(moshi))
      .build()
      .create(AudiusApi::class.java)
  }
}
