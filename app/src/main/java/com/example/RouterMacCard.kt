package com.example

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Router MAC mode: turns the FiberHome HG6145F1 MAC address into the admin password.
 *
 * Buttons follow the reference app: Fetch reads the router MAC from the phone, Generate
 * computes the password, Copy copies it, Router opens the router page.
 */
@Composable
fun MacAdminPasswordCard(
    isDarkTheme: Boolean,
    onRequestPermissions: () -> Unit,
    onToast: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var macInput by rememberSaveable { mutableStateOf("") }
    var adminPassword by remember { mutableStateOf<String?>(null) }
    var statusText by remember { mutableStateOf<String?>(null) }
    var isFetching by remember { mutableStateOf(false) }

    val labelColor = if (isDarkTheme) Color(0xFFCBD5E1) else Color(0xFF475569)
    val fieldBorder = if (isDarkTheme) Color(0xFF3B4358) else Color(0xFFCBD5E1)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (isDarkTheme) DarkCardSurface else Color.White),
        border = BorderStroke(1.dp, fieldBorder)
    ) {
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "ROUTER MAC",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = labelColor,
                    letterSpacing = 1.3.sp
                )
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "FiberHome HG6145F1. Enter the MAC address from the label on the router, or tap Fetch.",
                style = MaterialTheme.typography.labelSmall.copy(
                    color = MutedTextGray,
                    fontWeight = FontWeight.Medium,
                    lineHeight = 16.sp
                )
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = macInput,
                onValueChange = {
                    macInput = it
                    adminPassword = null
                    statusText = null
                },
                placeholder = { Text("AA:BB:CC:DD:EE:FF", color = MutedTextGray) },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Ascii,
                    imeAction = ImeAction.Done
                ),
                keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = SoftIndigoAccent,
                    unfocusedBorderColor = fieldBorder
                )
            )

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (!hasWifiPermissions(context)) {
                            statusText = "Wi-Fi permission needed for Fetch"
                            onRequestPermissions()
                        } else {
                            keyboardController?.hide()
                            isFetching = true
                            scope.launch {
                                val fetched = withContext(Dispatchers.IO) { RouterMacFetcher.fetchRouterMac(context) }
                                val ssid = withContext(Dispatchers.IO) { getConnectedWifiSsid(context) }
                                isFetching = false
                                if (fetched == null) {
                                    statusText = "Fetch failed: could not read the router MAC"
                                } else {
                                    val adjusted = if (ssid != null) {
                                        Hg6145f1AdminPassword.adjustForSsid(fetched, ssid)
                                    } else {
                                        null
                                    }
                                    macInput = adjusted ?: Hg6145f1AdminPassword.formatMac(fetched) ?: fetched
                                    adminPassword = null
                                    statusText = if (adjusted != null) "MAC fetched and adjusted" else "MAC fetched"
                                    triggerVibration(context)
                                }
                            }
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SoftIndigoAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    if (isFetching) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            color = SoftIndigoAccent,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Fetch",
                            tint = SoftIndigoAccent,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Fetch",
                        color = SoftIndigoAccent,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold)
                    )
                }

                Button(
                    onClick = {
                        keyboardController?.hide()
                        val password = Hg6145f1AdminPassword.generate(macInput)
                        adminPassword = password
                        statusText = if (password == null) {
                            "Invalid MAC (Format: AA:BB:CC:DD:EE:FF)"
                        } else {
                            null
                        }
                        triggerVibration(context)
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftIndigoAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Text(
                        "Generate",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold)
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "ADMIN PASSWORD",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    color = labelColor,
                    letterSpacing = 1.3.sp
                )
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = adminPassword ?: "-",
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    fontFamily = FontFamily.Monospace,
                    color = SoftIndigoAccent,
                    letterSpacing = 1.8.sp
                ),
                softWrap = true
            )

            if (statusText != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = statusText ?: "",
                    style = MaterialTheme.typography.labelSmall.copy(
                        color = MutedTextGray,
                        fontWeight = FontWeight.Medium,
                        lineHeight = 16.sp
                    )
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        val password = adminPassword
                        if (password != null) {
                            copyToClipboard(context, password) {
                                onToast("Admin password copied")
                                triggerVibration(context)
                            }
                        }
                    },
                    enabled = adminPassword != null,
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = SoftIndigoAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ContentCopy,
                        contentDescription = "Copy",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Copy",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold)
                    )
                }

                OutlinedButton(
                    onClick = {
                        try {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("http://192.168.1.1"))
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            onToast("No browser found")
                        }
                    },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, SoftIndigoAccent),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Language,
                        contentDescription = "Router",
                        tint = SoftIndigoAccent,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "Router",
                        color = SoftIndigoAccent,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold)
                    )
                }
            }
        }
    }
}
