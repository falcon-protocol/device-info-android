package com.falconlabs.deviceinfo.sample

import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.util.Log
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import com.falconlabs.deviceinfo.AndroidDeviceInfoProvider
import com.falconlabs.deviceinfo.DeviceInfo
import com.falconlabs.deviceinfo.DeviceInfoCollector

/**
 * Shows the latest device snapshot. Collection runs in the background through the library's
 * [DeviceInfoCollector], exactly as an app should use it before ad requests; "Refresh"
 * starts a new collection and the screen updates when it completes.
 */
class MainActivity : ComponentActivity() {
    private val collector by lazy { sharedCollector(applicationContext) }

    private lateinit var snapshotText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val padding = (16 * resources.displayMetrics.density).toInt()
        snapshotText = monospaceText()
        val refreshButton = Button(this).apply {
            text = "Refresh"
            setOnClickListener { refresh() }
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padding, padding, padding, padding)
            addView(refreshButton)
            addView(snapshotText)
        }
        setContentView(ScrollView(this).apply { addView(column) })
    }

    override fun onResume() {
        super.onResume()
        collector.latest()?.let(::show)
        refresh()
    }

    /** A refresh already in progress makes this a no-op; its result is shown when it lands. */
    private fun refresh() {
        collector.refresh { snapshot -> runOnUiThread { show(snapshot) } }
    }

    private fun show(snapshot: DeviceInfoCollector.Snapshot) {
        val text = "collectedAtMillis    = ${snapshot.collectedAtMillis}\n" +
            "durationMillis       = ${snapshot.durationMillis}\n" +
            format(snapshot.info)
        snapshotText.text = text
        // Also logged so values can be read with `adb logcat -s DeviceInfoSample` when the screen is off.
        text.lines().forEach { Log.i(LOG_TAG, it) }
    }

    /** Labels come from property references, so they always match the names in the code. */
    private fun format(info: DeviceInfo): String = listOf(
        info::brand,
        info::manufacturer,
        info::model,
        info::hardware,
        info::board,
        info::osVersion,
        info::sdkInt,
        info::deviceType,
        info::isEmulator,
        info::isLowRamDevice,
        info::ramTotalMB,
        info::ramAvailableMB,
        info::storageTotalMB,
        info::storageFreeMB,
        info::batteryLevel,
        info::batteryStatus,
        info::powerSource,
        info::isPowerSaveMode,
        info::isAirplaneMode,
        info::audioOutput,
        info::carrier,
        info::locales,
        info::localeRegion,
        info::timezone,
        info::epochMillis,
        info::utcOffsetMinutes,
        info::localTime,
        info::connectionType,
        info::cellularGeneration,
        info::isVpn,
        info::isMetered,
        info::isInternetValidated,
        info::screenWidthPx,
        info::screenHeightPx,
        info::screenScale
    ).joinToString("\n") { line(it.name, it.get()) }

    private fun line(name: String, value: Any?) = "${name.padEnd(20)} = ${value ?: "unknown"}"

    private fun monospaceText() = TextView(this).apply {
        typeface = Typeface.MONOSPACE
        textSize = 13f
        setTextIsSelectable(true)
    }

    private companion object {
        const val LOG_TAG = "DeviceInfoSample"

        /** One collector per process, shared by every Activity instance (rotation recreates the Activity). */
        @Volatile private var collector: DeviceInfoCollector? = null

        fun sharedCollector(context: Context): DeviceInfoCollector =
            collector ?: synchronized(this) {
                collector ?: DeviceInfoCollector(AndroidDeviceInfoProvider(context)).also { collector = it }
            }
    }
}
