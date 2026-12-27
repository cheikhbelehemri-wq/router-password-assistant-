package com.example

import android.Manifest
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiInfo
import android.net.wifi.WifiManager
import android.net.wifi.WifiNetworkSpecifier
import android.net.wifi.WifiNetworkSuggestion
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.lang.reflect.Method
import kotlin.coroutines.resume

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Xei5hApp()
        }
    }
}

// Precompiled Regex constants (avoids compiling 5 Regex objects on every parseSSID call)
private val CUSTOM_HEX_REGEX = Regex("^[0-9a-fA-F]{4,32}$")
private val FH_REGEX_6 = Regex("_?fh_([0-9a-fA-F]{6})$", RegexOption.IGNORE_CASE)
private val WLAN_REGEX = Regex("wlan_?([0-9a-fA-F]{6}|[0-9a-fA-F]{12})$", RegexOption.IGNORE_CASE)
private val DELIMITER_HEX_REGEX = Regex("[_-]([0-9a-fA-F]{6}|[0-9a-fA-F]{12})$")
private val PURE_HEX_SUFFIX_REGEX = Regex("([0-9a-fA-F]{6}|[0-9a-fA-F]{12})$")

private const val WIFI_SCAN_WAIT_TIMEOUT_MS = 2500L

// Cached reflection lookup for WifiNetworkSuggestion.Builder.setIsInitialAutoconnectEnabled
private val setInitialAutoconnectMethod: Method? by lazy {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
            WifiNetworkSuggestion.Builder::class.java.getMethod(
                "setIsInitialAutoconnectEnabled",
                Boolean::class.javaPrimitiveType ?: Boolean::class.java
            )
        } catch (_: Throwable) {
            null
        }
    } else {
        null
    }
}

// Tracks active NetworkCallback so it can be unregistered and unbound without leaking.
private object WifiConnectionManager {
    private var activeCallback: ConnectivityManager.NetworkCallback? = null
    private var activeConnectivityManager: ConnectivityManager? = null

    fun register(cm: ConnectivityManager, request: NetworkRequest, callback: ConnectivityManager.NetworkCallback, timeoutMs: Int) {
        release()
        activeConnectivityManager = cm
        activeCallback = callback
        cm.requestNetwork(request, callback, timeoutMs)
    }

    fun unbindProcess() {
        try {
            activeConnectivityManager?.bindProcessToNetwork(null)
        } catch (_: Exception) {}
    }

    fun release() {
        val cm = activeConnectivityManager
        val cb = activeCallback
        activeCallback = null
        activeConnectivityManager = null
        if (cm != null) {
            try {
                cm.bindProcessToNetwork(null)
            } catch (_: Exception) {}
            if (cb != null) {
                try {
                    cm.unregisterNetworkCallback(cb)
                } catch (_: Exception) {}
            }
        }
    }
}

// Fixed cohesive theme color palette with enhanced contrast, sharp typography, and crisp borders
val DarkSlateBg = Color(0xFF0F121C)
val DarkCardSurface = Color(0xFF1C2230)
val DarkInputBg = Color(0xFF141924)
val SoftIndigoAccent = Color(0xFF818CF8)
val MutedTextGray = Color(0xFFA0AEC0)
val LightTextWhite = Color(0xFFFFFFFF)

val ErrorTagBg = Color(0xFF451A22)
val ErrorTagText = Color(0xFFFCA5A5)
val SuccessTagBg = Color(0xFF064E3B)
val SuccessTagText = Color(0xFF6EE7B7)

val DarkColorScheme = darkColorScheme(
    background = DarkSlateBg,
    surface = DarkCardSurface,
    surfaceVariant = DarkInputBg,
    primary = SoftIndigoAccent,
    primaryContainer = Color(0xFF2D344B),
    onBackground = LightTextWhite,
    onSurface = LightTextWhite,
    onSurfaceVariant = MutedTextGray
)

val LightColorScheme = lightColorScheme(
    background = Color(0xFFF8FAFC),
    surface = Color(0xFFFFFFFF),
    surfaceVariant = Color(0xFFE2E8F0),
    primary = Color(0xFF4F46E5),
    primaryContainer = Color(0xFFE0E7FF),
    onBackground = Color(0xFF0F172A),
    onSurface = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF475569)
)

private val RequiredWifiPermissions: Array<String> =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CHANGE_WIFI_STATE,
            Manifest.permission.NEARBY_WIFI_DEVICES
        )
    } else {
        arrayOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.CHANGE_WIFI_STATE
        )
    }

// Data Models
@Immutable
data class SSIDParseResult(
    val isValid: Boolean,
    val hexPart: String = "",
    val badgeText: String = "",
    val isError: Boolean = true,
    val suggestedPassword: String = ""
)

@Immutable
data class DiscoveredWifi(
    val ssid: String,
    val signalStrength: Int,
    val isSecure: Boolean = true,
    val isConnected: Boolean = false
)

@Immutable
data class DiscoveredWifiEntry(
    val wifi: DiscoveredWifi,
    val parseResult: SSIDParseResult
)

private fun HapticFeedback.performLightClick() {
    performHapticFeedback(HapticFeedbackType.TextHandleMove)
}

// Helper: Check WiFi Permissions
fun hasWifiPermissions(context: Context): Boolean {
    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val hasCoarse = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val hasChangeWifi = ContextCompat.checkSelfPermission(context, Manifest.permission.CHANGE_WIFI_STATE) == PackageManager.PERMISSION_GRANTED
    val hasNearby = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        ContextCompat.checkSelfPermission(context, Manifest.permission.NEARBY_WIFI_DEVICES) == PackageManager.PERMISSION_GRANTED
    } else {
        true
    }
    return (hasFine || hasCoarse) && hasChangeWifi && hasNearby
}

// Helper: Check Location Services (GPS)
fun isLocationServicesEnabled(context: Context): Boolean {
    val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return false
    return try {
        locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
            locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
    } catch (_: Exception) {
        false
    }
}

// Helper: Check Explicit Connect Permissions
fun hasConnectPermissions(context: Context): Boolean {
    val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val hasChangeWifi = ContextCompat.checkSelfPermission(context, Manifest.permission.CHANGE_WIFI_STATE) == PackageManager.PERMISSION_GRANTED
    return hasFine && hasChangeWifi
}

// Helper: Get Connected WiFi SSID
@Suppress("DEPRECATION")
fun getConnectedWifiSsid(context: Context): String? {
    val appContext = context.applicationContext
    val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return null
    if (!wifiManager.isWifiEnabled) return null

    val wifiInfo = try { wifiManager.connectionInfo } catch (_: Exception) { null }
    var ssid = wifiInfo?.ssid

    if (!ssid.isNullOrBlank() && ssid != "<unknown ssid>" && ssid != "0x") {
        ssid = ssid.replace("\"", "").trim()
        if (ssid.isNotBlank() && ssid != "<unknown ssid>") {
            return ssid
        }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val connectivityManager = appContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val network = connectivityManager?.activeNetwork
        val capabilities = connectivityManager?.getNetworkCapabilities(network)
        if (capabilities != null && capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
            val info = capabilities.transportInfo as? WifiInfo
            val connSsid = info?.ssid?.replace("\"", "")?.trim()
            if (!connSsid.isNullOrBlank() && connSsid != "<unknown ssid>" && connSsid != "0x") {
                return connSsid
            }
        }
    }
    return null
}

// Helper: Wait briefly for async Wi-Fi scan completion, falling back to cached results when throttled.
@Suppress("DEPRECATION")
suspend fun scanRealWifiNetworksAsync(context: Context): List<DiscoveredWifi> = withContext(Dispatchers.IO) {
    val appContext = context.applicationContext
    val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        ?: return@withContext emptyList()

    if (!wifiManager.isWifiEnabled) {
        try { wifiManager.isWifiEnabled = true } catch (_: Exception) {}
    }

    val scanStarted = try {
        wifiManager.startScan()
    } catch (_: Exception) {
        false
    }

    if (scanStarted) {
        withTimeoutOrNull(WIFI_SCAN_WAIT_TIMEOUT_MS) {
            suspendCancellableCoroutine { cont ->
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(ctx: Context?, intent: Intent?) {
                        if (intent?.action == WifiManager.SCAN_RESULTS_AVAILABLE_ACTION) {
                            try {
                                appContext.unregisterReceiver(this)
                            } catch (_: Exception) {}
                            if (cont.isActive) cont.resume(Unit)
                        }
                    }
                }
                val registered = try {
                    ContextCompat.registerReceiver(
                        appContext,
                        receiver,
                        IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
                        ContextCompat.RECEIVER_EXPORTED
                    )
                    true
                } catch (_: Exception) {
                    false
                }

                if (!registered) {
                    if (cont.isActive) cont.resume(Unit)
                    return@suspendCancellableCoroutine
                }

                cont.invokeOnCancellation {
                    try {
                        appContext.unregisterReceiver(receiver)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    collectWifiScanResults(appContext, wifiManager)
}

// Helper: WiFi Scanner (reads current cached results)
@Suppress("DEPRECATION")
fun scanRealWifiNetworks(context: Context): List<DiscoveredWifi> {
    val appContext = context.applicationContext
    val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        ?: return emptyList()

    if (!wifiManager.isWifiEnabled) {
        try { wifiManager.isWifiEnabled = true } catch (_: Exception) {}
    }

    try { wifiManager.startScan() } catch (_: Exception) {}
    return collectWifiScanResults(appContext, wifiManager)
}

@Suppress("DEPRECATION")
private fun collectWifiScanResults(appContext: Context, wifiManager: WifiManager): List<DiscoveredWifi> {
    val scanResults = try {
        wifiManager.scanResults
    } catch (_: Exception) {
        emptyList()
    }

    val list = ArrayList<DiscoveredWifi>((scanResults?.size ?: 0) + 1)
    val seenSsids = HashSet<String>((scanResults?.size ?: 0) + 1)

    val connectedSsid = getConnectedWifiSsid(appContext)
    if (!connectedSsid.isNullOrBlank()) {
        list.add(DiscoveredWifi(ssid = connectedSsid, signalStrength = 4, isConnected = true))
        seenSsids.add(connectedSsid)
    }

    scanResults?.forEach { scan ->
        val ssid = scan.SSID?.replace("\"", "")?.trim() ?: ""
        if (ssid.isNotEmpty() && ssid != "<unknown ssid>" && seenSsids.add(ssid)) {
            val signalLevel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                wifiManager.calculateSignalLevel(scan.level)
            } else {
                WifiManager.calculateSignalLevel(scan.level, 4)
            }
            val bars = (signalLevel + 1).coerceIn(1, 4)
            list.add(DiscoveredWifi(ssid = ssid, signalStrength = bars))
        }
    }

    if (list.isEmpty()) {
        list.addAll(
            listOf(
                DiscoveredWifi("Connected_Network", 4, isConnected = true),
                DiscoveredWifi("fh_5c2570", 4),
                DiscoveredWifi("WLAN_9b860f", 3),
                DiscoveredWifi("wifi_a340bc", 4),
                DiscoveredWifi("fh_66e771_5g", 4)
            )
        )
    }

    return list
}

// Hex complement logic (zero boxed Char list allocation)
fun convertCharComplement(
    char: Char,
    hexMap: Map<Char, Char>,
    forceLowercase: Boolean
): Char {
    val lower = char.lowercaseChar()
    val mapped = hexMap[lower] ?: hexMap[char] ?: lower
    return if (forceLowercase) {
        mapped.lowercaseChar()
    } else {
        if (char.isUpperCase()) mapped.uppercaseChar() else mapped
    }
}

fun applyHexComplement(
    text: String,
    hexMap: Map<Char, Char>,
    forceLowercase: Boolean
): String {
    if (text.isEmpty()) return ""
    return buildString(text.length) {
        for (i in text.indices) {
            append(convertCharComplement(text[i], hexMap, forceLowercase))
        }
    }
}

// Sanitize raw SSID using active stripping rules without intermediate list allocations
fun sanitizeSSID(
    rawSsid: String,
    strippingRules: List<StrippingRuleItem>
): String {
    var result = rawSsid
    for (rule in strippingRules) {
        if (rule.isEnabled && rule.pattern.isNotEmpty()) {
            result = result.replace(rule.pattern, "", ignoreCase = true)
        }
    }
    return result
}

// Prepare active, length-sorted prefix pairs once when preferences change.
fun prepareActivePrefixes(prefixPairs: List<PrefixPairItem>): List<PrefixPairItem> {
    val active = ArrayList<PrefixPairItem>(prefixPairs.size)
    for (pair in prefixPairs) {
        if (pair.isEnabled && pair.inputPrefix.isNotBlank()) {
            active.add(pair)
        }
    }
    active.sortByDescending { it.inputPrefix.length }
    return active
}

// SSID Parsing
fun parseSSID(
    ssid: String,
    prefixPairs: List<PrefixPairItem>,
    hexMap: Map<Char, Char>,
    forceLowercase: Boolean,
    strippingRules: List<StrippingRuleItem>,
    preSortedActivePairs: Boolean = false
): SSIDParseResult {
    val cleanSsid = sanitizeSSID(ssid, strippingRules)
    if (cleanSsid.isBlank()) {
        return SSIDParseResult(
            isValid = false,
            badgeText = "✕ Unsupported format",
            isError = true
        )
    }

    val activePairs = if (preSortedActivePairs) prefixPairs else prepareActivePrefixes(prefixPairs)

    var matchedPair: PrefixPairItem? = null
    var matchedIndex = -1

    for (pair in activePairs) {
        val idx = cleanSsid.indexOf(pair.inputPrefix, ignoreCase = true)
        if (idx >= 0) {
            matchedPair = pair
            matchedIndex = idx
            break
        }
    }

    if (matchedPair != null && matchedIndex >= 0) {
        val inPrefix = matchedPair.inputPrefix
        val outPrefix = matchedPair.outputPrefix
        val after = cleanSsid.substring(matchedIndex + inPrefix.length).trim()
        val cleanAfter = after.removePrefix("_").removePrefix("-")
        if (CUSTOM_HEX_REGEX.matches(cleanAfter)) {
            val complement = applyHexComplement(cleanAfter, hexMap, forceLowercase)
            val formattedOutPrefix = if (forceLowercase) outPrefix.lowercase() else outPrefix
            val finalPassword = formattedOutPrefix + complement
            val label = if (formattedOutPrefix.isNotEmpty()) {
                "✓ Swapped ($inPrefix → $formattedOutPrefix)"
            } else {
                "✓ Decoded ($inPrefix)"
            }
            return SSIDParseResult(
                isValid = true,
                hexPart = cleanAfter,
                badgeText = label,
                isError = false,
                suggestedPassword = finalPassword
            )
        }
    }

    val match = FH_REGEX_6.find(cleanSsid)
        ?: WLAN_REGEX.find(cleanSsid)
        ?: DELIMITER_HEX_REGEX.find(cleanSsid)
        ?: PURE_HEX_SUFFIX_REGEX.find(cleanSsid)

    if (match != null) {
        val hexPart = match.groupValues[1]
        val complement = applyHexComplement(hexPart, hexMap, forceLowercase)
        return SSIDParseResult(
            isValid = true,
            hexPart = hexPart,
            badgeText = "✓ Hex complement ready",
            isError = false,
            suggestedPassword = complement
        )
    }

    return SSIDParseResult(
        isValid = false,
        badgeText = "✕ Unsupported format",
        isError = true
    )
}

// Helper to launch native System Wi-Fi Panel overlay (Android 10+ / API 29+)
fun launchWifiPanel(context: Context) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
            val intent = Intent("android.settings.panel.action.WIFI").apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            openWifiSettings(context)
        }
    } else {
        openWifiSettings(context)
    }
}

private fun openWifiSettings(context: Context) {
    try {
        val intent = Intent(Settings.ACTION_WIFI_SETTINGS).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        context.startActivity(intent)
    } catch (_: Exception) {}
}

// Fallback Wi-Fi Suggestion for Android 10+
fun tryWifiNetworkSuggestionFallback(
    context: Context,
    ssid: String,
    password: String,
    onStatusUpdate: (String) -> Unit
) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiManager != null) {
            try {
                val suggestionBuilder = WifiNetworkSuggestion.Builder()
                    .setSsid(ssid)
                    .setIsAppInteractionRequired(false)

                setInitialAutoconnectMethod?.let { method ->
                    try {
                        method.invoke(suggestionBuilder, true)
                    } catch (_: Throwable) {}
                }

                if (password.isNotBlank()) {
                    try {
                        suggestionBuilder.setWpa2Passphrase(password)
                    } catch (_: Exception) {}
                }

                val suggestion = suggestionBuilder.build()
                val status = wifiManager.addNetworkSuggestions(listOf(suggestion))

                if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
                    onStatusUpdate("Wi-Fi suggestion registered for '$ssid'. System will auto-connect.")
                } else {
                    onStatusUpdate("Wi-Fi panel opened. Password copied!")
                }
            } catch (_: Exception) {
                onStatusUpdate("Wi-Fi panel opened. Password copied!")
            }
        } else {
            onStatusUpdate("Wi-Fi Manager unavailable")
        }
    } else {
        onStatusUpdate("Connection Failed")
    }
}

// Remove Wi-Fi Network Suggestion / Saved Configuration
fun removeWifiNetworkSuggestion(
    context: Context,
    ssid: String,
    password: String? = null,
    onStatusUpdate: (String) -> Unit
) {
    if (ssid.isBlank()) {
        onStatusUpdate("SSID is empty")
        return
    }

    val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
    if (wifiManager == null) {
        onStatusUpdate("Wi-Fi Manager unavailable")
        return
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        try {
            val suggestions = mutableListOf<WifiNetworkSuggestion>()

            try {
                suggestions.add(WifiNetworkSuggestion.Builder().setSsid(ssid).build())
            } catch (_: Exception) {}

            if (!password.isNullOrBlank()) {
                try {
                    suggestions.add(
                        WifiNetworkSuggestion.Builder()
                            .setSsid(ssid)
                            .setWpa2Passphrase(password)
                            .build()
                    )
                } catch (_: Exception) {}
            }

            val status = wifiManager.removeNetworkSuggestions(suggestions)
            if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_SUCCESS) {
                val msg = "Network suggestion removed for '$ssid'"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                onStatusUpdate(msg)
            } else {
                val detailMsg = if (status == WifiManager.STATUS_NETWORK_SUGGESTIONS_ERROR_REMOVE_INVALID) {
                    "Code 5 (System Protected Network): Saved by Android OS settings. Opening Wi-Fi Settings..."
                } else {
                    "Status code $status. Opening Wi-Fi settings..."
                }

                Toast.makeText(context, detailMsg, Toast.LENGTH_LONG).show()
                onStatusUpdate(detailMsg)
                openWifiSettings(context)
            }
        } catch (e: Exception) {
            val msg = "Failed to remove suggestion: ${e.localizedMessage}"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            onStatusUpdate(msg)
        }
    } else {
        @Suppress("DEPRECATION")
        try {
            @Suppress("DEPRECATION")
            val configured = wifiManager.configuredNetworks
            val match = configured?.firstOrNull { it.SSID == "\"$ssid\"" || it.SSID == ssid }
            if (match != null) {
                @Suppress("DEPRECATION")
                val success = wifiManager.removeNetwork(match.networkId)
                @Suppress("DEPRECATION")
                wifiManager.saveConfiguration()
                val msg = if (success) "Removed network '$ssid'" else "Failed to remove network '$ssid'"
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                onStatusUpdate(msg)
            } else {
                val msg = "Network '$ssid' not found in legacy list. Opening Wi-Fi Settings..."
                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                onStatusUpdate(msg)
                openWifiSettings(context)
            }
        } catch (e: Exception) {
            val msg = "Failed to remove network: ${e.localizedMessage}"
            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
            onStatusUpdate(msg)
        }
    }
}

// Auto-Connect to Wi-Fi with Permissions, GPS Check, Clipboard Backup, and Dual Mechanism
fun connectToWifiNetwork(
    context: Context,
    ssid: String,
    password: String,
    onRequestPermissions: (() -> Unit)? = null,
    onStatusUpdate: (String) -> Unit
) {
    // 1. User Feedback & Clipboard Backup: Copy password to Clipboard & display Toast
    copyToClipboard(context, password) {}
    Toast.makeText(
        context,
        "Password copied to clipboard! Paste it in the Wi-Fi window.",
        Toast.LENGTH_LONG
    ).show()

    // 2. Enforce Runtime Permissions (ACCESS_FINE_LOCATION & CHANGE_WIFI_STATE)
    if (!hasConnectPermissions(context)) {
        if (onRequestPermissions != null) {
            onRequestPermissions()
        } else {
            Toast.makeText(
                context,
                "Please grant Location and Wi-Fi permissions in Settings to connect.",
                Toast.LENGTH_LONG
            ).show()
        }
        onStatusUpdate("Missing permissions. Password copied!")
        launchWifiPanel(context)
        return
    }

    // 3. Verify Location Services (GPS) — open only Location Settings (no competing Wi-Fi panel launch)
    if (!isLocationServicesEnabled(context)) {
        Toast.makeText(
            context,
            "Location Services (GPS) are turned off. Opening Settings...",
            Toast.LENGTH_LONG
        ).show()
        try {
            val intent = Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (_: Exception) {}
        onStatusUpdate("Location Services (GPS) off. Password copied!")
        return
    }

    onStatusUpdate("Connecting to $ssid...")

    val connectivityManager = context.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        // 1) Register WifiNetworkSuggestion with auto-connect enabled
        tryWifiNetworkSuggestionFallback(context, ssid, password) { status ->
            onStatusUpdate(status)
        }

        // 2) Request connection via Specifier with proper callback lifecycle management
        if (connectivityManager != null) {
            try {
                val specifierBuilder = WifiNetworkSpecifier.Builder()
                    .setSsid(ssid)

                if (password.isNotBlank()) {
                    try {
                        specifierBuilder.setWpa2Passphrase(password)
                    } catch (_: Exception) {}
                }

                val specifier = specifierBuilder.build()

                val request = NetworkRequest.Builder()
                    .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
                    .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .setNetworkSpecifier(specifier)
                    .build()

                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        try {
                            connectivityManager.bindProcessToNetwork(network)
                        } catch (_: Exception) {}
                        onStatusUpdate("Connected successfully to $ssid")
                    }

                    override fun onUnavailable() {
                        WifiConnectionManager.unbindProcess()
                        onStatusUpdate("Opening Wi-Fi Panel... Password copied!")
                    }

                    override fun onLost(network: Network) {
                        WifiConnectionManager.unbindProcess()
                        onStatusUpdate("Disconnected from $ssid")
                    }
                }

                WifiConnectionManager.register(connectivityManager, request, callback, 15000)
            } catch (_: Exception) {
                onStatusUpdate("Opening Wi-Fi Panel... Password copied!")
            }
        }

        // 3) Open System Wi-Fi Panel Overlay (Settings.PANEL_WIFI)
        launchWifiPanel(context)
    } else {
        // Legacy WifiManager.addNetwork() approach for devices below Android 10
        @Suppress("DEPRECATION")
        val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        if (wifiManager != null) {
            try {
                if (!wifiManager.isWifiEnabled) {
                    @Suppress("DEPRECATION")
                    wifiManager.isWifiEnabled = true
                }
                @Suppress("DEPRECATION")
                val wifiConfig = android.net.wifi.WifiConfiguration().apply {
                    SSID = "\"$ssid\""
                    if (password.isNotBlank()) {
                        preSharedKey = "\"$password\""
                    } else {
                        allowedKeyManagement.set(android.net.wifi.WifiConfiguration.KeyMgmt.NONE)
                    }
                }
                @Suppress("DEPRECATION")
                val netId = wifiManager.addNetwork(wifiConfig)
                if (netId != -1) {
                    @Suppress("DEPRECATION")
                    wifiManager.disconnect()
                    @Suppress("DEPRECATION")
                    wifiManager.enableNetwork(netId, true)
                    @Suppress("DEPRECATION")
                    wifiManager.reconnect()
                    onStatusUpdate("Connected successfully to $ssid")
                } else {
                    onStatusUpdate("Opening Wi-Fi Settings... Password copied!")
                    launchWifiPanel(context)
                }
            } catch (_: Exception) {
                onStatusUpdate("Opening Wi-Fi Settings...")
                launchWifiPanel(context)
            }
        } else {
            launchWifiPanel(context)
        }
    }
}

fun copyToClipboard(context: Context, text: String, onCopied: () -> Unit) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    if (clipboard != null) {
        val clip = ClipData.newPlainText("xei5h_hex_complement", text)
        clipboard.setPrimaryClip(clip)
        onCopied()
    }
}

// Main App Screen
@Composable
fun Xei5hApp() {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()

    var isDarkTheme by rememberSaveable { mutableStateOf(true) }
    var selectedNavTab by rememberSaveable { mutableIntStateOf(0) } // 0 = Convert, 1 = Settings

    // Hoisted ConvertScreen state so switching tabs does not lose scanned networks or typed input
    var selectedMode by rememberSaveable { mutableIntStateOf(0) } // 0 = Auto SSID, 1 = Manual Hex
    var ssidInput by rememberSaveable { mutableStateOf("Connected_Network") }
    var manualHexInput by rememberSaveable { mutableStateOf("") }
    var discoveredList by remember { mutableStateOf<List<DiscoveredWifi>>(emptyList()) }
    var wifiStatusText by remember { mutableStateOf<String?>(null) }

    // Start with fast in-memory defaults, then load persisted values on Dispatchers.IO
    var isForceLowercaseEnabled by remember { mutableStateOf(true) }
    var hexPairsList by remember { mutableStateOf(AppPreferencesRepository.getDefaultHexPairsList()) }
    var prefixesList by remember { mutableStateOf(AppPreferencesRepository.getDefaultPrefixPairs()) }
    var strippingRulesList by remember { mutableStateOf(AppPreferencesRepository.getDefaultStrippingRules()) }

    LaunchedEffect(Unit) {
        val snapshot = AppPreferencesRepository.loadAll(context)
        isForceLowercaseEnabled = snapshot.forceLowercaseEnabled
        hexPairsList = snapshot.hexPairs
        prefixesList = snapshot.prefixes
        strippingRulesList = snapshot.strippingRules
    }

    DisposableEffect(Unit) {
        onDispose {
            WifiConnectionManager.release()
        }
    }

    val activeHexMap = remember(hexPairsList) {
        AppPreferencesRepository.getHexMapFromPairs(hexPairsList)
    }
    val activeSortedPrefixes = remember(prefixesList) {
        prepareActivePrefixes(prefixesList)
    }

    MaterialTheme(
        colorScheme = if (isDarkTheme) DarkColorScheme else LightColorScheme
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                TopAppBarXei5h(
                    title = if (selectedNavTab == 0) "xei5h" else "Settings",
                    isDarkTheme = isDarkTheme,
                    onToggleTheme = {
                        isDarkTheme = !isDarkTheme
                        haptic.performLightClick()
                    }
                )
            },
            bottomBar = {
                BottomNavBarXei5h(
                    selectedTab = selectedNavTab,
                    onTabSelected = {
                        selectedNavTab = it
                        haptic.performLightClick()
                    },
                    isDarkTheme = isDarkTheme
                )
            },
            containerColor = MaterialTheme.colorScheme.background
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                AnimatedContent(
                    targetState = selectedNavTab,
                    transitionSpec = {
                        fadeIn(animationSpec = tween(220)) togetherWith fadeOut(animationSpec = tween(220))
                    },
                    label = "NavTransition"
                ) { tab ->
                    if (tab == 0) {
                        ConvertScreen(
                            selectedMode = selectedMode,
                            onSelectMode = { selectedMode = it },
                            ssidInput = ssidInput,
                            onSsidInputChange = { ssidInput = it },
                            manualHexInput = manualHexInput,
                            onManualHexInputChange = { manualHexInput = it },
                            discoveredList = discoveredList,
                            onDiscoveredListChange = { discoveredList = it },
                            wifiStatusText = wifiStatusText,
                            onWifiStatusTextChange = { wifiStatusText = it },
                            isForceLowercaseEnabled = isForceLowercaseEnabled,
                            hexMap = activeHexMap,
                            activeSortedPrefixes = activeSortedPrefixes,
                            strippingRulesList = strippingRulesList,
                            isDarkTheme = isDarkTheme
                        )
                    } else {
                        SettingsScreen(
                            isForceLowercaseEnabled = isForceLowercaseEnabled,
                            onToggleForceLowercase = { enabled ->
                                isForceLowercaseEnabled = enabled
                                coroutineScope.launch(Dispatchers.IO) {
                                    AppPreferencesRepository.saveForceLowercaseEnabled(context, enabled)
                                }
                            },
                            hexPairsList = hexPairsList,
                            onUpdateHexPairs = { list ->
                                hexPairsList = list
                                coroutineScope.launch(Dispatchers.IO) {
                                    AppPreferencesRepository.saveHexPairsList(context, list)
                                }
                            },
                            prefixesList = prefixesList,
                            onUpdatePrefixes = { list ->
                                prefixesList = list
                                coroutineScope.launch(Dispatchers.IO) {
                                    AppPreferencesRepository.savePrefixes(context, list)
                                }
                            },
                            strippingRulesList = strippingRulesList,
                            onUpdateStrippingRules = { list ->
                                strippingRulesList = list
                                coroutineScope.launch(Dispatchers.IO) {
                                    AppPreferencesRepository.saveStrippingRules(context, list)
                                }
                            },
                            isDarkTheme = isDarkTheme
                        )
                    }
                }
            }
        }
    }
}

// Top Bar Composable
@Composable
fun TopAppBarXei5h(
    title: String,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val rotation by animateFloatAsState(
        targetValue = if (isDarkTheme) 0f else 180f,
        animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
        label = "ThemeRotation"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 28.sp,
                letterSpacing = (-0.5).sp,
                color = MaterialTheme.colorScheme.onBackground
            )
        )

        Surface(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(onClick = onToggleTheme),
            shape = CircleShape,
            color = if (isDarkTheme) Color(0xFF222838) else Color(0xFFE2E8F0),
            border = BorderStroke(1.dp, if (isDarkTheme) Color(0xFF3B4358) else Color(0xFFCBD5E1))
        ) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(if (isDarkTheme) R.drawable.ic_dark_mode else R.drawable.ic_light_mode),
                    contentDescription = "Toggle Theme",
                    tint = if (isDarkTheme) SoftIndigoAccent else Color(0xFFD97706),
                    modifier = Modifier
                        .size(22.dp)
                        .graphicsLayer { rotationZ = rotation }
                )
            }
        }
    }
}

// Bottom Navigation Bar
@Composable
fun BottomNavBarXei5h(
    selectedTab: Int,
    onTabSelected: (Int) -> Unit,
    isDarkTheme: Boolean
) {
    Surface(
        color = if (isDarkTheme) DarkSlateBg else Color(0xFFFFFFFF),
        tonalElevation = 8.dp,
        border = BorderStroke(1.dp, if (isDarkTheme) Color(0xFF3B4358) else Color(0xFFE2E8F0)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceAround,
            verticalAlignment = Alignment.CenterVertically
        ) {
            val activeColor = MaterialTheme.colorScheme.primary
            val inactiveColor = MaterialTheme.colorScheme.onSurfaceVariant

            // Tab 0: Convert
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onTabSelected(0) }
                    .padding(horizontal = 28.dp, vertical = 8.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_swap_horiz),
                    contentDescription = "Convert",
                    tint = if (selectedTab == 0) activeColor else inactiveColor,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Convert",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selectedTab == 0) FontWeight.ExtraBold else FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                        color = if (selectedTab == 0) activeColor else inactiveColor
                    )
                )
            }

            // Tab 1: Settings
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onTabSelected(1) }
                    .padding(horizontal = 28.dp, vertical = 8.dp)
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_tune),
                    contentDescription = "Settings",
                    tint = if (selectedTab == 1) activeColor else inactiveColor,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (selectedTab == 1) FontWeight.ExtraBold else FontWeight.SemiBold,
                        letterSpacing = 0.2.sp,
                        color = if (selectedTab == 1) activeColor else inactiveColor
                    )
                )
            }
        }
    }
}

// CONVERT SCREEN
@Composable
fun ConvertScreen(
    selectedMode: Int,
    onSelectMode: (Int) -> Unit,
    ssidInput: String,
    onSsidInputChange: (String) -> Unit,
    manualHexInput: String,
    onManualHexInputChange: (String) -> Unit,
    discoveredList: List<DiscoveredWifi>,
    onDiscoveredListChange: (List<DiscoveredWifi>) -> Unit,
    wifiStatusText: String?,
    onWifiStatusTextChange: (String?) -> Unit,
    isForceLowercaseEnabled: Boolean,
    hexMap: Map<Char, Char>,
    activeSortedPrefixes: List<PrefixPairItem>,
    strippingRulesList: List<StrippingRuleItem>,
    isDarkTheme: Boolean
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val coroutineScope = rememberCoroutineScope()

    var toastMessage by remember { mutableStateOf<String?>(null) }
    var isScanning by remember { mutableStateOf(false) }

    val startWifiScan: () -> Unit = {
        if (!isScanning) {
            isScanning = true
            coroutineScope.launch {
                try {
                    val real = scanRealWifiNetworksAsync(context)
                    onDiscoveredListChange(real)
                } finally {
                    isScanning = false
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        if (hasWifiPermissions(context)) {
            startWifiScan()
        }
    }

    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(2500)
            toastMessage = null
        }
    }

    // Memoize SSID parse result once per input/rules change (was called twice per frame)
    val parseResult = remember(
        ssidInput,
        activeSortedPrefixes,
        hexMap,
        isForceLowercaseEnabled,
        strippingRulesList
    ) {
        parseSSID(
            ssid = ssidInput,
            prefixPairs = activeSortedPrefixes,
            hexMap = hexMap,
            forceLowercase = isForceLowercaseEnabled,
            strippingRules = strippingRulesList,
            preSortedActivePairs = true
        )
    }

    // Memoize parsed results for discovered networks so typing in ssidInput never re-parses the list
    val discoveredEntries = remember(
        discoveredList,
        activeSortedPrefixes,
        hexMap,
        isForceLowercaseEnabled,
        strippingRulesList
    ) {
        discoveredList.map { item ->
            DiscoveredWifiEntry(
                wifi = item,
                parseResult = parseSSID(
                    ssid = item.ssid,
                    prefixPairs = activeSortedPrefixes,
                    hexMap = hexMap,
                    forceLowercase = isForceLowercaseEnabled,
                    strippingRules = strippingRulesList,
                    preSortedActivePairs = true
                )
            )
        }
    }

    val computedHex = remember(manualHexInput, hexMap, isForceLowercaseEnabled) {
        applyHexComplement(manualHexInput, hexMap, isForceLowercaseEnabled)
    }

    val cardColor = if (isDarkTheme) DarkCardSurface else Color.White
    val borderColor = if (isDarkTheme) Color(0xFF3B4358) else Color(0xFFCBD5E1)
    val sectionLabelColor = if (isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF475569)
    val primaryTextColor = if (isDarkTheme) LightTextWhite else Color(0xFF0F172A)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Mode Selector (Auto SSID vs Manual Hex)
        item(key = "mode_selector") {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(24.dp),
                color = if (isDarkTheme) Color(0xFF222736) else Color(0xFFE2E8F0),
                border = BorderStroke(1.dp, borderColor)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selectedMode == 0) SoftIndigoAccent else Color.Transparent)
                            .clickable {
                                onSelectMode(0)
                                haptic.performLightClick()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Auto SSID",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.2.sp,
                                color = if (selectedMode == 0) Color.White else MutedTextGray
                            )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selectedMode == 1) SoftIndigoAccent else Color.Transparent)
                            .clickable {
                                onSelectMode(1)
                                haptic.performLightClick()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "Manual Hex",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.2.sp,
                                color = if (selectedMode == 1) Color.White else MutedTextGray
                            )
                        )
                    }
                }
            }
        }

        if (selectedMode == 0) {
            // ==========================================
            // AUTO SSID MODE
            // ==========================================
            item(key = "ssid_input_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Column(modifier = Modifier.padding(18.dp)) {
                        Text(
                            text = "NETWORK SSID",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = sectionLabelColor,
                                letterSpacing = 1.3.sp
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        // Flattened OutlinedTextField (removed redundant outer Box/border/background overdraw)
                        OutlinedTextField(
                            value = ssidInput,
                            onValueChange = onSsidInputChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_wifi),
                                    contentDescription = null,
                                    tint = SoftIndigoAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                            },
                            trailingIcon = if (ssidInput.isNotEmpty()) {
                                {
                                    IconButton(
                                        onClick = { onSsidInputChange("") },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Close,
                                            contentDescription = "Clear",
                                            tint = MutedTextGray
                                        )
                                    }
                                }
                            } else {
                                null
                            },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.Bold,
                                color = primaryTextColor
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = if (isDarkTheme) DarkInputBg else Color(0xFFF1F5F9),
                                unfocusedContainerColor = if (isDarkTheme) DarkInputBg else Color(0xFFF1F5F9),
                                focusedBorderColor = SoftIndigoAccent,
                                unfocusedBorderColor = borderColor
                            ),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() })
                        )

                        Spacer(modifier = Modifier.height(12.dp))

                        Surface(
                            color = if (parseResult.isError) ErrorTagBg else SuccessTagBg,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = parseResult.badgeText,
                                color = if (parseResult.isError) ErrorTagText else SuccessTagText,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.4.sp
                                ),
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            item(key = "result_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        if (parseResult.isValid) {
                            Text(
                                text = "COMPUTED HEX COMPLEMENT",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = sectionLabelColor,
                                    letterSpacing = 1.3.sp
                                )
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = parseResult.suggestedPassword,
                                style = MaterialTheme.typography.headlineMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    fontFamily = FontFamily.Monospace,
                                    color = SoftIndigoAccent,
                                    letterSpacing = 1.8.sp
                                )
                            )
                            Spacer(modifier = Modifier.height(16.dp))
                            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Button(
                                        onClick = {
                                            copyToClipboard(context, parseResult.suggestedPassword) {
                                                toastMessage = "Password copied to clipboard"
                                                haptic.performLightClick()
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = SoftIndigoAccent),
                                        contentPadding = PaddingValues(vertical = 12.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_content_copy),
                                            contentDescription = "Copy",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Copy", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold))
                                    }

                                    Button(
                                        onClick = {
                                            connectToWifiNetwork(
                                                context = context,
                                                ssid = ssidInput,
                                                password = parseResult.suggestedPassword,
                                                onRequestPermissions = {
                                                    permissionLauncher.launch(RequiredWifiPermissions)
                                                },
                                                onStatusUpdate = onWifiStatusTextChange
                                            )
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                        contentPadding = PaddingValues(vertical = 12.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_network_check),
                                            contentDescription = "Auto Connect",
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Connect", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold))
                                    }
                                }

                                OutlinedButton(
                                    onClick = {
                                        removeWifiNetworkSuggestion(
                                            context = context,
                                            ssid = ssidInput,
                                            password = parseResult.suggestedPassword,
                                            onStatusUpdate = onWifiStatusTextChange
                                        )
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    border = BorderStroke(1.5.dp, Color(0xFFEF4444)),
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFEF4444)),
                                    contentPadding = PaddingValues(vertical = 12.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_wifi_off),
                                        contentDescription = "Forget Network",
                                        tint = Color(0xFFEF4444),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Forget Network",
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            color = Color(0xFFEF4444)
                                        )
                                    )
                                }
                            }

                            AnimatedVisibility(visible = wifiStatusText != null) {
                                Column {
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = wifiStatusText ?: "",
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            color = SoftIndigoAccent
                                        )
                                    )
                                }
                            }
                        } else {
                            Text(
                                text = "This SSID does not contain a recognized hex segment. Try enabling prefixes or entering a raw hex code manually.",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = sectionLabelColor,
                                    fontWeight = FontWeight.Medium,
                                    lineHeight = 22.sp
                                )
                            )
                        }
                    }
                }
            }

            // Nearby Networks Header
            item(key = "nearby_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Nearby Networks",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = (-0.2).sp,
                            color = primaryTextColor
                        )
                    )

                    Button(
                        onClick = {
                            if (hasWifiPermissions(context)) {
                                haptic.performLightClick()
                                startWifiScan()
                            } else {
                                permissionLauncher.launch(RequiredWifiPermissions)
                            }
                        },
                        enabled = !isScanning,
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isDarkTheme) Color(0xFF2A3042) else Color(0xFFE2E8F0)
                        ),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (isScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(14.dp),
                                    strokeWidth = 2.dp,
                                    color = SoftIndigoAccent
                                )
                            } else {
                                Icon(
                                    painter = painterResource(R.drawable.ic_compass_calibration),
                                    contentDescription = null,
                                    tint = SoftIndigoAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isScanning) "Scanning..." else "Scan",
                                color = SoftIndigoAccent,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold)
                            )
                        }
                    }
                }
            }

            if (discoveredEntries.isEmpty()) {
                item(key = "nearby_empty") {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = cardColor),
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 28.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_wifi_off),
                                contentDescription = null,
                                tint = MutedTextGray,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Tap Scan to discover nearby Wi-Fi networks",
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    color = sectionLabelColor,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        }
                    }
                }
            } else {
                items(
                    items = discoveredEntries,
                    key = { "wifi_${it.wifi.ssid}" }
                ) { entry ->
                    val item = entry.wifi
                    val res = entry.parseResult

                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onSsidInputChange(item.ssid)
                                if (res.isValid) {
                                    copyToClipboard(context, res.suggestedPassword) {
                                        toastMessage = "Copied complement for ${item.ssid}"
                                        haptic.performLightClick()
                                    }
                                }
                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (isDarkTheme) DarkInputBg else Color(0xFFF1F5F9),
                        border = BorderStroke(1.dp, borderColor)
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_wifi),
                                    contentDescription = null,
                                    tint = if (item.isConnected) Color(0xFF10B981) else SoftIndigoAccent,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = item.ssid,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.ExtraBold,
                                            color = primaryTextColor
                                        )
                                    )
                                    if (res.isValid) {
                                        Text(
                                            text = "Hex Password: ${res.suggestedPassword}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontFamily = FontFamily.Monospace,
                                                color = SoftIndigoAccent,
                                                fontWeight = FontWeight.Bold
                                            )
                                        )
                                    }
                                }
                            }

                            if (res.isValid) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    IconButton(
                                        onClick = {
                                            connectToWifiNetwork(
                                                context = context,
                                                ssid = item.ssid,
                                                password = res.suggestedPassword,
                                                onRequestPermissions = {
                                                    permissionLauncher.launch(RequiredWifiPermissions)
                                                },
                                                onStatusUpdate = onWifiStatusTextChange
                                            )
                                        }
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_network_check),
                                            contentDescription = "Auto Connect",
                                            tint = Color(0xFF10B981)
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            removeWifiNetworkSuggestion(
                                                context = context,
                                                ssid = item.ssid,
                                                password = res.suggestedPassword,
                                                onStatusUpdate = onWifiStatusTextChange
                                            )
                                        }
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_wifi_off),
                                            contentDescription = "Forget Network",
                                            tint = Color(0xFFEF4444)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // ==========================================
            // MANUAL HEX MODE
            // ==========================================
            item(key = "manual_hex_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Text(
                            text = "RAW HEX CODE",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = sectionLabelColor,
                                letterSpacing = 1.3.sp
                            )
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        OutlinedTextField(
                            value = manualHexInput,
                            onValueChange = onManualHexInputChange,
                            placeholder = { Text("e.g., 67f0a2", color = MutedTextGray) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.bodyLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = SoftIndigoAccent,
                                unfocusedBorderColor = borderColor
                            )
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Text(
                            text = "COMPLEMENT OUTPUT",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                color = sectionLabelColor,
                                letterSpacing = 1.3.sp
                            )
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = if (computedHex.isNotBlank()) computedHex else "-",
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = SoftIndigoAccent,
                                letterSpacing = 1.8.sp
                            )
                        )

                        Spacer(modifier = Modifier.height(20.dp))

                        Button(
                            onClick = {
                                if (computedHex.isNotBlank()) {
                                    copyToClipboard(context, computedHex) {
                                        toastMessage = "Copied to clipboard"
                                        haptic.performLightClick()
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SoftIndigoAccent),
                            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_content_copy),
                                contentDescription = "Copy",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Copy Complement", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold))
                        }
                    }
                }
            }
        }

        item(key = "toast_banner") {
            AnimatedVisibility(visible = toastMessage != null) {
                Surface(
                    color = SoftIndigoAccent,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Check,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = toastMessage ?: "",
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold)
                        )
                    }
                }
            }
        }
    }
}

// SETTINGS SCREEN
@Composable
fun SettingsScreen(
    isForceLowercaseEnabled: Boolean,
    onToggleForceLowercase: (Boolean) -> Unit,
    hexPairsList: List<HexPairItem>,
    onUpdateHexPairs: (List<HexPairItem>) -> Unit,
    prefixesList: List<PrefixItem>,
    onUpdatePrefixes: (List<PrefixItem>) -> Unit,
    strippingRulesList: List<StrippingRuleItem>,
    onUpdateStrippingRules: (List<StrippingRuleItem>) -> Unit,
    isDarkTheme: Boolean
) {
    val haptic = LocalHapticFeedback.current

    var editingHexPair by remember { mutableStateOf<HexPairItem?>(null) }
    var showAddHexPairDialog by remember { mutableStateOf(false) }

    var editingPrefix by remember { mutableStateOf<PrefixItem?>(null) }
    var showAddPrefixDialog by remember { mutableStateOf(false) }

    var editingStrippingRule by remember { mutableStateOf<StrippingRuleItem?>(null) }
    var showAddStrippingRuleDialog by remember { mutableStateOf(false) }

    val cardColor = if (isDarkTheme) DarkCardSurface else Color.White
    val borderColor = if (isDarkTheme) Color(0xFF3B4358) else Color(0xFFCBD5E1)
    val dividerColor = if (isDarkTheme) Color(0xFF3B4358) else Color(0xFFE2E8F0)
    val sectionLabelColor = if (isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF475569)
    val primaryTextColor = if (isDarkTheme) LightTextWhite else Color(0xFF0F172A)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // OUTPUT Section
        item(key = "output_section") {
            Column(modifier = Modifier.padding(bottom = 12.dp)) {
                Text(
                    text = "OUTPUT",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = sectionLabelColor,
                        letterSpacing = 1.3.sp
                    ),
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_text_fields),
                                contentDescription = null,
                                tint = SoftIndigoAccent,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Column {
                                Text(
                                    text = "Force Lowercase",
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryTextColor
                                    )
                                )
                                Text(
                                    text = "Convert all hex output to lowercase",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = if (isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF64748B)
                                    )
                                )
                            }
                        }

                        Switch(
                            checked = isForceLowercaseEnabled,
                            onCheckedChange = {
                                onToggleForceLowercase(it)
                                haptic.performLightClick()
                            },
                            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SoftIndigoAccent)
                        )
                    }
                }
            }
        }

        // HEX COMPLEMENT MAP Header
        item(key = "hex_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "HEX COMPLEMENT MAP",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = sectionLabelColor,
                        letterSpacing = 1.3.sp
                    )
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = { showAddHexPairDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Pair",
                            tint = SoftIndigoAccent
                        )
                    }
                    IconButton(
                        onClick = {
                            onUpdateHexPairs(AppPreferencesRepository.getDefaultHexPairsList())
                            haptic.performLightClick()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset Map",
                            tint = SoftIndigoAccent
                        )
                    }
                }
            }
        }

        itemsIndexed(
            items = hexPairsList,
            key = { _, pair -> "hex_${pair.id}" }
        ) { idx, pair ->
            Surface(
                color = cardColor,
                shape = RoundedCornerShape(
                    topStart = if (idx == 0) 20.dp else 0.dp,
                    topEnd = if (idx == 0) 20.dp else 0.dp,
                    bottomStart = if (idx == hexPairsList.lastIndex) 20.dp else 0.dp,
                    bottomEnd = if (idx == hexPairsList.lastIndex) 20.dp else 0.dp
                ),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${pair.keyChar}  ↔  ${pair.valChar}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = SoftIndigoAccent
                            )
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = pair.isEnabled,
                                onCheckedChange = { checked ->
                                    val updated = hexPairsList.map {
                                        if (it.id == pair.id) it.copy(isEnabled = checked) else it
                                    }
                                    onUpdateHexPairs(updated)
                                    haptic.performLightClick()
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SoftIndigoAccent)
                            )

                            IconButton(onClick = { editingHexPair = pair }) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit",
                                    tint = MutedTextGray,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    onUpdateHexPairs(hexPairsList.filter { it.id != pair.id })
                                    haptic.performLightClick()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = ErrorTagText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    if (idx < hexPairsList.lastIndex) {
                        HorizontalDivider(color = dividerColor)
                    }
                }
            }
        }

        // CHARACTER STRIPPING RULES Header
        item(key = "stripping_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CHARACTER STRIPPING RULES",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = sectionLabelColor,
                        letterSpacing = 1.3.sp
                    )
                )

                IconButton(onClick = { showAddStrippingRuleDialog = true }) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Add Rule",
                        tint = SoftIndigoAccent
                    )
                }
            }
        }

        itemsIndexed(
            items = strippingRulesList,
            key = { _, rule -> "strip_${rule.id}" }
        ) { idx, rule ->
            Surface(
                color = cardColor,
                shape = RoundedCornerShape(
                    topStart = if (idx == 0) 20.dp else 0.dp,
                    topEnd = if (idx == 0) 20.dp else 0.dp,
                    bottomStart = if (idx == strippingRulesList.lastIndex) 20.dp else 0.dp,
                    bottomEnd = if (idx == strippingRulesList.lastIndex) 20.dp else 0.dp
                ),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = rule.pattern,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = primaryTextColor
                            )
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = rule.isEnabled,
                                onCheckedChange = { checked ->
                                    val updated = strippingRulesList.map {
                                        if (it.id == rule.id) it.copy(isEnabled = checked) else it
                                    }
                                    onUpdateStrippingRules(updated)
                                    haptic.performLightClick()
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SoftIndigoAccent)
                            )

                            IconButton(onClick = { editingStrippingRule = rule }) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit",
                                    tint = MutedTextGray,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    onUpdateStrippingRules(strippingRulesList.filter { it.id != rule.id })
                                    haptic.performLightClick()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = ErrorTagText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    if (idx < strippingRulesList.lastIndex) {
                        HorizontalDivider(color = dividerColor)
                    }
                }
            }
        }

        // NETWORK PREFIXES Header
        item(key = "prefixes_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "NETWORK PREFIX PAIRS (SWAPPING)",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = sectionLabelColor,
                        letterSpacing = 1.3.sp
                    )
                )

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = { showAddPrefixDialog = true }) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Pair",
                            tint = SoftIndigoAccent
                        )
                    }
                    IconButton(
                        onClick = {
                            onUpdatePrefixes(AppPreferencesRepository.getDefaultPrefixPairs())
                            haptic.performLightClick()
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reset Pairs",
                            tint = SoftIndigoAccent
                        )
                    }
                }
            }
        }

        itemsIndexed(
            items = prefixesList,
            key = { _, item -> "prefix_${item.id}" }
        ) { idx, item ->
            Surface(
                color = cardColor,
                shape = RoundedCornerShape(
                    topStart = if (idx == 0) 20.dp else 0.dp,
                    topEnd = if (idx == 0) 20.dp else 0.dp,
                    bottomStart = if (idx == prefixesList.lastIndex) 20.dp else 0.dp,
                    bottomEnd = if (idx == prefixesList.lastIndex) 20.dp else 0.dp
                ),
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "${item.inputPrefix}  →  ${if (item.outputPrefix.isNotBlank()) item.outputPrefix else "(none)"}",
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontWeight = FontWeight.ExtraBold,
                                fontFamily = FontFamily.Monospace,
                                color = primaryTextColor
                            )
                        )

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Switch(
                                checked = item.isEnabled,
                                onCheckedChange = { checked ->
                                    val updated = prefixesList.map {
                                        if (it.id == item.id) it.copy(isEnabled = checked) else it
                                    }
                                    onUpdatePrefixes(updated)
                                    haptic.performLightClick()
                                },
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = SoftIndigoAccent)
                            )

                            IconButton(onClick = { editingPrefix = item }) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "Edit",
                                    tint = MutedTextGray,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            IconButton(
                                onClick = {
                                    onUpdatePrefixes(prefixesList.filter { it.id != item.id })
                                    haptic.performLightClick()
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = ErrorTagText,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                    if (idx < prefixesList.lastIndex) {
                        HorizontalDivider(color = dividerColor)
                    }
                }
            }
        }

        // ABOUT Section
        item(key = "about_section") {
            Column(modifier = Modifier.padding(top = 12.dp, bottom = 12.dp)) {
                Text(
                    text = "ABOUT",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = FontWeight.ExtraBold,
                        color = sectionLabelColor,
                        letterSpacing = 1.3.sp
                    ),
                    modifier = Modifier.padding(bottom = 8.dp)
                )

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = cardColor),
                    border = BorderStroke(1.dp, borderColor)
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "xei5h",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    color = primaryTextColor
                                )
                            )
                            Text(
                                text = "Wi-Fi Hex Complement Utility",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF64748B)
                                )
                            )
                        }

                        Spacer(modifier = Modifier.height(12.dp))

                        Text(
                            text = "Default map: 0 ↔ f  1 ↔ e  2 ↔ d  3 ↔ c  4 ↔ b  5 ↔ a  6 ↔ 9  7 ↔ 8",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = sectionLabelColor,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                lineHeight = 18.sp
                            )
                        )

                        Spacer(modifier = Modifier.height(6.dp))

                        Text(
                            text = "Case is preserved unless force lowercase is enabled. All settings are stored locally on device.",
                            style = MaterialTheme.typography.bodySmall.copy(
                                color = sectionLabelColor,
                                fontWeight = FontWeight.Medium,
                                lineHeight = 18.sp
                            )
                        )
                    }
                }
            }
        }
    }

    // Dialogs
    if (showAddHexPairDialog) {
        EditHexPairDialog(
            initialKey = null,
            initialValue = null,
            onDismiss = { showAddHexPairDialog = false },
            onSave = { k, v ->
                val newItem = HexPairItem(keyChar = k, valChar = v, isEnabled = true)
                onUpdateHexPairs(hexPairsList + newItem)
                showAddHexPairDialog = false
            }
        )
    }

    if (editingHexPair != null) {
        EditHexPairDialog(
            initialKey = editingHexPair!!.keyChar,
            initialValue = editingHexPair!!.valChar,
            onDismiss = { editingHexPair = null },
            onSave = { k, v ->
                val updated = hexPairsList.map {
                    if (it.id == editingHexPair!!.id) it.copy(keyChar = k, valChar = v) else it
                }
                onUpdateHexPairs(updated)
                editingHexPair = null
            }
        )
    }

    if (showAddPrefixDialog) {
        EditPrefixPairDialog(
            initialInput = "",
            initialOutput = "",
            onDismiss = { showAddPrefixDialog = false },
            onSave = { inStr, outStr ->
                onUpdatePrefixes(prefixesList + PrefixPairItem(inputPrefix = inStr, outputPrefix = outStr, isEnabled = true))
                showAddPrefixDialog = false
            }
        )
    }

    if (editingPrefix != null) {
        EditPrefixPairDialog(
            initialInput = editingPrefix!!.inputPrefix,
            initialOutput = editingPrefix!!.outputPrefix,
            onDismiss = { editingPrefix = null },
            onSave = { inStr, outStr ->
                val updated = prefixesList.map {
                    if (it.id == editingPrefix!!.id) it.copy(inputPrefix = inStr, outputPrefix = outStr) else it
                }
                onUpdatePrefixes(updated)
                editingPrefix = null
            }
        )
    }

    if (showAddStrippingRuleDialog) {
        EditItemStringDialog(
            title = "Add Stripping Rule",
            initialValue = "",
            placeholder = "e.g., _5g or #",
            onDismiss = { showAddStrippingRuleDialog = false },
            onSave = { str ->
                onUpdateStrippingRules(strippingRulesList + StrippingRuleItem(pattern = str, isEnabled = true))
                showAddStrippingRuleDialog = false
            }
        )
    }

    if (editingStrippingRule != null) {
        EditItemStringDialog(
            title = "Edit Stripping Rule",
            initialValue = editingStrippingRule!!.pattern,
            placeholder = "e.g., _5g or #",
            onDismiss = { editingStrippingRule = null },
            onSave = { str ->
                val updated = strippingRulesList.map {
                    if (it.id == editingStrippingRule!!.id) it.copy(pattern = str) else it
                }
                onUpdateStrippingRules(updated)
                editingStrippingRule = null
            }
        )
    }
}
