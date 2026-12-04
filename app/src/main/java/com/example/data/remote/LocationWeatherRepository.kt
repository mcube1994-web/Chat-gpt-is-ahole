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
  val isDay: Boolean?,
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
        var latVal: Double? = null
        var lonVal: Double? = null
        var cityFromIp = ""

        if (hasLocationPermission(context)) {
          val loc = resolveBestLocation(context)
          if (loc != null) {
            latVal = loc.latitude
            lonVal = loc.longitude
          }
        }

        // Fallback to network IP geo/timezone when GPS is disabled, slow, or ungranted (e.g. indoor/emulator)
        if (latVal == null || lonVal == null) {
          val ipGeo = fetchIpGeoFallback()
          if (ipGeo != null) {
            latVal = ipGeo.first
            lonVal = ipGeo.second
            cityFromIp = ipGeo.third
          }
        }

        val finalLat = latVal ?: error("Unable to resolve location or local time right now.")
        val finalLon = lonVal ?: error("Unable to resolve location or local time right now.")

        val lat = String.format(Locale.US, "%.4f", finalLat)
        val lon = String.format(Locale.US, "%.4f", finalLon)
        val url =
          "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon&current=temperature_2m,weather_code,wind_speed_10m,is_day&timezone=auto"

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
        val isDay = if (current.has("is_day")) current.optInt("is_day", 1) == 1 else null
        val isoTime = current.optString("time", "")

        val condition = mapOpenMeteoToCondition(wmoCode, tempC, windKmh)
        val localHour = parseLocalHourFromIso(isoTime)
        val city =
          cityFromIp.ifBlank {
            resolveCityName(context, finalLat, finalLon)
          }
        val tempRounded = Math.round(tempC).toInt()
        val label =
          if (city.isNotBlank()) "$city • ${tempRounded}°C"
          else "${tempRounded}°C"

        LiveLocationWeather(
          weatherCondition = condition,
          localHour = localHour,
          isDay = isDay,
          temperatureC = tempC,
          cityLabel = label,
        )
      }
    }

  private fun fetchIpGeoFallback(): Triple<Double, Double, String>? {
    // Primary lightweight GeoJS endpoint
    runCatching {
      val req = Request.Builder().url("https://get.geojs.io/v1/ip/geo.json").header("User-Agent", "MMS-Android/1.0").build()
      client.newCall(req).execute().use { resp ->
        if (resp.isSuccessful) {
          val json = JSONObject(resp.body?.string() ?: "{}")
          val lat = json.optString("latitude", "").toDoubleOrNull()
          val lon = json.optString("longitude", "").toDoubleOrNull()
          val city = json.optString("city", "").ifBlank { json.optString("country", "") }
          if (lat != null && lon != null) return Triple(lat, lon, city)
        }
      }
    }
    // Secondary ipwho.is fallback
    runCatching {
      val req = Request.Builder().url("https://ipwho.is/").header("User-Agent", "MMS-Android/1.0").build()
      client.newCall(req).execute().use { resp ->
        if (resp.isSuccessful) {
          val json = JSONObject(resp.body?.string() ?: "{}")
          if (json.optBoolean("success", true)) {
            val lat = json.optDouble("latitude", Double.NaN)
            val lon = json.optDouble("longitude", Double.NaN)
            val city = json.optString("city", "").ifBlank { json.optString("country", "") }
            if (!lat.isNaN() && !lon.isNaN()) return Triple(lat, lon, city)
          }
        }
      }
    }
    return null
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
