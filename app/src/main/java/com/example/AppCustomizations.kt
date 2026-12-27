package com.example

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// ==========================================
// 1. DATA MODELS
// ==========================================

@Immutable
data class PrefixPairItem(
    val id: String = UUID.randomUUID().toString(),
    val inputPrefix: String,
    val outputPrefix: String,
    val isEnabled: Boolean = true
)

typealias PrefixItem = PrefixPairItem

@Immutable
data class StrippingRuleItem(
    val id: String = UUID.randomUUID().toString(),
    val pattern: String,
    val isEnabled: Boolean = true
)

@Immutable
data class HexPairItem(
    val id: String = UUID.randomUUID().toString(),
    val keyChar: Char,
    val valChar: Char,
    val isEnabled: Boolean = true
)

@Immutable
data class AppPreferencesSnapshot(
    val forceLowercaseEnabled: Boolean = true,
    val hexPairs: List<HexPairItem> = AppPreferencesRepository.getDefaultHexPairsList(),
    val prefixes: List<PrefixPairItem> = AppPreferencesRepository.getDefaultPrefixPairs(),
    val strippingRules: List<StrippingRuleItem> = AppPreferencesRepository.getDefaultStrippingRules()
)

// ==========================================
// 2. PREFERENCES REPOSITORY (LOCAL PERSISTENCE)
// ==========================================

object AppPreferencesRepository {
    private const val PREFS_NAME = "xei5h_prefs_v3"
    private const val KEY_FORCE_LOWERCASE = "force_lowercase_enabled"
    private const val KEY_HEX_PAIRS = "hex_pairs_json_v2"
    private const val KEY_PREFIX_PAIRS = "prefix_pairs_json_v2"
    private const val KEY_LEGACY_PREFIXES = "prefixes_json"
    private const val KEY_STRIPPING_RULES = "stripping_rules_json"

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun getPrefs(context: Context): SharedPreferences {
        return cachedPrefs ?: synchronized(this) {
            cachedPrefs ?: context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .also { cachedPrefs = it }
        }
    }

    private val defaultHexPairs: List<HexPairItem> = listOf(
        HexPairItem(id = "def_hex_0", keyChar = '0', valChar = 'f', isEnabled = true),
        HexPairItem(id = "def_hex_1", keyChar = '1', valChar = 'e', isEnabled = true),
        HexPairItem(id = "def_hex_2", keyChar = '2', valChar = 'd', isEnabled = true),
        HexPairItem(id = "def_hex_3", keyChar = '3', valChar = 'c', isEnabled = true),
        HexPairItem(id = "def_hex_4", keyChar = '4', valChar = 'b', isEnabled = true),
        HexPairItem(id = "def_hex_5", keyChar = '5', valChar = 'a', isEnabled = true),
        HexPairItem(id = "def_hex_6", keyChar = '6', valChar = '9', isEnabled = true),
        HexPairItem(id = "def_hex_7", keyChar = '7', valChar = '8', isEnabled = true)
    )

    private val defaultPrefixPairs: List<PrefixPairItem> = listOf(
        PrefixPairItem(id = "def_prefix_0", inputPrefix = "fh_", outputPrefix = "wlan", isEnabled = true),
        PrefixPairItem(id = "def_prefix_1", inputPrefix = "WLAN_", outputPrefix = "fh_", isEnabled = true),
        PrefixPairItem(id = "def_prefix_2", inputPrefix = "wifi_", outputPrefix = "wlan_", isEnabled = true)
    )

    private val defaultStrippingRules: List<StrippingRuleItem> = listOf(
        StrippingRuleItem(id = "def_strip_0", pattern = "#", isEnabled = true),
        StrippingRuleItem(id = "def_strip_1", pattern = "_5g", isEnabled = true),
        StrippingRuleItem(id = "def_strip_2", pattern = "5G", isEnabled = true),
        StrippingRuleItem(id = "def_strip_3", pattern = "_2g", isEnabled = true),
        StrippingRuleItem(id = "def_strip_4", pattern = "_EXT", isEnabled = true)
    )

    // Default Hex Complement Map (0<->f | 1<->e | 2<->d | 3<->c | 4<->b | 5<->a | 6<->9 | 7<->8)
    fun getDefaultHexMap(): Map<Char, Char> {
        return mapOf(
            '0' to 'f', '1' to 'e', '2' to 'd', '3' to 'c',
            '4' to 'b', '5' to 'a', '6' to '9', '7' to '8',
            '8' to '7', '9' to '6', 'a' to '5', 'b' to '4',
            'c' to '3', 'd' to '2', 'e' to '1', 'f' to '0'
        )
    }

    fun getDefaultHexPairsList(): List<HexPairItem> = defaultHexPairs

    // Default Network Prefix Pairs (fh_ ↔ wlan, WLAN_ ↔ fh_, wifi_ ↔ wlan_)
    fun getDefaultPrefixPairs(): List<PrefixPairItem> = defaultPrefixPairs

    fun getDefaultPrefixes(): List<PrefixPairItem> = defaultPrefixPairs

    // Default Stripping Rules (#, _5g, etc.)
    fun getDefaultStrippingRules(): List<StrippingRuleItem> = defaultStrippingRules

    // Load all preferences off the Main Thread to keep cold start fast.
    suspend fun loadAll(context: Context): AppPreferencesSnapshot = withContext(Dispatchers.IO) {
        val prefs = getPrefs(context)
        AppPreferencesSnapshot(
            forceLowercaseEnabled = prefs.getBoolean(KEY_FORCE_LOWERCASE, true),
            hexPairs = parseHexPairsJson(prefs.getString(KEY_HEX_PAIRS, null)),
            prefixes = loadPrefixesFromPrefs(prefs),
            strippingRules = parseStrippingRulesJson(prefs.getString(KEY_STRIPPING_RULES, null))
        )
    }

    // Force Lowercase Flag
    fun isForceLowercaseEnabled(context: Context): Boolean {
        return getPrefs(context).getBoolean(KEY_FORCE_LOWERCASE, true)
    }

    fun saveForceLowercaseEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_FORCE_LOWERCASE, enabled).apply()
    }

    // Hex Pairs Persistence
    fun getHexPairsList(context: Context): List<HexPairItem> {
        return parseHexPairsJson(getPrefs(context).getString(KEY_HEX_PAIRS, null))
    }

    private fun parseHexPairsJson(jsonString: String?): List<HexPairItem> {
        if (jsonString == null) return defaultHexPairs
        return try {
            val array = JSONArray(jsonString)
            val list = ArrayList<HexPairItem>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val kStr = obj.getString("keyChar")
                val vStr = obj.getString("valChar")
                if (kStr.isNotEmpty() && vStr.isNotEmpty()) {
                    list.add(
                        HexPairItem(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            keyChar = kStr[0],
                            valChar = vStr[0],
                            isEnabled = obj.optBoolean("isEnabled", true)
                        )
                    )
                }
            }
            if (list.isEmpty()) defaultHexPairs else list
        } catch (_: Exception) {
            defaultHexPairs
        }
    }

    fun saveHexPairsList(context: Context, list: List<HexPairItem>) {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("keyChar", item.keyChar.toString())
            obj.put("valChar", item.valChar.toString())
            obj.put("isEnabled", item.isEnabled)
            array.put(obj)
        }
        getPrefs(context).edit().putString(KEY_HEX_PAIRS, array.toString()).apply()
    }

    // Derive active Map from Pairs List without intermediate filtered list allocation
    fun getHexMapFromPairs(pairs: List<HexPairItem>): Map<Char, Char> {
        val map = HashMap<Char, Char>(pairs.size * 2)
        for (pair in pairs) {
            if (!pair.isEnabled) continue
            val k = pair.keyChar.lowercaseChar()
            val v = pair.valChar.lowercaseChar()
            map[k] = v
            map[v] = k
        }
        return map
    }

    // Legacy Hex Map backward compatibility
    fun getHexMap(context: Context): Map<Char, Char> {
        return getHexMapFromPairs(getHexPairsList(context))
    }

    // Prefixes Persistence
    fun getPrefixes(context: Context): List<PrefixPairItem> {
        return loadPrefixesFromPrefs(getPrefs(context))
    }

    private fun loadPrefixesFromPrefs(prefs: SharedPreferences): List<PrefixPairItem> {
        val jsonString = prefs.getString(KEY_PREFIX_PAIRS, null)
        if (jsonString != null) {
            return parsePrefixPairsJson(jsonString, useLegacyOutputFallback = false)
        }
        val legacyJson = prefs.getString(KEY_LEGACY_PREFIXES, null)
        if (legacyJson != null) {
            return parsePrefixPairsJson(legacyJson, useLegacyOutputFallback = true)
        }
        return defaultPrefixPairs
    }

    private fun parsePrefixPairsJson(
        jsonString: String,
        useLegacyOutputFallback: Boolean
    ): List<PrefixPairItem> {
        return try {
            val array = JSONArray(jsonString)
            val list = ArrayList<PrefixPairItem>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                val inP = obj.optString("inputPrefix", obj.optString("prefix", ""))
                val fallbackOut = if (useLegacyOutputFallback) getDefaultOutputForInput(inP) else ""
                val outP = obj.optString("outputPrefix", fallbackOut)
                if (inP.isNotEmpty()) {
                    list.add(
                        PrefixPairItem(
                            id = obj.optString("id", UUID.randomUUID().toString()),
                            inputPrefix = inP,
                            outputPrefix = outP,
                            isEnabled = obj.optBoolean("isEnabled", true)
                        )
                    )
                }
            }
            if (list.isEmpty()) defaultPrefixPairs else list
        } catch (_: Exception) {
            defaultPrefixPairs
        }
    }

    private fun getDefaultOutputForInput(inP: String): String {
        return when {
            inP.equals("fh_", ignoreCase = true) -> "wlan"
            inP.equals("WLAN_", ignoreCase = true) -> "fh_"
            inP.equals("wifi_", ignoreCase = true) -> "wlan_"
            else -> inP
        }
    }

    fun savePrefixes(context: Context, list: List<PrefixPairItem>) {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("inputPrefix", item.inputPrefix)
            obj.put("outputPrefix", item.outputPrefix)
            obj.put("isEnabled", item.isEnabled)
            array.put(obj)
        }
        getPrefs(context).edit().putString(KEY_PREFIX_PAIRS, array.toString()).apply()
    }

    // Stripping Rules Persistence
    fun getStrippingRules(context: Context): List<StrippingRuleItem> {
        return parseStrippingRulesJson(getPrefs(context).getString(KEY_STRIPPING_RULES, null))
    }

    private fun parseStrippingRulesJson(jsonString: String?): List<StrippingRuleItem> {
        if (jsonString == null) return defaultStrippingRules
        return try {
            val array = JSONArray(jsonString)
            val list = ArrayList<StrippingRuleItem>(array.length())
            for (i in 0 until array.length()) {
                val obj = array.getJSONObject(i)
                list.add(
                    StrippingRuleItem(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        pattern = obj.getString("pattern"),
                        isEnabled = obj.optBoolean("isEnabled", true)
                    )
                )
            }
            if (list.isEmpty()) defaultStrippingRules else list
        } catch (_: Exception) {
            defaultStrippingRules
        }
    }

    fun saveStrippingRules(context: Context, list: List<StrippingRuleItem>) {
        val array = JSONArray()
        for (item in list) {
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("pattern", item.pattern)
            obj.put("isEnabled", item.isEnabled)
            array.put(obj)
        }
        getPrefs(context).edit().putString(KEY_STRIPPING_RULES, array.toString()).apply()
    }
}

// ==========================================
// 3. EDIT / ADD DIALOG COMPOSABLES
// ==========================================

@Composable
fun EditHexPairDialog(
    initialKey: Char?,
    initialValue: Char?,
    onDismiss: () -> Unit,
    onSave: (Char, Char) -> Unit
) {
    var keyText by remember { mutableStateOf(initialKey?.toString() ?: "") }
    var valText by remember { mutableStateOf(initialValue?.toString() ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (initialKey != null) "Edit Hex Pair" else "Add Hex Pair",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = keyText,
                        onValueChange = { if (it.length <= 1) keyText = it },
                        label = { Text("Hex 1") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                    Text("↔", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    OutlinedTextField(
                        value = valText,
                        onValueChange = { if (it.length <= 1) valText = it },
                        label = { Text("Hex 2") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        )
                    )
                }
                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val k = keyText.trim().firstOrNull()
                    val v = valText.trim().firstOrNull()
                    if (k != null && v != null) {
                        onSave(k, v)
                    } else {
                        errorMsg = "Please enter valid single characters."
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SoftIndigoAccent)
            ) {
                Text("Save", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(color = MutedTextGray))
            }
        }
    )
}

@Composable
fun EditItemStringDialog(
    title: String,
    initialValue: String,
    placeholder: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var textValue by remember { mutableStateOf(initialValue) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        text = {
            OutlinedTextField(
                value = textValue,
                onValueChange = { textValue = it },
                placeholder = { Text(placeholder) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                )
            )
        },
        confirmButton = {
            Button(
                onClick = {
                    val clean = textValue.trim()
                    if (clean.isNotEmpty()) {
                        onSave(clean)
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SoftIndigoAccent)
            ) {
                Text("Save", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(color = MutedTextGray))
            }
        }
    )
}

@Composable
fun EditPrefixPairDialog(
    initialInput: String?,
    initialOutput: String?,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit
) {
    var inputText by remember { mutableStateOf(initialInput ?: "") }
    var outputText by remember { mutableStateOf(initialOutput ?: "") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp),
        title = {
            Text(
                text = if (initialInput != null) "Edit Prefix Pair" else "Add Prefix Pair",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Input Prefix") },
                    placeholder = { Text("e.g. fh_") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                )
                OutlinedTextField(
                    value = outputText,
                    onValueChange = { outputText = it },
                    label = { Text("Target Output Prefix") },
                    placeholder = { Text("e.g. wlan") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                )
                if (errorMsg != null) {
                    Text(
                        text = errorMsg!!,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanIn = inputText.trim()
                    val cleanOut = outputText.trim()
                    if (cleanIn.isNotEmpty()) {
                        onSave(cleanIn, cleanOut)
                    } else {
                        errorMsg = "Please enter an input prefix."
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = SoftIndigoAccent)
            ) {
                Text("Save", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", style = MaterialTheme.typography.labelLarge.copy(color = MutedTextGray))
            }
        }
    )
}
