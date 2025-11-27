// app/src/main/java/com/example/webapisample/MainActivity.kt
// Role: Mars weather dashboard activity that fetches NASA data.
// Reason: Provides single screen experience for refreshing and showing latest readings.
// Relevant Files: app/src/main/res/layout/activity_main.xml, app/src/main/res/values/strings.xml, app/src/main/res/values/colors.xml
package com.example.webapisample

import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.TextView
import androidx.activity.enableEdgeToEdge
import androidx.annotation.UiThread
import androidx.annotation.WorkerThread
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.progressindicator.CircularProgressIndicator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : AppCompatActivity() {
    companion object {
        private const val DEBUG_TAG = "MarsWeather"
        private const val NASA_ENDPOINT = "https://api.nasa.gov/insight_weather/?api_key=%s&feedtype=json&ver=1"
        private const val NASA_API_KEY = "DEMO_KEY"
    }

    private data class MarsWeather(
        val sol: String,
        val season: String?,
        val averageTemp: Double?,
        val minTemp: Double?,
        val maxTemp: Double?,
        val pressure: Double?,
        val windSpeed: Double?,
        val firstUtc: String?
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)
        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
        val refreshButton = findViewById<MaterialButton>(R.id.refreshButton)
        val statusView = findViewById<TextView>(R.id.statusMessage)
        statusView.text = getString(R.string.status_idle)
        refreshButton.setOnClickListener {
            statusView.text = getString(R.string.status_loading)
            val url = NASA_ENDPOINT.format(NASA_API_KEY)
            asyncExecute(url)
        }
    }
    @UiThread
    private fun asyncExecute(url: String) {
        lifecycleScope.launch {
            toggleLoading(true)
            try {
                val result = bgTaskRunner(url)
                postExecute(result)
            } finally {
                toggleLoading(false)
            }
        }
    }
    @WorkerThread
    private suspend fun bgTaskRunner(url: String): String {
        val returnVal = withContext(Dispatchers.IO) {
            var result = ""
            val url = URL(url)
            val con = url.openConnection() as? HttpURLConnection
            try {
                con?.run {
                    requestMethod = "GET"
                    connectTimeout = 15_000
                    readTimeout = 15_000
                    connect()
                    if (responseCode == HttpURLConnection.HTTP_OK) {
                        result = is2String(inputStream)
                    }
                }
            } catch (e: Exception) {
                Log.e(DEBUG_TAG, "Connection error", e)
            } finally {
                con?.disconnect()
            }
            Log.i(DEBUG_TAG, result)
            result
        }
        return returnVal
    }
    @UiThread
    private fun postExecute(result: String) {
        val statusView = findViewById<TextView>(R.id.statusMessage)
        if (result.isBlank()) {
            statusView.text = getString(R.string.status_error_generic)
            return
        }
        try {
            val latestWeather = parseLatestSol(result)
            if (latestWeather == null) {
                statusView.text = getString(R.string.status_error_no_sol)
                return
            }
            renderWeather(latestWeather)
            statusView.text = getString(R.string.status_success, latestWeather.sol)
        } catch (e: Exception) {
            statusView.text = getString(R.string.status_error_generic)
            Log.e(DEBUG_TAG, "Parse error", e)
        }
    }
    private fun is2String(stream: InputStream): String {
        val sb = StringBuilder()
        val reader = BufferedReader(InputStreamReader(stream, "UTF-8"))
        var line = reader.readLine()
        while(line != null) {
            sb.append(line)
            line = reader.readLine()
        }
        reader.close()
        return sb.toString()
    }

    private fun parseLatestSol(rawJson: String): MarsWeather? {
        val root = JSONObject(rawJson)
        val solKeys = root.optJSONArray("sol_keys") ?: return null
        if (solKeys.length() == 0) return null
        val latestSolKey = solKeys.getString(solKeys.length() - 1)
        val solData = root.optJSONObject(latestSolKey) ?: return null
        val tempNode = solData.optJSONObject("AT")
        val pressureNode = solData.optJSONObject("PRE")
        val windNode = solData.optJSONObject("HWS")
        return MarsWeather(
            sol = latestSolKey,
            season = solData.optString("Season", ""),
            averageTemp = tempNode?.optDouble("av"),
            minTemp = tempNode?.optDouble("mn"),
            maxTemp = tempNode?.optDouble("mx"),
            pressure = pressureNode?.optDouble("av"),
            windSpeed = windNode?.optDouble("av"),
            firstUtc = solData.optString("First_UTC", "")
        )
    }

    private fun renderWeather(weather: MarsWeather) {
        val temperatureView = findViewById<TextView>(R.id.tempResult)
        val pressureView = findViewById<TextView>(R.id.pressureResult)
        val windView = findViewById<TextView>(R.id.windResult)
        val solView = findViewById<TextView>(R.id.solResult)
        val seasonView = findViewById<TextView>(R.id.seasonResult)
        val timestampView = findViewById<TextView>(R.id.timestampResult)

        solView.text = getString(R.string.label_sol_format, weather.sol)
        seasonView.text = getString(
            R.string.label_season_format,
            weather.season?.takeIf { it.isNotBlank() } ?: getString(R.string.value_no_data)
        )
        temperatureView.text = getString(
            R.string.label_temp_format,
            formatValue(weather.averageTemp, R.string.format_celsius),
            formatValue(weather.minTemp, R.string.format_celsius),
            formatValue(weather.maxTemp, R.string.format_celsius)
        )
        pressureView.text = getString(
            R.string.label_pressure_format,
            formatValue(weather.pressure, R.string.format_pressure)
        )
        windView.text = getString(
            R.string.label_wind_format,
            formatValue(weather.windSpeed, R.string.format_wind)
        )
        timestampView.text = getString(
            R.string.label_timestamp_format,
            weather.firstUtc.takeIf { it?.isNotBlank() == true } ?: getString(R.string.value_no_data)
        )
    }

    private fun formatValue(rawValue: Double?, formatterRes: Int): String {
        if (rawValue == null || rawValue.isNaN()) {
            return getString(R.string.value_no_data)
        }
        return getString(formatterRes, rawValue)
    }

    private fun toggleLoading(show: Boolean) {
        val refreshButton = findViewById<MaterialButton>(R.id.refreshButton)
        val indicator = findViewById<CircularProgressIndicator>(R.id.loadingIndicator)
        refreshButton.isEnabled = !show
        indicator.visibility = if (show) View.VISIBLE else View.GONE
    }
}
