package com.oficina.patinetetool

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oficina.patinetetool.data.ScooterProtocols
import com.oficina.patinetetool.ui.ExplorerScreen

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: ScooterViewModel

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { /* resultado tratado pela UI ao tentar escanear de novo */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        viewModel = ScooterViewModel(applicationContext)

        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        permissionLauncher.launch(perms)

        setContent {
            MaterialTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppScreen(viewModel)
                }
            }
        }
    }
}

@Composable
fun AppScreen(vm: ScooterViewModel) {
    var mode by remember { mutableStateOf("controle") } // "controle" ou "explorador"

    Column(modifier = Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (mode == "controle") 0 else 1) {
            Tab(selected = mode == "controle", onClick = { mode = "controle" }, text = { Text("Controle") })
            Tab(selected = mode == "explorador", onClick = { mode = "explorador" },
                text = { Text("Explorador BLE (marca nova)") })
        }
        if (mode == "controle") ControlScreen(vm) else ExplorerScreen(vm)
    }
}

@Composable
fun ControlScreen(vm: ScooterViewModel) {
    val state by vm.ble.connectionState
    var expanded by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Oficina Patinete Tool", style = MaterialTheme.typography.headlineSmall)
        Text("Status: $state", style = MaterialTheme.typography.bodyMedium)
        val profile = vm.selectedProfile.value
        if (!profile.commandsVerified) {
            Card(Modifier.fillMaxWidth().padding(top = 8.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text("PROTOCOLO NÃO VALIDADO — leitura e exploração disponíveis. Comandos de velocidade, corrente e bloqueio permanecem desativados para evitar danos ou comportamento perigoso.", Modifier.padding(12.dp), color = MaterialTheme.colorScheme.onErrorContainer)
            }
        }
        Spacer(Modifier.height(12.dp))

        // Seletor de modelo/marca (inclui perfis salvos pela oficina)
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text("Modelo: ${vm.selectedProfile.value.displayName}")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                vm.profiles.forEach { profile ->
                    DropdownMenuItem(
                        text = { Text(profile.displayName) },
                        onClick = {
                            vm.selectProfile(profile)
                            expanded = false
                        }
                    )
                }
            }
        }
        Text(
            "Não achou a marca/modelo? Vá na aba \"Explorador BLE\" para descobrir o protocolo e salvar um perfil novo.",
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(Modifier.height(12.dp))
        Row {
            Button(onClick = { vm.ble.startScan() }) { Text("Procurar patinetes") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { vm.ble.stopScan() }) { Text("Parar busca") }
        }

        Spacer(Modifier.height(8.dp))
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(vm.ble.discovered) { dev ->
                ListItem(
                    headlineContent = { Text(dev.name) },
                    supportingContent = { Text(dev.address) },
                    modifier = Modifier.clickable {
                        vm.ble.stopScan()
                        vm.ble.connect(dev.device, vm.selectedProfile.value)
                    }
                )
            }
        }

        Divider(modifier = Modifier.padding(vertical = 12.dp))

        Text("Velocidade máxima: ${vm.speedKmh.value} km/h")
        Slider(
            value = vm.speedKmh.value.toFloat(),
            onValueChange = { vm.speedKmh.value = it.toInt() },
            valueRange = 0f..vm.selectedProfile.value.maxSpeedKmhHardware.toFloat(),
            enabled = vm.selectedProfile.value.commandsVerified
        )
        Button(onClick = { vm.applySpeed(vm.speedKmh.value) }, enabled = vm.selectedProfile.value.commandsVerified && state == "Conectado") { Text("Aplicar velocidade") }

        Text("Limite de corrente: ${"%.1f".format(vm.currentAmps.value)} A")
        Slider(
            value = vm.currentAmps.value.toFloat(),
            onValueChange = { vm.currentAmps.value = it.toDouble() },
            valueRange = 0.1f..100f,
            enabled = vm.selectedProfile.value.commandsVerified
        )
        Text(
            "Acima de ~25 A, use um perfil customizado com template de 16 bits " +
                "({A10_16LE}/{A10_16BE}) — o template de 1 byte satura em 25,5 A.",
            style = MaterialTheme.typography.bodySmall
        )
        Button(onClick = { vm.applyCurrentLimit(vm.currentAmps.value) }, enabled = vm.selectedProfile.value.commandsVerified && state == "Conectado") { Text("Aplicar amperagem") }

        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Travar roda")
            Spacer(Modifier.width(8.dp))
            Switch(
                checked = vm.wheelLocked.value,
                onCheckedChange = { vm.toggleWheelLock(it) },
                enabled = vm.selectedProfile.value.commandsVerified && state == "Conectado"
            )
        }

        Spacer(Modifier.height(8.dp))
        Button(onClick = { vm.requestStatus() }, enabled = vm.selectedProfile.value.commandsVerified && state == "Conectado") { Text("Consultar status") }

        vm.ble.lastStatusBytes.value?.let {
            Text("Último pacote recebido: ${it.joinToString(" ") { b -> "%02X".format(b) }}")
        }
    }
}
