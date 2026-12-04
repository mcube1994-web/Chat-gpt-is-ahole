package com.example.data.remote

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.CancellationSignal
import androidx.core.content.ContextCompat
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject

data class LiveLocationWeather(
  val weatherCondition: String,
  val localHour: Int?,
  val temperatureC: Double,
  val cityLabel: String,
)

object LocationWeatherRepository {
  private val client =
    OkHttpClient.Builder()
      .connectTimeout(8, TimeUnit.SECONDS)
      .readTimeout(10, TimeUnit.SECONDS)
      .build()

  fun hasLocationPermission(context: Context): Boolean {
    val coarse =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    val fine =
      ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED
    return coarse || fine
  }

  suspend fun fetchLiveLocationWeather(context: Context): Result<LiveLocationWeather> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!hasLocationPermission(context)) {
          error("Location permission is required for live weather sync.")
        }
        val loc = resolveBestLocation(context)
          ?: error("Unable to read device location right now. Ensure Location is enabled.")

        val lat = String.format(Locale.US, "%.4f", loc.latitude)
        val lon = String.format(Locale.US, "%.4f", loc.longitude)
        val url =
          "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,wind_speed_10m&timezone=auto"

        val request =
          Request.Builder()
            .url(url)
            .header("User-Agent", "MMS-Entertainment-Studio/1.0")
            .build()

        val bodyStr =
          client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("Weather service error (${resp.code})")
            resp.body?.string() ?: error("Empty weather response")
          }

        val root = JSONObject(bodyStr)
        val current = root.optJSONObject("current") ?: error("Missing current weather data")
        val tempC = current.optDouble("temperature_2m", 24.0)
        val wmoCode = current.optInt("weather_code", 0)
        val windKmh = current.optDouble("wind_speed_10m", 0.0)
        val isoTime = current.optString("time", "")

        val condition = mapOpenMeteoToCondition(wmoCode, tempC, windKmh)
        val localHour = parseLocalHourFromIso(isoTime)
        val city = resolveCityName(context, loc.latitude, loc.longitude)
        val tempRounded = Math.round(tempC).toInt()
        val label =
          if (city.isNotBlank()) "$city • ${tempRounded}°C"
          else "${tempRounded}°C"

        LiveLocationWeather(
          weatherCondition = condition,
          localHour = localHour,
          temperatureC = tempC,
          cityLabel = label,
        )
      }
    }

  @SuppressLint("MissingPermission")
  private suspend fun resolveBestLocation(context: Context): Location? {
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    val providers =
      listOf(
        LocationManager.NETWORK_PROVIDER,
        LocationManager.PASSIVE_PROVIDER,
        LocationManager.GPS_PROVIDER,
      )
    val lastKnown =
      providers
        .mapNotNull { provider -> runCatching { lm.getLastKnownLocation(provider) }.getOrNull() }
        .maxByOrNull { it.time }

    val twoHoursMs = 2 * 60 * 60 * 1000L
    if (lastKnown != null && (System.currentTimeMillis() - lastKnown.time) < twoHoursMs) {
      return lastKnown
    }

    // Request a fresh coarse single fix on Android 11+ (minSdk = 30)
    val activeProvider =
      providers.firstOrNull { p -> runCatching { lm.isProviderEnabled(p) }.getOrDefault(false) }
        ?: return lastKnown

    val fresh =
      withTimeoutOrNull(4500L) {
        suspendCancellableCoroutine<Location?> { cont ->
          val signal = CancellationSignal()
          cont.invokeOnCancellation { signal.cancel() }
          runCatching {
            lm.getCurrentLocation(
              activeProvider,
              signal,
              ContextCompat.getMainExecutor(context),
            ) { location ->
              if (cont.isActive) cont.resume(location)
            }
          }.onFailure {
            if (cont.isActive) cont.resume(null)
          }
        }
      }
    return fresh ?: lastKnown
  }

  @Suppress("DEPRECATION")
  private suspend fun resolveCityName(context: Context, lat: Double, lon: Double): String {
    if (!Geocoder.isPresent()) return ""
    val geocoder = Geocoder(context, Locale.getDefault())
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
      withTimeoutOrNull(2500L) {
        suspendCancellableCoroutine { cont ->
          runCatching {
            geocoder.getFromLocation(lat, lon, 1) { list ->
              val name =
                list.firstOrNull()?.let { addr ->
                  addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: addr.countryName ?: ""
                } ?: ""
              if (cont.isActive) cont.resume(name)
            }
          }.onFailure {
            if (cont.isActive) cont.resume("")
          }
        }
      } ?: ""
    } else {
      runCatching {
        val list = geocoder.getFromLocation(lat, lon, 1)
        list?.firstOrNull()?.let { addr ->
          addr.locality ?: addr.subAdminArea ?: addr.adminArea ?: addr.countryName ?: ""
        } ?: ""
      }.getOrDefault("")
    }
  }

  /**
   * Maps WMO Weather interpretation codes + ambient temperature (°C) + wind speed (km/h)
   * directly to MMS scenic weather modes:
   * Clear, Hot, Cold, Rainy, Storm, Snow, Cloudy, Windy.
   */
  fun mapOpenMeteoToCondition(
    weatherCode: Int,
    tempCelsius: Double,
    windKmh: Double = 0.0,
  ): String {
    return when {
      weatherCode in setOf(95, 96, 99) -> "Storm"
      weatherCode in setOf(71, 73, 75, 77, 85, 86) -> "Snow"
      weatherCode in setOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82) -> "Rainy"
      tempCelsius <= 14.0 -> "Cold"
      windKmh >= 28.0 -> "Windy"
      tempCelsius >= 30.0 && weatherCode in 0..2 -> "Hot"
      weatherCode in setOf(2, 3, 45, 48) -> "Cloudy"
      else -> "Clear"
    }
  }

  fun parseLocalHourFromIso(isoLocalTime: String): Int? {
    val tPart = isoLocalTime.substringAfter("T", "")
    val hourStr = tPart.substringBefore(":", "").trim()
    return hourStr.toIntOrNull()?.takeIf { it in 0..23 }
  }
}
