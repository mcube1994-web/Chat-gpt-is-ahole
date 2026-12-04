package com.example

import com.example.audio.FftEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class FftEngineTest {
  @Test
  fun lowFrequencySine_dominatesBassBand() {
    val engine = FftEngine(1024)
    val sampleRate = 44100
    val samples = FloatArray(1024) { i ->
      (0.8 * sin(2.0 * PI * 80.0 * i / sampleRate)).toFloat()
    }
    val snap = engine.processPcm(samples, sampleRate, isPlaying = true)
    assertTrue("Expected bass (${snap.bass}) > treble (${snap.treble})", snap.bass > snap.treble)
    assertTrue(snap.isPlayingAudio)
  }

  @Test
  fun highFrequencySine_dominatesTrebleBand() {
    val engine = FftEngine(1024)
    val sampleRate = 44100
    val samples = FloatArray(1024) { i ->
      (0.8 * sin(2.0 * PI * 8000.0 * i / sampleRate)).toFloat()
    }
    val snap = engine.processPcm(samples, sampleRate, isPlaying = true)
    assertTrue("Expected treble (${snap.treble}) > bass (${snap.bass})", snap.treble > snap.bass)
  }

  @Test
  fun pausedPlayback_haltsAudioResponse() {
    val engine = FftEngine(1024)
    val snap = engine.processPcm(FloatArray(0), 44100, isPlaying = false)
    assertFalse(snap.isPlayingAudio)
    assertEquals(0f, snap.energy, 0.001f)
  }
}
