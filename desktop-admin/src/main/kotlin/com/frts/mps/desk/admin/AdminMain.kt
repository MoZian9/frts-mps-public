package com.frts.mps.desk.admin

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import com.frts.mps.desk.Api
import com.frts.mps.desk.Store
import com.frts.mps.desk.Update
import com.frts.mps.desk.str
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

// One number for all four apps; the build sets it, this is the fallback.
private const val VERSION_CODE = 37
private const val VERSION_NAME = "1.0.36"

fun main() = application {
    val api = remember { Api() }
    val store = remember { Store("admin") }
    var token by remember { mutableStateOf(store.get("token")) }
    var name by remember { mutableStateOf(store.get("name")) }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun signIn() {
        if (busy) return
        busy = true
        message = ""
        scope.launch {
            val r = runCatching {
                withContext(Dispatchers.IO) {
                    api.rpc(
                        "frts_admin_login",
                        JSONObject().put("p_email", email.trim()).put("p_password", password)
                    )
                }
            }
            busy = false
            r.onSuccess { o ->
                token = o.str("token")
                name = o.str("name")
                store.put("token", token)
                store.put("name", name)
            }.onFailure { message = it.message ?: "something went wrong" }
        }
    }

    fun checkUpdate() {
        message = ""
        scope.launch {
            val r = runCatching { withContext(Dispatchers.IO) { Update.check(api, "admin", VERSION_CODE) } }
            r.onSuccess { rel ->
                message = if (rel == null) "This is the newest version." else
                    "Version " + rel.versionName + " is available: " + rel.url
            }.onFailure { message = it.message ?: "could not check" }
        }
    }

    Window(onCloseRequest = ::exitApplication, title = "FRTS MPS Admin") {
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
                    Text("Admin Panel", style = MaterialTheme.typography.bodyMedium)

                    if (token.isBlank()) {
                        OutlinedTextField(
                            value = email,
                            onValueChange = { email = it },
                            label = { Text("Email") },
                            singleLine = true
                        )
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            visualTransformation = PasswordVisualTransformation()
                        )
                        Button(onClick = { signIn() }, enabled = !busy && email.isNotBlank() && password.isNotBlank()) {
                            Text(if (busy) "Signing in…" else "Sign in")
                        }
                    } else {
                        Text(name.ifBlank { "Studio" }, style = MaterialTheme.typography.titleMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Button(onClick = { checkUpdate() }) { Text("Check for update") }
                            Text("Version " + VERSION_NAME)
                        }
                    }

                    if (message.isNotBlank()) {
                        Text(message, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
    }
}
