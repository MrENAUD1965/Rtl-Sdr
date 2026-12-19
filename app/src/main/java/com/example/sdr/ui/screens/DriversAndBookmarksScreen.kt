package com.example.sdr.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PrivacyTip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.sdr.model.FrequencyBookmark
import com.example.sdr.model.SdrConnectionState
import com.example.sdr.ui.SdrUiState
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldContainer
import com.example.ui.theme.EmeraldLive
import java.util.Locale

@Composable
fun DriversAndBookmarksScreen(
    uiState: SdrUiState,
    onRefreshUsb: () -> Unit,
    onConnectUsb: (String) -> Unit,
    onConnectTcp: (String, Int) -> Unit,
    onDisconnect: () -> Unit,
    onTuneBookmark: (FrequencyBookmark) -> Unit,
    onDeleteBookmark: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val scroll = rememberScrollState()
    var tcpHost by remember(uiState.settings.tcpHost) { mutableStateOf(uiState.settings.tcpHost) }
    var tcpPortText by remember(uiState.settings.tcpPort) { mutableStateOf(uiState.settings.tcpPort.toString()) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    val conn = uiState.connectionState

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Active Source / Connecting / Error Status
        when (conn) {
            is SdrConnectionState.Connected -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Active Source", style = MaterialTheme.typography.labelMedium, color = CyanElectric)
                            Text(conn.deviceLabel, style = MaterialTheme.typography.titleMedium)
                            Text(conn.tunerType.displayName, style = MaterialTheme.typography.bodySmall)
                        }
                        OutlinedButton(
                            onClick = onDisconnect,
                            modifier = Modifier.testTag("disconnect_source_button")
                        ) {
                            Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Disconnect")
                        }
                    }
                }
            }
            is SdrConnectionState.Connecting -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, CyanElectric.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Text(conn.detail, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            is SdrConnectionState.Error -> {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.WarningAmber,
                            contentDescription = "Connection error",
                            tint = MaterialTheme.colorScheme.error
                        )
                        Text(
                            text = conn.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            SdrConnectionState.Disconnected -> Unit
        }

        // USB OTG RTL2832U Hardware Driver Panel
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.Usb, contentDescription = null, tint = CyanElectric)
                        Text("USB OTG RTL2832U Driver", style = MaterialTheme.typography.titleMedium)
                    }
                    IconButton(
                        onClick = onRefreshUsb,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("refresh_usb_button")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Scan USB devices")
                    }
                }

                if (uiState.usbDevices.isEmpty()) {
                    Text(
                        text = "No USB OTG devices detected. Attach an RTL-SDR dongle (0x0BDA:0x2838 / 0x2832) using a USB-C OTG adapter.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.usbDevices.forEach { dev ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(dev.productLabel, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "${dev.vidPidHex} • ${dev.manufacturerLabel}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    if (dev.isKnownRtlSdr) {
                                        Surface(
                                            color = EmeraldContainer,
                                            shape = RoundedCornerShape(4.dp),
                                            modifier = Modifier.padding(top = 4.dp)
                                        ) {
                                            Text(
                                                text = "RTL2832U COMPATIBLE",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = EmeraldLive,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                                Button(
                                    onClick = { onConnectUsb(dev.deviceName) },
                                    modifier = Modifier.minimumInteractiveComponentSize()
                                ) {
                                    Text(if (dev.hasPermission) "Connect" else "Permit")
                                }
                            }
                        }
                    }
                }
            }
        }

        // RTL-TCP Network Client
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Router, contentDescription = null, tint = CyanElectric)
                    Text("RTL-TCP Network Bridge", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "Connect directly to rtl_tcp running on a Windows PC (rtl_tcp.exe -a 0.0.0.0 -p 1234), Raspberry Pi, or an on-device Android RTL2832U driver (127.0.0.1).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "127.0.0.1" to "Localhost (127.0.0.1)",
                        "10.0.2.2" to "Emulator Host (10.0.2.2)",
                        "192.168.1.100" to "LAN (192.168.1.100)"
                    ).forEach { (presetIp, label) ->
                        FilterChip(
                            selected = tcpHost.trim() == presetIp,
                            onClick = { tcpHost = presetIp },
                            label = { Text(label) },
                            modifier = Modifier.testTag("tcp_preset_${presetIp.replace('.', '_')}")
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = tcpHost,
                        onValueChange = { tcpHost = it },
                        label = { Text("Host IP or host:port") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(2f)
                            .testTag("tcp_host_input")
                    )
                    OutlinedTextField(
                        value = tcpPortText,
                        onValueChange = { tcpPortText = it },
                        label = { Text("Port") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("tcp_port_input")
                    )
                }
                FilledTonalButton(
                    onClick = {
                        val port = tcpPortText.toIntOrNull() ?: 1234
                        onConnectTcp(tcpHost, port)
                    },
                    enabled = tcpHost.isNotBlank(),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("connect_tcp_button")
                ) {
                    Text("Connect RTL-TCP Stream")
                }
            }
        }

        // Saved Frequency Bookmarks
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Bookmarks, contentDescription = null, tint = CyanElectric)
                    Text("Frequency Bookmarks", style = MaterialTheme.typography.titleMedium)
                }

                if (uiState.bookmarks.isEmpty()) {
                    Text(
                        text = "No saved bookmarks yet. Tap the bookmark icon in the Analyzer header to save a peak or marker.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    uiState.bookmarks.forEach { bm ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(bm.label, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = String.format(Locale.US, "%.4f MHz • %.1f dBFS", bm.freqHz / 1_000_000.0, bm.peakDbFs),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = CyanElectric
                                    )
                                }
                                Row {
                                    FilledTonalButton(
                                        onClick = { onTuneBookmark(bm) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Text("Tune")
                                    }
                                    IconButton(
                                        onClick = { onDeleteBookmark(bm.id) },
                                        modifier = Modifier.minimumInteractiveComponentSize()
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete bookmark"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Driver Architecture Reference
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = CyanElectric)
                    Text("Driver & Protocol Architecture", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "• Android USB Host Driver: Direct UsbDeviceConnection control & bulk transfers for RTL2832U + R820T/R820T2/R828D (including Nooelec NESDR SMArt v5: 100 kHz–1750 MHz, 28.8 MHz / 0.5 PPM TCXO, 3.57 MHz IF, Q-branch HF direct sampling, and optional Bias-T GPIO0).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "• Windows Companion Bridge: Run rtl_tcp.exe (WinUSB / Zadig) on Windows and connect via RTL-TCP above for seamless desktop-to-Android I/Q streaming.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        // Privacy Policy Reference
        Card(
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.PrivacyTip, contentDescription = null, tint = CyanElectric)
                    Text("Privacy Policy & Data Handling", style = MaterialTheme.typography.titleMedium)
                }
                Text(
                    text = "SpectraSDR stores settings, bookmarks, and scan results locally on your device and does not collect, track, or share personal user data.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedButton(
                    onClick = { showPrivacyDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("view_privacy_policy_button")
                ) {
                    Text("View Privacy Policy")
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("SpectraSDR Privacy Policy") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Package: com.aistudio.spectrasdr.rtlv5k • Effective Dec 16, 2026",
                        style = MaterialTheme.typography.labelSmall,
                        color = CyanElectric
                    )
                    Text(
                        text = "• No Data Collection: SpectraSDR collects no personal data, account credentials, location, contacts, analytics, or microphone recordings.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Local Storage Only: Radio tuning preferences, bookmarks, and saved scan signals stay strictly on your device via Jetpack DataStore.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Hardware & Network: USB OTG and TCP sockets connect only to RTL-SDR hardware or user-entered rtl_tcp hosts.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "• Contact: renaudm2017@gmail.com",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            },
            confirmButton = {
                Button(onClick = { showPrivacyDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}
