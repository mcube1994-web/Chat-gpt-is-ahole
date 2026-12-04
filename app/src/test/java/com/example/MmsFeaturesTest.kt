package com.example

import com.example.audio.FftEngine
import com.example.media.JsonSongParser
import com.example.ui.components.SCENIC_SCENES
import com.example.ui.components.resolveAutoScenicIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.math.PI
import kotlin.math.sin

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MmsFeaturesTest {
  @Test
  fun scenicGifs_15DistinctScenesChangeByTimeAndWeather() {
    assertEquals(15, SCENIC_SCENES.size)
    assertEquals(15, SCENIC_SCENES.map { it.gifAssetName }.distinct().size)

    // Morning -> Late Morning -> Noon -> Evening -> Night -> Late Night
    assertEquals(0, resolveAutoScenicIndex("Clear", 6))
    assertEquals(8, resolveAutoScenicIndex("Clear", 10))
    assertEquals(1, resolveAutoScenicIndex("Clear", 13))
    assertEquals(2, resolveAutoScenicIndex("Clear", 17))
    assertEquals(3, resolveAutoScenicIndex("Clear", 20))
    assertEquals(7, resolveAutoScenicIndex("Clear", 1))

    // Hot Summer days adapt from warm sunrise -> ocean sun -> sunset -> desert crescent night
    assertEquals(0, resolveAutoScenicIndex("Hot", 7))
    assertEquals(1, resolveAutoScenicIndex("Hot", 13))
    assertEquals(2, resolveAutoScenicIndex("Hot", 17))
    assertEquals(10, resolveAutoScenicIndex("Hot", 23))

    assertEquals("Morning", com.example.ui.components.resolveTimeOfDayPeriod(6))
    assertEquals("Night", com.example.ui.components.resolveTimeOfDayPeriod(20))

    // Weather overrides regardless of hour
    assertEquals(4, resolveAutoScenicIndex("Rainy", 6))
    assertEquals(13, resolveAutoScenicIndex("Storm", 13))
    assertEquals(9, resolveAutoScenicIndex("Cold", 12))
    assertEquals(9, resolveAutoScenicIndex("Snow", 17))
    assertEquals(8, resolveAutoScenicIndex("Windy", 20))
    assertEquals(14, resolveAutoScenicIndex("Cloudy", 10))
  }

  @Test
  fun jsonSongParser_parsesSinglePlaylistAndRejectsInvalidUrls() {
    val singleJson = """
      {
        "title": "Morning Raga",
        "artist": "Studio Artist",
        "url": "https://example.com/audio/raga.mp3",
        "visualizer": 1,
        "handsFree": true,
        "touchLock": true,
        "announceTrack": true,
        "weather": "Rainy",
        "autoTimeWeather": true
      }
    """.trimIndent()

    val singleRes = JsonSongParser.parseJson(singleJson)
    assertTrue(singleRes.isSuccess)
    val cmd = singleRes.getOrThrow()
    assertEquals(1, cmd.tracks.size)
    assertEquals("Morning Raga", cmd.tracks[0].title)
    assertEquals(1, cmd.visualizerSceneIndex)
    assertTrue(cmd.openHandsFreeMode)
    assertTrue(cmd.touchLockOnOpen)
    assertTrue(cmd.announceOnPlay)
    assertEquals("Rainy", cmd.weatherCondition)
    assertEquals(true, cmd.autoTimeWeather)

    val coldRes = JsonSongParser.parseJson("""{"title":"Winter Drift","url":"https://example.com/snow.mp3","weather":"Cold"}""")
    assertTrue(coldRes.isSuccess)
    assertEquals("Cold", coldRes.getOrThrow().weatherCondition)

    val presetRes = JsonSongParser.parseJson(JsonSongParser.lockScreenHandsFreePresetJson())
    assertTrue(presetRes.isSuccess)
    assertTrue(presetRes.getOrThrow().openHandsFreeMode)

    val exported = JsonSongParser.exportQueueToJson(cmd.tracks, visualizerSceneIndex = 4, handsFreeMode = true)
    val roundTrip = JsonSongParser.parseJson(exported)
    assertTrue(roundTrip.isSuccess)
    assertEquals(4, roundTrip.getOrThrow().visualizerSceneIndex)
    assertEquals("Morning Raga", roundTrip.getOrThrow().tracks[0].title)

    val badUrl = """{"title": "Bad", "url": "javascript:alert(1)"}"""
    assertTrue(JsonSongParser.parseJson(badUrl).isFailure)
  }

  @Test
  fun fftEngine2048_computesLiveSpectrumAndFrameIds() {
    val engine = FftEngine(2048)
    val pcm = FloatArray(2048) { i -> (sin(2.0 * PI * 120.0 * i / 44100.0) * 0.8).toFloat() }
    val snap = engine.processPcm(pcm, 44100, isPlaying = true)
    assertTrue(snap.isPlayingAudio)
    assertTrue(snap.frameId > 0L)
    assertTrue(snap.energy > 0.05f)
    assertFalse(snap.bass.isNaN())
  }

  @Test
  fun junoCommandParser_parsesMultilingualWakeAndActions() {
    val wakeOnly = com.example.juno.JunoCommandParser.parse("Hey Juno")
    assertTrue(wakeOnly.hasWakeWord)
    assertEquals(com.example.juno.JunoIntent.WakeOnly, wakeOnly.intent)

    val playMusic = com.example.juno.JunoCommandParser.parse("Hey Juno, play music")
    assertTrue(playMusic.hasWakeWord)
    assertEquals(com.example.juno.JunoIntent.PlayMusic, playMusic.intent)

    val offlineCmd = com.example.juno.JunoCommandParser.parse("Play my offline songs")
    assertEquals(com.example.juno.JunoIntent.PlayOfflineMusic, offlineCmd.intent)

    val searchPlay = com.example.juno.JunoCommandParser.parse("Play Enrique Iglesias")
    assertEquals(com.example.juno.JunoIntent.PlaySearch("Enrique Iglesias"), searchPlay.intent)

    assertEquals(com.example.juno.JunoIntent.Pause, com.example.juno.JunoCommandParser.parse("Pause").intent)
    assertEquals(com.example.juno.JunoIntent.NextSong, com.example.juno.JunoCommandParser.parse("Next song").intent)
    assertEquals(com.example.juno.JunoIntent.OpenVideos, com.example.juno.JunoCommandParser.parse("Open my videos").intent)
    assertEquals(com.example.juno.JunoIntent.OpenEqualizer, com.example.juno.JunoCommandParser.parse("Open equalizer").intent)
    assertEquals(com.example.juno.JunoIntent.GoHome, com.example.juno.JunoCommandParser.parse("Go home").intent)
    assertEquals(com.example.juno.JunoIntent.StopListening, com.example.juno.JunoCommandParser.parse("Stop listening").intent)

    // Bengali & Hindi commands
    val bnPlay = com.example.juno.JunoCommandParser.parse("হে জুনো, গান চালাও")
    assertTrue(bnPlay.hasWakeWord)
    assertEquals("bn", bnPlay.detectedLanguage)
    assertEquals(com.example.juno.JunoIntent.PlayMusic, bnPlay.intent)

    val bnNext = com.example.juno.JunoCommandParser.parse("পরের গান")
    assertEquals("bn", bnNext.detectedLanguage)
    assertEquals(com.example.juno.JunoIntent.NextSong, bnNext.intent)

    val hiEq = com.example.juno.JunoCommandParser.parse("इक्वलाइज़र खोलो")
    assertEquals("hi", hiEq.detectedLanguage)
    assertEquals(com.example.juno.JunoIntent.OpenEqualizer, hiEq.intent)

    val hiVol = com.example.juno.JunoCommandParser.parse("वॉल्यूम बढ़ाओ")
    assertEquals("hi", hiVol.detectedLanguage)
    assertEquals(com.example.juno.JunoIntent.VolumeUp, hiVol.intent)

    // Hey Mike wake & hands-free triggers + 1st-launch defaults
    val mikeWake = com.example.juno.JunoCommandParser.parse("Hey Mike")
    assertTrue(mikeWake.hasWakeWord)
    assertEquals(com.example.juno.JunoIntent.WakeOnly, mikeWake.intent)

    val mikeHandsFree = com.example.juno.JunoCommandParser.parse("Hey Mike, hands-free mode")
    assertTrue(mikeHandsFree.hasWakeWord)
    assertEquals(com.example.juno.JunoIntent.OpenHandsFree, mikeHandsFree.intent)

    val embeddedMike = com.example.juno.JunoCommandParser.parse("Please hey mike next song")
    assertTrue(embeddedMike.hasWakeWord)
    assertEquals(com.example.juno.JunoIntent.NextSong, embeddedMike.intent)

    val defaults = com.example.data.local.MmsSettings()
    assertFalse(defaults.hasCompletedHandsFreeOnboarding)
    assertFalse(defaults.handsFreeVoiceWakePreferred)
  }

  @Test
  fun locationWeatherRepository_mapsConditionsAndLocalHour() {
    assertEquals("Storm", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(95, 25.0, 12.0))
    assertEquals("Snow", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(73, -1.0, 10.0))
    assertEquals("Rainy", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(63, 21.0, 12.0))
    assertEquals("Cold", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(0, 11.0, 5.0))
    assertEquals("Hot", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(0, 35.0, 8.0))
    assertEquals("Windy", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(1, 22.0, 32.0))
    assertEquals("Cloudy", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(3, 22.0, 8.0))
    assertEquals("Clear", com.example.data.remote.LocationWeatherRepository.mapOpenMeteoToCondition(0, 24.0, 6.0))

    assertEquals(19, com.example.data.remote.LocationWeatherRepository.parseLocalHourFromIso("2026-12-03T19:45"))
    assertEquals(6, com.example.data.remote.LocationWeatherRepository.parseLocalHourFromIso("2026-12-03T06:00"))
  }

  @Test
  fun jsonSongParser_rejectsSongsUnderOneMinute() {
    val shortJson = """{"title":"Short Clip","url":"https://example.com/clip.mp3","durationSec":45}"""
    assertTrue(JsonSongParser.parseJson(shortJson).isFailure)

    val boundaryShortJson = """{"title":"59s Clip","url":"https://example.com/clip59.mp3","durationMs":59999}"""
    assertTrue(JsonSongParser.parseJson(boundaryShortJson).isFailure)

    val validMinJson = """{"title":"Valid Full Track","url":"https://example.com/full.mp3","durationSec":60}"""
    val res = JsonSongParser.parseJson(validMinJson)
    assertTrue(res.isSuccess)
    assertEquals(60_000L, res.getOrThrow().tracks[0].durationMs)
  }

  @Test
  fun youtubeMusicRepo_buildsLanguageQueriesAndExtractsIdsAndStreams() {
    assertEquals("arijit Hindi official audio", com.example.data.remote.YouTubeMusicRepository.buildLanguageAwareQuery("arijit", "Hindi"))
    assertEquals("top Bengali official audio", com.example.data.remote.YouTubeMusicRepository.buildLanguageAwareQuery("", "Bengali"))
    assertEquals("top instrumental official audio", com.example.data.remote.YouTubeMusicRepository.buildLanguageAwareQuery("", "Instrumental"))

    assertEquals("dQw4w9WgXcQ", com.example.data.remote.YouTubeMusicRepository.extractVideoId("/watch?v=dQw4w9WgXcQ"))
    assertEquals("abc123XYZ00", com.example.data.remote.YouTubeMusicRepository.extractVideoId("https://youtu.be/abc123XYZ00?si=test"))

    val arr =
      org.json.JSONArray(
        """
        [
          {"url":"https://cdn.example/low.webm","mimeType":"audio/webm","bitrate":64000},
          {"url":"https://cdn.example/high.m4a","mimeType":"audio/mp4","bitrate":128000}
        ]
        """.trimIndent()
      )
    assertEquals("https://cdn.example/high.m4a", com.example.data.remote.YouTubeMusicRepository.pickBestAudioUrl(arr))
  }

  @Test
  fun aiAudioRouting_detectsDualVsSingleHeadsetAndDualVsSingleSpeaker() {
    val dualHeadset =
      com.example.audio.AudioOutputSnapshot(
        kind = com.example.audio.OutputHardwareKind.HEADSET_DUAL_STEREO,
        deviceName = "Dual Buds",
        maxChannels = 2,
        isHeadsetConnected = true,
      )
    val singleHeadset =
      com.example.audio.AudioOutputSnapshot(
        kind = com.example.audio.OutputHardwareKind.HEADSET_SINGLE_MONO,
        deviceName = "Single Earpiece",
        maxChannels = 1,
        isHeadsetConnected = true,
      )
    val dualSpeakers =
      com.example.audio.AudioOutputSnapshot(
        kind = com.example.audio.OutputHardwareKind.SPEAKER_DUAL_STEREO,
        deviceName = "Dual Phone Speakers",
        maxChannels = 2,
        isHeadsetConnected = false,
      )
    val singleSpeaker =
      com.example.audio.AudioOutputSnapshot(
        kind = com.example.audio.OutputHardwareKind.SPEAKER_SINGLE_MONO,
        deviceName = "Single Phone Speaker",
        maxChannels = 1,
        isHeadsetConnected = false,
      )

    assertEquals(
      com.example.audio.EffectiveAudioRouting.SURROUND_360,
      com.example.audio.AiAudioRoutingMonitor.resolveAiAudioRouting(dualHeadset, com.example.audio.RoutingOverride.AUTO).effectiveRouting,
    )
    assertEquals(
      com.example.audio.EffectiveAudioRouting.MONO,
      com.example.audio.AiAudioRoutingMonitor.resolveAiAudioRouting(singleHeadset, com.example.audio.RoutingOverride.AUTO).effectiveRouting,
    )
    assertEquals(
      com.example.audio.EffectiveAudioRouting.SURROUND_360,
      com.example.audio.AiAudioRoutingMonitor.resolveAiAudioRouting(dualSpeakers, com.example.audio.RoutingOverride.AUTO).effectiveRouting,
    )
    assertEquals(
      com.example.audio.EffectiveAudioRouting.MONO,
      com.example.audio.AiAudioRoutingMonitor.resolveAiAudioRouting(singleSpeaker, com.example.audio.RoutingOverride.AUTO).effectiveRouting,
    )
    assertEquals(
      com.example.audio.EffectiveAudioRouting.SURROUND_360,
      com.example.audio.AiAudioRoutingMonitor.resolveAiAudioRouting(singleSpeaker, com.example.audio.RoutingOverride.FORCE_360).effectiveRouting,
    )
    assertEquals(
      com.example.audio.EffectiveAudioRouting.MONO,
      com.example.audio.AiAudioRoutingMonitor.resolveAiAudioRouting(dualHeadset, com.example.audio.RoutingOverride.FORCE_MONO).effectiveRouting,
    )
  }

  @Test
  fun pcmProcessor_persistent10BandBiquadEqAndMonoVs360WorkContinuously() {
    val proc = com.example.audio.PcmAnalyzerAudioProcessor()
    proc.eqEnabled = true
    proc.aiEnhanceEnabled = true
    proc.audioReactiveEqEnabled = true
    proc.aiEnhanceStrength = 0.8f
    proc.setBandGainsDb(floatArrayOf(8f, 6f, 4f, 1f, 0f, 2f, 4f, 5f, 6f, 7f))

    // Stereo input (different L and R frequencies)
    val stereoIn = FloatArray(1024) { idx ->
      val sampleIdx = idx / 2
      if (idx % 2 == 0) (sin(2.0 * PI * 110.0 * sampleIdx / 44100.0) * 0.45).toFloat()
      else (sin(2.0 * PI * 660.0 * sampleIdx / 44100.0) * 0.35).toFloat()
    }

    // 1. 360° Surround: L and R stay spatialized and non-NaN over repeated frames (simulating >3s continuous playback)
    proc.effectiveRouting = com.example.audio.EffectiveAudioRouting.SURROUND_360
    var lastOut360 = FloatArray(0)
    repeat(150) {
      lastOut360 = proc.processStereoTestBuffer(stereoIn, 44100)
    }
    assertEquals(stereoIn.size, lastOut360.size)
    assertTrue(lastOut360.any { kotlin.math.abs(it) > 0.05f })
    assertFalse(lastOut360.any { it.isNaN() })
    val hasStereoDiff = (0 until lastOut360.size step 2).any { kotlin.math.abs(lastOut360[it] - lastOut360[it + 1]) > 0.01f }
    assertTrue(hasStereoDiff)

    // 2. Mono Mix: L == R across all stereo pairs
    proc.effectiveRouting = com.example.audio.EffectiveAudioRouting.MONO
    val outMono = proc.processStereoTestBuffer(stereoIn, 44100)
    assertTrue((0 until outMono.size step 2).all { kotlin.math.abs(outMono[it] - outMono[it + 1]) < 0.0005f })
    assertTrue(outMono.any { kotlin.math.abs(it) > 0.05f })
  }

  @Test
  fun equalizerController_10BandIsoAndAudioReactiveFftMapping() {
    val proc = com.example.audio.PcmAnalyzerAudioProcessor()
    val ctrl = com.example.audio.EqualizerController(proc)

    val initial = ctrl.state.value
    assertEquals(10, initial.bands.size)
    assertEquals(com.example.audio.ISO_10_BAND_FREQS_HZ, initial.bands.map { it.centerFreqHz })
    assertTrue(initial.audioReactiveEqEnabled)

    ctrl.applyPreset("Bass Boost")
    assertTrue(ctrl.state.value.bands[0].levelMb > 800)
    assertEquals("Bass Boost", ctrl.state.value.selectedPreset)

    ctrl.setBandLevel(4, 750)
    assertEquals("Custom", ctrl.state.value.selectedPreset)
    assertEquals(750, ctrl.state.value.bands[4].levelMb)

    ctrl.setAudioReactiveEq(false)
    assertFalse(ctrl.state.value.audioReactiveEqEnabled)
    assertFalse(proc.audioReactiveEqEnabled)
    ctrl.setAudioReactiveEq(true)
    assertTrue(ctrl.state.value.audioReactiveEqEnabled)

    // Legacy 5-band CSV interpolates cleanly across all 10 ISO bands
    ctrl.applyPreset("Custom", "600,200,0,400,800")
    assertEquals(10, ctrl.state.value.bands.size)
    assertEquals(600, ctrl.state.value.bands.first().levelMb)
    assertEquals(800, ctrl.state.value.bands.last().levelMb)

    ctrl.resetFlat()
    assertTrue(ctrl.state.value.bands.all { it.levelMb == 0 })

    // Verify FftSnapshot maps 64 bins to 10 octave bands for live reactive meters
    val engine = FftEngine(2048)
    val pcm = FloatArray(2048) { i -> (sin(2.0 * PI * 125.0 * i / 44100.0) * 0.75).toFloat() }
    val snap = engine.processPcm(pcm, 44100, isPlaying = true)
    val ten = snap.tenBandLevels()
    assertEquals(10, ten.size)
    assertTrue(ten.maxOrNull()!! > 0.1f)
  }

  @Test
  fun srtSubtitleParser_parsesCuesAndFindsActiveLine() {
    val srt = """
      1
      00:00:01,000 --> 00:00:04,500
      Welcome to MMS Studio.

      2
      00:00:05,000 --> 00:00:08,250
      <b>AI HDR+ Video</b> Active
    """.trimIndent()
    val cues = com.example.media.SrtSubtitleParser.parseSubtitles(srt)
    assertEquals(2, cues.size)
    assertEquals("Welcome to MMS Studio.", com.example.media.SrtSubtitleParser.activeCueAt(cues, 2000L)?.text)
    assertEquals("AI HDR+ Video Active", com.example.media.SrtSubtitleParser.activeCueAt(cues, 6000L)?.text)
    assertEquals(null, com.example.media.SrtSubtitleParser.activeCueAt(cues, 4800L))
  }

  @Test
  fun aiMusicCurator_suggestsLovedSongsBuildsDualShuffleAndEnforcesMinDuration() {
    val now = System.currentTimeMillis()
    val shortClip =
      com.example.data.local.TrackEntity(
        id = "short_1",
        title = "Quick Jingle",
        artist = "Favorite Artist",
        album = "Test",
        folder = "Offline",
        durationMs = 45_000L,
        mediaUri = "https://example.com/short.mp3",
        artworkUri = null,
        isOnline = true,
        category = "Pop",
        language = "English",
        isFavorite = true,
      )
    val lovedFav =
      com.example.data.local.TrackEntity(
        id = "fav_1",
        title = "Billie Jean",
        artist = "Michael Jackson",
        album = "Thriller",
        folder = "YouTube Music",
        durationMs = 294_000L,
        mediaUri = "https://example.com/billie.m4a",
        artworkUri = null,
        isOnline = true,
        category = "Pop",
        language = "English",
        isFavorite = true,
        playCount = 9,
        lastPlayedAt = now - 7_200_000L,
      )
    val sameArtistDiscovery =
      com.example.data.local.TrackEntity(
        id = "rec_mj",
        title = "Beat It",
        artist = "Michael Jackson",
        album = "Thriller",
        folder = "YouTube Music",
        durationMs = 258_000L,
        mediaUri = "https://example.com/beatit.m4a",
        artworkUri = null,
        isOnline = true,
        category = "Pop",
        language = "English",
        isFavorite = false,
        playCount = 3,
        lastPlayedAt = now - 3_600_000L,
      )
    val coldTrack =
      com.example.data.local.TrackEntity(
        id = "cold_1",
        title = "Unplayed Track",
        artist = "Random Band",
        album = "Demo",
        folder = "Audius",
        durationMs = 210_000L,
        mediaUri = "https://example.com/cold.mp3",
        artworkUri = null,
        isOnline = true,
        category = "Ambient",
        language = "Instrumental",
      )

    val allPool = listOf(shortClip, coldTrack, sameArtistDiscovery, lovedFav)
    val suggested = com.example.audio.AiMusicCurator.suggestLovedTracks(allPool, currentTrack = null)

    // Strictly excludes < 1 minute track
    assertFalse(suggested.any { it.id == "short_1" })
    // Loved favorite & matching artist rank above unplayed ambient track
    assertEquals("fav_1", suggested[0].id)
    assertEquals("rec_mj", suggested[1].id)
    assertEquals("cold_1", suggested.last().id)

    // Normal Shuffle keeps every >=1 min non-current candidate ready
    val normalNext =
      com.example.audio.AiMusicCurator.buildUpcomingOrder(
        remainingInQueue = emptyList(),
        shuffleMode = com.example.audio.ShuffleMode.NORMAL,
        currentTrack = lovedFav,
        allKnownPool = allPool,
      )
    assertEquals(2, normalNext.size)
    assertFalse(normalNext.any { it.id == "short_1" || it.id == "fav_1" })

    // AI Shuffle orders upcoming songs by affinity when advancing from current track
    val aiNext =
      com.example.audio.AiMusicCurator.buildUpcomingOrder(
        remainingInQueue = listOf(coldTrack),
        shuffleMode = com.example.audio.ShuffleMode.AI_SMART,
        currentTrack = lovedFav,
        allKnownPool = allPool,
      )
    assertEquals("rec_mj", aiNext.first().id)

    // Sequential mode still appends ready fallback tracks when queue tail would otherwise run out
    val seqNext =
      com.example.audio.AiMusicCurator.buildUpcomingOrder(
        remainingInQueue = emptyList(),
        shuffleMode = com.example.audio.ShuffleMode.OFF,
        currentTrack = lovedFav,
        allKnownPool = allPool,
      )
    assertTrue(seqNext.isNotEmpty())
  }

  @Test
  fun notificationVisualizerRenderer_rendersPureSpectrumAndWaveformWithoutAlbumArt() {
    assertTrue(com.example.data.local.MmsSettings().notificationVisualizerEnabled)

    val engine = FftEngine(2048)
    val pcm = FloatArray(2048) { i -> (sin(2.0 * PI * 180.0 * i / 44100.0) * 0.85).toFloat() }
    val snap = engine.processPcm(pcm, 44100, isPlaying = true)

    val wide = com.example.media.NotificationVisualizerRenderer.renderWideBanner(snap, isPlaying = true, phase = 0.7f)
    assertEquals(840, wide.width)
    assertEquals(260, wide.height)

    // Verify rendered canvas contains non-background bright visualizer pixels
    var nonBgCount = 0
    for (x in 28 until 800 step 12) {
      for (y in 24 until 240 step 8) {
        if (wide.getPixel(x, y) != android.graphics.Color.rgb(6, 8, 17)) {
          nonBgCount++
        }
      }
    }
    assertTrue(nonBgCount > 50)

    val square = com.example.media.NotificationVisualizerRenderer.renderSquareBadge(snap, isPlaying = true, phase = 1.1f)
    assertEquals(360, square.width)
    assertEquals(360, square.height)
  }

  @Test
  fun scenicBackground_respectsIsDayNightOverrideAndMorningCutoff() {
    // At 5 AM pre-dawn or when isDay == false at 6 PM / 6 AM, never show Morning Sunrise (0)
    assertEquals(7, resolveAutoScenicIndex("Clear", hourOfDay = 5))
    assertEquals("Late Night", com.example.ui.components.resolveTimeOfDayPeriod(hourOfDay = 5))
    assertEquals(3, resolveAutoScenicIndex("Clear", hourOfDay = 18, isDay = false))
    assertEquals("Night", com.example.ui.components.resolveTimeOfDayPeriod(hourOfDay = 18, isDay = false))
    assertEquals(7, resolveAutoScenicIndex("Clear", hourOfDay = 5, isDay = false))
    assertEquals(0, resolveAutoScenicIndex("Clear", hourOfDay = 6, isDay = true))
  }

  @Test
  fun junoWakeSleep_blocksSpeakerInterruptionAndSupportsSleepIntent() {
    // Single-word casual mentions no longer wake background listener
    assertFalse(com.example.juno.JunoCommandParser.containsWakeWord("I forgot my mike on the desk"))
    assertFalse(com.example.juno.JunoCommandParser.containsWakeWord("juno was a movie"))
    assertTrue(com.example.juno.JunoCommandParser.containsWakeWord("Hey Juno, play music"))
    assertTrue(com.example.juno.JunoCommandParser.containsWakeWord("Hey Mike, play music"))

    // Sleep command puts assistant to sleep cleanly
    val sleepCmd = com.example.juno.JunoCommandParser.parse("Hey Juno, sleep")
    assertTrue(sleepCmd.hasWakeWord)
    assertEquals(com.example.juno.JunoIntent.GoToSleep, sleepCmd.intent)

    // Passive VAD NEVER steals focus when speaker music is playing without headset
    assertFalse(
      com.example.juno.JunoWakeService.shouldTriggerWakeFromRms(
        rms = 6000f,
        noiseFloor = 500f,
        isMusicPlaying = true,
        isHeadsetConnected = false,
        consecutiveVoiceFrames = 8,
      )
    )

    // When idle/paused (sleeping like OK Google), clear spoken voice wakes Juno cleanly
    assertTrue(
      com.example.juno.JunoWakeService.shouldTriggerWakeFromRms(
        rms = 2500f,
        noiseFloor = 450f,
        isMusicPlaying = false,
        isHeadsetConnected = false,
        consecutiveVoiceFrames = 4,
      )
    )
  }

  @Test
  fun originalMusicCatalog_filtersOutCoversKaraokeSlowedAndParsesOfficialCatalog() {
    val catalog = com.example.data.remote.OriginalMusicCatalog

    // Authentic original tracks pass
    assertTrue(catalog.isAuthenticOriginalSong("Blinding Lights", "The Weeknd", "After Hours", 200_000L))
    assertTrue(catalog.isAuthenticOriginalSong("Tum Hi Ho", "Arijit Singh", "Aashiqui 2", 262_000L))

    // Fake/cover/karaoke/slowed/reverb/8D/tribute/Audius/Archive tracks are strictly rejected
    assertFalse(catalog.isAuthenticOriginalSong("Blinding Lights (Slowed + Reverb)", "Unknown", "Single", 230_000L))
    assertFalse(catalog.isAuthenticOriginalSong("Tum Hi Ho - Piano Cover", "Cover Artist", "Single", 240_000L))
    assertFalse(catalog.isAuthenticOriginalSong("Bohemian Rhapsody (Karaoke Version)", "Studio Karaoke", "Hits", 300_000L))
    assertFalse(catalog.isAuthenticOriginalSong("Random Jam", "Audius Artist", "Audius", 180_000L))
    assertFalse(catalog.isAuthenticOriginalSong("Short Clip", "Real Artist", "Album", 35_000L))

    // Stream authenticity check blocks fan covers & mismatched duration even when searching audio
    assertFalse(
      catalog.isCandidateStreamAuthentic(
        candidateTitle = "Blinding Lights Acoustic Cover",
        candidateChannel = "Bedroom Singer",
        candidateDurationSec = 200L,
        expectedTitle = "Blinding Lights",
        expectedArtist = "The Weeknd",
        expectedDurationSec = 200L,
      )
    )
    assertTrue(
      catalog.isCandidateStreamAuthentic(
        candidateTitle = "Blinding Lights",
        candidateChannel = "The Weeknd - Topic",
        candidateDurationSec = 202L,
        expectedTitle = "Blinding Lights",
        expectedArtist = "The Weeknd",
        expectedDurationSec = 200L,
      )
    )

    // Deezer & iTunes official JSON parsers produce verified orig_ TrackEntities & strip covers
    val deezerSample = """
      {
        "data": [
          {
            "title": "Starboy",
            "duration": 230,
            "artist": { "name": "The Weeknd" },
            "album": { "title": "Starboy", "cover_xl": "https://cdn-images.dzcdn.net/images/cover/1000x1000.jpg" }
          },
          {
            "title": "Starboy (8D Audio)",
            "duration": 230,
            "artist": { "name": "8D Lab" },
            "album": { "title": "8D Edits" }
          }
        ]
      }
    """.trimIndent()
    val parsedDeezer = catalog.parseDeezerTrackList(deezerSample, "Trending", "All")
    assertEquals(1, parsedDeezer.size)
    assertTrue(parsedDeezer[0].id.startsWith("orig_"))
    assertEquals("Starboy", parsedDeezer[0].title)
    assertEquals("The Weeknd", parsedDeezer[0].artist)

    val parsedSpec = catalog.parseLazyResolveUri(parsedDeezer[0].mediaUri)
    assertEquals("Starboy", parsedSpec?.title)
    assertEquals("The Weeknd", parsedSpec?.artist)
    assertEquals(230L, parsedSpec?.durationSec)

    // Scoring ranks official Topic channel far above generic uploads
    val topicScore =
      com.example.data.remote.YouTubeMusicRepository.scoreOfficialCandidate(
        com.example.data.remote.YouTubeMusicRepository.SongCandidate("vid1", "Starboy", "The Weeknd - Topic", 230L, null, true),
        expectedTitle = "Starboy",
        expectedArtist = "The Weeknd",
        expectedDurationSec = 230L,
      )
    val randomScore =
      com.example.data.remote.YouTubeMusicRepository.scoreOfficialCandidate(
        com.example.data.remote.YouTubeMusicRepository.SongCandidate("vid2", "Starboy", "Music Hub", 250L, null, false),
        expectedTitle = "Starboy",
        expectedArtist = "The Weeknd",
        expectedDurationSec = 230L,
      )
    assertTrue(topicScore > randomScore)
  }

  @Test
  fun roomCachingLayer_storesSongMetadataAndSearchResultsOffline() {
    val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
    val db =
      androidx.room.Room.inMemoryDatabaseBuilder(context, com.example.data.local.MmsDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    try {
      val dao = db.mmsDao()
      val repo = com.example.data.remote.MmsRepository(context, dao)
      val now = System.currentTimeMillis()

      val fakeArchiveTrack =
        com.example.data.local.TrackEntity(
          id = "ia_fake_1",
          title = "Old Archive Clip",
          artist = "Archive",
          album = "Old",
          folder = "Online • Archive.org",
          durationMs = 150_000L,
          mediaUri = "https://archive.org/fake.mp3",
          artworkUri = null,
          isOnline = true,
          category = "Trending",
          language = "All",
        )
      val origTrack1 =
        com.example.data.local.TrackEntity(
          id = "orig_starboy",
          title = "Starboy",
          artist = "The Weeknd",
          album = "Starboy",
          folder = "Spotify Catalog • Official",
          durationMs = 230_000L,
          mediaUri = "mms://orig?title=Starboy&artist=The+Weeknd&durSec=230",
          artworkUri = "https://cdn-images.dzcdn.net/images/cover/starboy.jpg",
          isOnline = true,
          category = "Trending",
          language = "English",
          cachedAt = now,
        )
      val origTrack2 =
        com.example.data.local.TrackEntity(
          id = "orig_tum_hi_ho",
          title = "Tum Hi Ho",
          artist = "Arijit Singh",
          album = "Aashiqui 2",
          folder = "Spotify Catalog • Official",
          durationMs = 262_000L,
          mediaUri = "mms://orig?title=Tum+Hi+Ho&artist=Arijit+Singh&durSec=262",
          artworkUri = "https://is1-ssl.mzstatic.com/image/thumb/aashiqui2.jpg",
          isOnline = true,
          category = "Hindi",
          language = "Hindi",
          cachedAt = now,
        )

      kotlinx.coroutines.runBlocking {
        dao.upsertTracks(listOf(fakeArchiveTrack, origTrack1, origTrack2))
        dao.purgeNonOriginalOnlineTracks()

        // Legacy fake ia_* track is purged; only orig_* songs remain
        val cachedPool = dao.getCachedOriginalTracksSnapshot()
        assertEquals(2, cachedPool.size)
        assertFalse(cachedPool.any { it.id == "ia_fake_1" })

        // Cache an exact ranked search result in Room
        val searchKey = repo.buildMusicCacheKey("YouTube Music", "Arijit", "Hindi")
        dao.upsertCachedSearchQuery(
          com.example.data.local.CachedSearchQueryEntity(
            cacheKey = searchKey,
            category = "YouTube Music",
            language = "Hindi",
            queryText = "Arijit",
            resultCount = 1,
            cachedAt = now,
          )
        )
        dao.insertSearchCacheCrossRefs(
          listOf(
            com.example.data.local.SearchCacheTrackCrossRef(
              cacheKey = searchKey,
              trackId = origTrack2.id,
              rankOrder = 0,
              cachedAt = now,
            )
          )
        )

        // Instant offline cache lookup works with zero network
        val cachedSearch = repo.getCachedMusicInstant("YouTube Music", "Arijit", "Hindi")
        assertEquals(1, cachedSearch.size)
        assertEquals("Tum Hi Ho", cachedSearch[0].title)

        // Uncached text search query offline matches stored TrackEntity metadata
        val offlineTextSearch = repo.getCachedMusicInstant("Trending", "Weeknd", "All")
        assertEquals(1, offlineTextSearch.size)
        assertEquals("Starboy", offlineTextSearch[0].title)

        // Resolved stream URL persists in Room
        repo.cacheResolvedStreamUrl(origTrack1.id, "https://audio.example/starboy.m4a")
        val updated = dao.getTrackById(origTrack1.id)
        assertEquals("https://audio.example/starboy.m4a", updated?.resolvedStreamUrl)
      }
    } finally {
      db.close()
    }
  }
}
