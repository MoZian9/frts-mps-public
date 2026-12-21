package com.frts.mps.desk.client

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.frts.mps.desk.Api
import com.frts.mps.desk.Store
import com.frts.mps.desk.Update
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val VERSION_CODE = 37
private const val VERSION_NAME = "1.0.36"

fun main() = application {
    val api = remember { Api() }
    val store = remember { Store("client") }
    var deviceKey by remember { mutableStateOf(store.get("deviceKey")) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    Window(onCloseRequest = ::exitApplication, title = "FRTS Media Production") {
        MaterialTheme {
            Surface(Modifier.fillMaxSize()) {
                Column(
                    Modifier.fillMaxSize().padding(28.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        "FRTS Media Production",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text("Services", style = MaterialTheme.typography.bodyMedium)

                    Text(
                        "The phone app is still the client for now. This window is the desktop " +
                            "foundation: it talks to the same backend and checks its own updates.",
                        style = MaterialTheme.typography.bodySmall
                    )

                    OutlinedTextField(
                        value = deviceKey,
                        onValueChange = { deviceKey = it.trim(); store.put("deviceKey", deviceKey) },
                        label = { Text("Device key") },
                        singleLine = true
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            message = ""
                            scope.launch {
                                val r = runCatching {
                                    withContext(Dispatchers.IO) { Update.check(api, "client", VERSION_CODE) }
                                }
                                r.onSuccess { rel ->
                                    message = if (rel == null) "This is the newest version." else
                                        "Version " + rel.versionName + " is available: " + rel.url
                                }.onFailure { message = it.message ?: "could not check" }
                            }
                        }) { Text("Check for update") }
                        Text("Version " + VERSION_NAME)
                    }

                    if (message.isNotBlank()) {
                        Text(message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
