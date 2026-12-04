package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.mmsDataStore: DataStore<Preferences> by preferencesDataStore(name = "mms_prefs")

enum class ThemeMode {
  SYSTEM,
  DARK,
  LIGHT,
}

enum class AccentStyle(val label: String) {
  ROYAL_GOLD("Royal Gold"),
  INDIGO_PULSE("Indigo Pulse"),
  EMERALD_AURORA("Emerald Aurora"),
  CRIMSON_VELVET("Crimson Velvet"),
  AMBER_SOLAR("Amber Solar"),
  CYAN_PRISM("Cyan Prism"),
}

enum class ReaderTheme(val label: String) {
  MIDNIGHT("Midnight"),
  DARK("Dark Slate"),
  SEPIA("Warm Sepia"),
  PAPER("Clean Paper"),
}

enum class VisualizerPreset(
  val label: String,
  val sensitivity: Float,
  val bassBoost: Float,
  val motionIntensity: Float,
) {
  PULSE("Pulse", 1.35f, 1.55f, 1.25f),
  FLOW("Flow", 1.0f, 1.0f, 0.9f),
  PRISM("Prism", 1.25f, 1.15f, 1.4f),
  SURGE("Surge", 1.65f, 1.85f, 1.75f),
  DREAM("Dream", 0.85f, 0.9f, 0.7f),
}

data class MmsSettings(
  val themeMode: ThemeMode = ThemeMode.DARK,
  val accentStyle: AccentStyle = AccentStyle.ROYAL_GOLD,
  val autoScenicByTimeWeather: Boolean = true,
  val liveLocationWeatherEnabled: Boolean = true,
  val weatherCondition: String = "Clear",
  val locationCityLabel: String = "",
  val scenicBackgroundIndex: Int = 0,
  val animatedBackgroundEnabled: Boolean = true,
  val visualizerSceneIndex: Int = 1,
  val visualizerAutoChange: Boolean = false,
  val visualizerSensitivity: Float = 1.45f,
  val visualizerBassResponse: Float = 1.55f,
  val visualizerMotionIntensity: Float = 1.35f,
  val visualizerPreset: VisualizerPreset = VisualizerPreset.PULSE,
  val eqEnabled: Boolean = true,
  val eqPresetName: String = "Normal",
  val eqCustomBandsCsv: String = "",
  val eqBassStrength: Int = 350,
  val eqTrebleBoost: Float = 0f,
  val eqBalance: Float = 0f,
  val eqPreampDb: Float = 0f,
  val aiEnhanceEnabled: Boolean = true,
  val aiEnhanceStrength: Float = 0.72f,
  val audioReactiveEqEnabled: Boolean = true,
  val audioRoutingOverride: String = "AUTO",
  val onlineMusicLanguage: String = "All",
  val readerTheme: ReaderTheme = ReaderTheme.MIDNIGHT,
  val readerFontSizeSp: Float = 18f,
  val readerFontFamily: String = "Sans",
  val ttsSpeechRate: Float = 0.95f,
  val ttsPitch: Float = 1.0f,
  val ttsPreferredVoiceName: String = "",
  val backgroundPlayback: Boolean = true,
  val resumeLastSong: Boolean = true,
  val resumeLastBook: Boolean = true,
  val lastTrackId: String = "",
  val lastBookId: String = "",
  val musicFolderTreeUri: String = "",
  val movieGatewayUrl: String = "https://archive.org/details/feature_films",
  val hasCompletedHandsFreeOnboarding: Boolean = false,
  val handsFreeVoiceWakePreferred: Boolean = false,
  val notificationVisualizerEnabled: Boolean = true,
)

class MmsPreferences(private val context: Context) {
  private object Keys {
    val THEME_MODE = stringPreferencesKey("theme_mode")
    val ACCENT_STYLE = stringPreferencesKey("accent_style")
    val AUTO_SCENIC = booleanPreferencesKey("auto_scenic")
    val LIVE_LOCATION_WEATHER = booleanPreferencesKey("live_location_weather")
    val WEATHER = stringPreferencesKey("weather")
    val LOCATION_CITY_LABEL = stringPreferencesKey("location_city_label")
    val SCENIC_INDEX = intPreferencesKey("scenic_index")
    val ANIMATED_BG = booleanPreferencesKey("animated_bg")
    val VIS_SCENE = intPreferencesKey("vis_scene")
    val VIS_AUTO_CHANGE = booleanPreferencesKey("vis_auto_change")
    val VIS_SENSITIVITY = floatPreferencesKey("vis_sensitivity")
    val VIS_BASS = floatPreferencesKey("vis_bass")
    val VIS_MOTION = floatPreferencesKey("vis_motion")
    val VIS_PRESET = stringPreferencesKey("vis_preset")
    val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
    val EQ_PRESET = stringPreferencesKey("eq_preset")
    val EQ_CUSTOM_BANDS = stringPreferencesKey("eq_custom_bands")
    val EQ_BASS = intPreferencesKey("eq_bass")
    val EQ_TREBLE = floatPreferencesKey("eq_treble")
    val EQ_BALANCE = floatPreferencesKey("eq_balance")
    val EQ_PREAMP = floatPreferencesKey("eq_preamp")
    val AI_ENHANCE_ENABLED = booleanPreferencesKey("ai_enhance_enabled")
    val AI_ENHANCE_STRENGTH = floatPreferencesKey("ai_enhance_strength")
    val AUDIO_REACTIVE_EQ_ENABLED = booleanPreferencesKey("audio_reactive_eq_enabled")
    val AUDIO_ROUTING_OVERRIDE = stringPreferencesKey("audio_routing_override")
    val ONLINE_MUSIC_LANGUAGE = stringPreferencesKey("online_music_language")
    val READER_THEME = stringPreferencesKey("reader_theme")
    val READER_FONT_SIZE = floatPreferencesKey("reader_font_size")
    val READER_FONT_FAMILY = stringPreferencesKey("reader_font_family")
    val TTS_RATE = floatPreferencesKey("tts_rate")
    val TTS_PITCH = floatPreferencesKey("tts_pitch")
    val TTS_VOICE = stringPreferencesKey("tts_voice")
    val BG_PLAYBACK = booleanPreferencesKey("bg_playback")
    val RESUME_SONG = booleanPreferencesKey("resume_song")
    val RESUME_BOOK = booleanPreferencesKey("resume_book")
    val LAST_TRACK = stringPreferencesKey("last_track")
    val LAST_BOOK = stringPreferencesKey("last_book")
    val MUSIC_FOLDER_URI = stringPreferencesKey("music_folder_uri")
    val MOVIE_GATEWAY_URL = stringPreferencesKey("movie_gateway_url")
    val HANDS_FREE_ONBOARDING_DONE = booleanPreferencesKey("hands_free_onboarding_done")
    val HANDS_FREE_VOICE_WAKE_PREF = booleanPreferencesKey("hands_free_voice_wake_pref")
    val NOTIFICATION_VISUALIZER_ENABLED = booleanPreferencesKey("notification_visualizer_enabled")
  }

  val settingsFlow: Flow<MmsSettings> =
    context.mmsDataStore.data.map { p ->
      MmsSettings(
        themeMode =
          runCatching { ThemeMode.valueOf(p[Keys.THEME_MODE] ?: ThemeMode.DARK.name) }
            .getOrDefault(ThemeMode.DARK),
        accentStyle =
          runCatching { AccentStyle.valueOf(p[Keys.ACCENT_STYLE] ?: AccentStyle.ROYAL_GOLD.name) }
            .getOrDefault(AccentStyle.ROYAL_GOLD),
        autoScenicByTimeWeather = p[Keys.AUTO_SCENIC] ?: true,
        liveLocationWeatherEnabled = p[Keys.LIVE_LOCATION_WEATHER] ?: true,
        weatherCondition = p[Keys.WEATHER] ?: "Clear",
        locationCityLabel = p[Keys.LOCATION_CITY_LABEL] ?: "",
        scenicBackgroundIndex = p[Keys.SCENIC_INDEX] ?: 0,
        animatedBackgroundEnabled = p[Keys.ANIMATED_BG] ?: true,
        visualizerSceneIndex = p[Keys.VIS_SCENE] ?: 1,
        visualizerAutoChange = p[Keys.VIS_AUTO_CHANGE] ?: false,
        visualizerSensitivity = p[Keys.VIS_SENSITIVITY] ?: 1.45f,
        visualizerBassResponse = p[Keys.VIS_BASS] ?: 1.55f,
        visualizerMotionIntensity = p[Keys.VIS_MOTION] ?: 1.35f,
        visualizerPreset =
          runCatching {
              VisualizerPreset.valueOf(p[Keys.VIS_PRESET] ?: VisualizerPreset.PULSE.name)
            }
            .getOrDefault(VisualizerPreset.PULSE),
        eqEnabled = p[Keys.EQ_ENABLED] ?: true,
        eqPresetName = p[Keys.EQ_PRESET] ?: "Normal",
        eqCustomBandsCsv = p[Keys.EQ_CUSTOM_BANDS] ?: "",
        eqBassStrength = p[Keys.EQ_BASS] ?: 350,
        eqTrebleBoost = p[Keys.EQ_TREBLE] ?: 0f,
        eqBalance = p[Keys.EQ_BALANCE] ?: 0f,
        eqPreampDb = p[Keys.EQ_PREAMP] ?: 0f,
        aiEnhanceEnabled = p[Keys.AI_ENHANCE_ENABLED] ?: true,
        aiEnhanceStrength = p[Keys.AI_ENHANCE_STRENGTH] ?: 0.72f,
        audioReactiveEqEnabled = p[Keys.AUDIO_REACTIVE_EQ_ENABLED] ?: true,
        audioRoutingOverride = p[Keys.AUDIO_ROUTING_OVERRIDE] ?: "AUTO",
        onlineMusicLanguage = p[Keys.ONLINE_MUSIC_LANGUAGE] ?: "All",
        readerTheme =
          runCatching { ReaderTheme.valueOf(p[Keys.READER_THEME] ?: ReaderTheme.MIDNIGHT.name) }
            .getOrDefault(ReaderTheme.MIDNIGHT),
        readerFontSizeSp = p[Keys.READER_FONT_SIZE] ?: 18f,
        readerFontFamily = p[Keys.READER_FONT_FAMILY] ?: "Sans",
        ttsSpeechRate = p[Keys.TTS_RATE] ?: 0.95f,
        ttsPitch = p[Keys.TTS_PITCH] ?: 1.0f,
        ttsPreferredVoiceName = p[Keys.TTS_VOICE] ?: "",
        backgroundPlayback = p[Keys.BG_PLAYBACK] ?: true,
        resumeLastSong = p[Keys.RESUME_SONG] ?: true,
        resumeLastBook = p[Keys.RESUME_BOOK] ?: true,
        lastTrackId = p[Keys.LAST_TRACK] ?: "",
        lastBookId = p[Keys.LAST_BOOK] ?: "",
        musicFolderTreeUri = p[Keys.MUSIC_FOLDER_URI] ?: "",
        movieGatewayUrl = p[Keys.MOVIE_GATEWAY_URL] ?: "https://archive.org/details/feature_films",
        hasCompletedHandsFreeOnboarding = p[Keys.HANDS_FREE_ONBOARDING_DONE] ?: false,
        handsFreeVoiceWakePreferred = p[Keys.HANDS_FREE_VOICE_WAKE_PREF] ?: false,
        notificationVisualizerEnabled = p[Keys.NOTIFICATION_VISUALIZER_ENABLED] ?: true,
      )
    }

  suspend fun update(block: (MmsSettings) -> MmsSettings) {
    context.mmsDataStore.edit { prefs ->
      val cur =
        MmsSettings(
          themeMode =
            runCatching { ThemeMode.valueOf(prefs[Keys.THEME_MODE] ?: ThemeMode.DARK.name) }
              .getOrDefault(ThemeMode.DARK),
          accentStyle =
            runCatching {
                AccentStyle.valueOf(prefs[Keys.ACCENT_STYLE] ?: AccentStyle.ROYAL_GOLD.name)
              }
              .getOrDefault(AccentStyle.ROYAL_GOLD),
          autoScenicByTimeWeather = prefs[Keys.AUTO_SCENIC] ?: true,
          liveLocationWeatherEnabled = prefs[Keys.LIVE_LOCATION_WEATHER] ?: true,
          weatherCondition = prefs[Keys.WEATHER] ?: "Clear",
          locationCityLabel = prefs[Keys.LOCATION_CITY_LABEL] ?: "",
          scenicBackgroundIndex = prefs[Keys.SCENIC_INDEX] ?: 0,
          animatedBackgroundEnabled = prefs[Keys.ANIMATED_BG] ?: true,
          visualizerSceneIndex = prefs[Keys.VIS_SCENE] ?: 1,
          visualizerAutoChange = prefs[Keys.VIS_AUTO_CHANGE] ?: false,
          visualizerSensitivity = prefs[Keys.VIS_SENSITIVITY] ?: 1.45f,
          visualizerBassResponse = prefs[Keys.VIS_BASS] ?: 1.55f,
          visualizerMotionIntensity = prefs[Keys.VIS_MOTION] ?: 1.35f,
          visualizerPreset =
            runCatching {
                VisualizerPreset.valueOf(prefs[Keys.VIS_PRESET] ?: VisualizerPreset.PULSE.name)
              }
              .getOrDefault(VisualizerPreset.PULSE),
          eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
          eqPresetName = prefs[Keys.EQ_PRESET] ?: "Normal",
          eqCustomBandsCsv = prefs[Keys.EQ_CUSTOM_BANDS] ?: "",
          eqBassStrength = prefs[Keys.EQ_BASS] ?: 350,
          eqTrebleBoost = prefs[Keys.EQ_TREBLE] ?: 0f,
          eqBalance = prefs[Keys.EQ_BALANCE] ?: 0f,
          eqPreampDb = prefs[Keys.EQ_PREAMP] ?: 0f,
          aiEnhanceEnabled = prefs[Keys.AI_ENHANCE_ENABLED] ?: true,
          aiEnhanceStrength = prefs[Keys.AI_ENHANCE_STRENGTH] ?: 0.72f,
          audioReactiveEqEnabled = prefs[Keys.AUDIO_REACTIVE_EQ_ENABLED] ?: true,
          audioRoutingOverride = prefs[Keys.AUDIO_ROUTING_OVERRIDE] ?: "AUTO",
          onlineMusicLanguage = prefs[Keys.ONLINE_MUSIC_LANGUAGE] ?: "All",
          readerTheme =
            runCatching {
                ReaderTheme.valueOf(prefs[Keys.READER_THEME] ?: ReaderTheme.MIDNIGHT.name)
              }
              .getOrDefault(ReaderTheme.MIDNIGHT),
          readerFontSizeSp = prefs[Keys.READER_FONT_SIZE] ?: 18f,
          readerFontFamily = prefs[Keys.READER_FONT_FAMILY] ?: "Sans",
          ttsSpeechRate = prefs[Keys.TTS_RATE] ?: 0.95f,
          ttsPitch = prefs[Keys.TTS_PITCH] ?: 1.0f,
          ttsPreferredVoiceName = prefs[Keys.TTS_VOICE] ?: "",
          backgroundPlayback = prefs[Keys.BG_PLAYBACK] ?: true,
          resumeLastSong = prefs[Keys.RESUME_SONG] ?: true,
          resumeLastBook = prefs[Keys.RESUME_BOOK] ?: true,
          lastTrackId = prefs[Keys.LAST_TRACK] ?: "",
          lastBookId = prefs[Keys.LAST_BOOK] ?: "",
          musicFolderTreeUri = prefs[Keys.MUSIC_FOLDER_URI] ?: "",
          movieGatewayUrl =
            prefs[Keys.MOVIE_GATEWAY_URL] ?: "https://archive.org/details/feature_films",
          hasCompletedHandsFreeOnboarding = prefs[Keys.HANDS_FREE_ONBOARDING_DONE] ?: false,
          handsFreeVoiceWakePreferred = prefs[Keys.HANDS_FREE_VOICE_WAKE_PREF] ?: false,
          notificationVisualizerEnabled = prefs[Keys.NOTIFICATION_VISUALIZER_ENABLED] ?: true,
        )
      val next = block(cur)
      prefs[Keys.THEME_MODE] = next.themeMode.name
      prefs[Keys.ACCENT_STYLE] = next.accentStyle.name
      prefs[Keys.AUTO_SCENIC] = next.autoScenicByTimeWeather
      prefs[Keys.LIVE_LOCATION_WEATHER] = next.liveLocationWeatherEnabled
      prefs[Keys.WEATHER] = next.weatherCondition
      prefs[Keys.LOCATION_CITY_LABEL] = next.locationCityLabel
      prefs[Keys.SCENIC_INDEX] = next.scenicBackgroundIndex
      prefs[Keys.ANIMATED_BG] = next.animatedBackgroundEnabled
      prefs[Keys.VIS_SCENE] = next.visualizerSceneIndex
      prefs[Keys.VIS_AUTO_CHANGE] = next.visualizerAutoChange
      prefs[Keys.VIS_SENSITIVITY] = next.visualizerSensitivity
      prefs[Keys.VIS_BASS] = next.visualizerBassResponse
      prefs[Keys.VIS_MOTION] = next.visualizerMotionIntensity
      prefs[Keys.VIS_PRESET] = next.visualizerPreset.name
      prefs[Keys.EQ_ENABLED] = next.eqEnabled
      prefs[Keys.EQ_PRESET] = next.eqPresetName
      prefs[Keys.EQ_CUSTOM_BANDS] = next.eqCustomBandsCsv
      prefs[Keys.EQ_BASS] = next.eqBassStrength
      prefs[Keys.EQ_TREBLE] = next.eqTrebleBoost
      prefs[Keys.EQ_BALANCE] = next.eqBalance
      prefs[Keys.EQ_PREAMP] = next.eqPreampDb
      prefs[Keys.AI_ENHANCE_ENABLED] = next.aiEnhanceEnabled
      prefs[Keys.AI_ENHANCE_STRENGTH] = next.aiEnhanceStrength
      prefs[Keys.AUDIO_REACTIVE_EQ_ENABLED] = next.audioReactiveEqEnabled
      prefs[Keys.AUDIO_ROUTING_OVERRIDE] = next.audioRoutingOverride
      prefs[Keys.ONLINE_MUSIC_LANGUAGE] = next.onlineMusicLanguage
      prefs[Keys.READER_THEME] = next.readerTheme.name
      prefs[Keys.READER_FONT_SIZE] = next.readerFontSizeSp
      prefs[Keys.READER_FONT_FAMILY] = next.readerFontFamily
      prefs[Keys.TTS_RATE] = next.ttsSpeechRate
      prefs[Keys.TTS_PITCH] = next.ttsPitch
      prefs[Keys.TTS_VOICE] = next.ttsPreferredVoiceName
      prefs[Keys.BG_PLAYBACK] = next.backgroundPlayback
      prefs[Keys.RESUME_SONG] = next.resumeLastSong
      prefs[Keys.RESUME_BOOK] = next.resumeLastBook
      prefs[Keys.LAST_TRACK] = next.lastTrackId
      prefs[Keys.LAST_BOOK] = next.lastBookId
      prefs[Keys.MUSIC_FOLDER_URI] = next.musicFolderTreeUri
      prefs[Keys.MOVIE_GATEWAY_URL] = next.movieGatewayUrl
      prefs[Keys.HANDS_FREE_ONBOARDING_DONE] = next.hasCompletedHandsFreeOnboarding
      prefs[Keys.HANDS_FREE_VOICE_WAKE_PREF] = next.handsFreeVoiceWakePreferred
      prefs[Keys.NOTIFICATION_VISUALIZER_ENABLED] = next.notificationVisualizerEnabled
    }
  }
}
