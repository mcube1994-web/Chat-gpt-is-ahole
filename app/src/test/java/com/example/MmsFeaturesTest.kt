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
    assertEquals(5, resolveAutoScenicIndex("Clear", 1))

    assertEquals("Morning", com.example.ui.components.resolveTimeOfDayPeriod(6))
    assertEquals("Night", com.example.ui.components.resolveTimeOfDayPeriod(20))

    // Weather overrides regardless of hour
    assertEquals(4, resolveAutoScenicIndex("Rainy", 6))
    assertEquals(13, resolveAutoScenicIndex("Storm", 13))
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
  }
}
