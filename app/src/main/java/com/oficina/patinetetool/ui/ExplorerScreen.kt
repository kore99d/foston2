package com.oficina.patinetetool.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.oficina.patinetetool.ScooterViewModel
import com.oficina.patinetetool.ble.DiscoveredChar
import com.oficina.patinetetool.data.CustomProfileData
import com.oficina.patinetetool.data.parseHex

/**
 * Tela "universal": conecta em QUALQUER display/controladora, mostra todos
 * os serviços e características que o dispositivo expõe, deixa enviar hex
 * manual e ver as respostas. É aqui que você descobre o protocolo de uma
 * marca nova (Foston, moto elétrica, o que for) sem precisar de Wireshark.
 */
@Composable
fun ExplorerScreen(vm: ScooterViewModel) {
    var hexToSend by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<DiscoveredChar?>(null) }
    var showSaveDialog by remember { mutableStateOf(false) }
    val state by vm.ble.connectionState

    Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
        Text("Explorador BLE (qualquer marca)", style = MaterialTheme.typography.titleMedium)
        Text("Status: $state", style = MaterialTheme.typography.bodySmall)

        Row(modifier = Modifier.padding(vertical = 8.dp)) {
            Button(onClick = { vm.ble.startScan() }) { Text("Procurar dispositivos") }
            Spacer(Modifier.width(8.dp))
            Button(onClick = { vm.ble.stopScan() }) { Text("Parar") }
        }

        Text("Dispositivos encontrados:", style = MaterialTheme.typography.labelLarge)
        LazyColumn(modifier = Modifier.heightIn(max = 140.dp)) {
            items(vm.ble.discovered) { dev ->
                ListItem(
                    headlineContent = { Text(dev.name) },
                    supportingContent = { Text(dev.address) },
                    modifier = Modifier.clickable {
                        vm.ble.stopScan()
                        vm.ble.connectForExploration(dev.device)
                    }
                )
            }
        }

        Divider(Modifier.padding(vertical = 8.dp))
        Text(
            "Serviços e características (toque para selecionar e enviar/ler):",
            style = MaterialTheme.typography.labelLarge
        )
        LazyColumn(modifier = Modifier.heightIn(max = 160.dp)) {
            items(vm.ble.exploredChars) { ch ->
                val tags = buildString {
                    if (ch.canRead) append("LEITURA ")
                    if (ch.canWrite) append("ESCRITA ")
                    if (ch.canNotify) append("NOTIFICAÇÃO ")
                    if (ch.canIndicate) append("INDICAÇÃO ")
                    if (ch.canWriteNoResponse) append("ESCRITA SEM RESPOSTA ")
                }
                ListItem(
                    headlineContent = { Text(ch.charUuid.toString()) },
                    supportingContent = { Text("Serviço: ${ch.serviceUuid} | $tags") },
                    modifier = Modifier.clickable { selected = ch }
                )
            }
        }

        selected?.let { ch ->
            Spacer(Modifier.height(8.dp))
            Text("Selecionado: ${ch.charUuid}")
            Row {
                OutlinedTextField(
                    value = hexToSend,
                    onValueChange = { hexToSend = it },
                    label = { Text("Bytes em hex, ex: 55 AA 02 01 19") },
                    modifier = Modifier.weight(1f)
                )
            }
            Row(modifier = Modifier.padding(top = 4.dp)) {
                Button(
                    enabled = ch.canWrite,
                    onClick = {
                        runCatching { parseHex(hexToSend) }.getOrNull()?.let {
                            vm.ble.sendRawTo(ch.serviceUuid, ch.charUuid, it)
                        }
                    }
                ) { Text("Enviar") }
                Spacer(Modifier.width(8.dp))
                Button(enabled = ch.canRead, onClick = { vm.ble.readFrom(ch.serviceUuid, ch.charUuid) }) {
                    Text("Ler")
                }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { showSaveDialog = true }) { Text("Salvar como perfil") }
            }
        }

        Divider(Modifier.padding(vertical = 8.dp))
        Text("Log (mais recente primeiro):", style = MaterialTheme.typography.labelLarge)
        LazyColumn(modifier = Modifier.weight(1f)) {
            items(vm.ble.rawLog) { entry ->
                Text("${entry.direction}: ${entry.text}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }

    if (showSaveDialog && selected != null) {
        SaveProfileDialog(
            char = selected!!,
            onDismiss = { showSaveDialog = false },
            onSave = { data ->
                vm.saveCustomProfile(data)
                showSaveDialog = false
            }
        )
    }
}

@Composable
private fun SaveProfileDialog(
    char: DiscoveredChar,
    onDismiss: () -> Unit,
    onSave: (CustomProfileData) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var notifyUuid by remember { mutableStateOf(char.charUuid.toString()) }
    var maxSpeed by remember { mutableStateOf("25") }
    var speedTemplate by remember { mutableStateOf("") }
    var lockOn by remember { mutableStateOf("") }
    var lockOff by remember { mutableStateOf("") }
    var currentTemplate by remember { mutableStateOf("") }
    var statusHex by remember { mutableStateOf("") }
    var protocolVerified by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Salvar perfil desta marca/modelo") },
        text = {
            Column(Modifier.heightIn(max = 520.dp).verticalScroll(rememberScrollState())) {
                Text(
                    "Preencha com os bytes que você descobriu testando no explorador. " +
                        "Tokens: {V8}/{V16LE}/{V16BE} para velocidade; {A10_8}/{A10_16LE}/{A10_16BE} para amperagem ×10; {SUM8}/{XOR8} para checksum simples. Confirme o formato real antes de habilitar comandos.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(name, { name = it }, label = { Text("Nome (ex: Moto XYZ)") })
                OutlinedTextField(maxSpeed, { maxSpeed = it }, label = { Text("Velocidade máx (km/h)") })
                OutlinedTextField(speedTemplate, { speedTemplate = it }, label = { Text("Comando velocidade (hex, com {V})") })
                OutlinedTextField(lockOn, { lockOn = it }, label = { Text("Comando travar roda (hex)") })
                OutlinedTextField(lockOff, { lockOff = it }, label = { Text("Comando destravar roda (hex)") })
                OutlinedTextField(currentTemplate, { currentTemplate = it }, label = { Text("Comando corrente (hex, com {V})") })
                OutlinedTextField(statusHex, { statusHex = it }, label = { Text("Comando status (hex)") })
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(checked = protocolVerified, onCheckedChange = { protocolVerified = it })
                    Text("Marcar protocolo como validado em bancada")
                }
                Text("Marque somente após confirmar bytes, escala, checksum e resposta neste modelo/firmware.", style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(notifyUuid, { notifyUuid = it }, label = { Text("UUID de notificação") })
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(
                    CustomProfileData(
                        name = name.ifBlank { "Perfil sem nome" },
                        serviceUuid = char.serviceUuid.toString(),
                        writeCharUuid = char.charUuid.toString(),
                        notifyCharUuid = notifyUuid,
                        maxSpeedKmh = maxSpeed.toIntOrNull() ?: 25,
                        speedTemplateHex = speedTemplate,
                        lockOnHex = lockOn,
                        lockOffHex = lockOff,
                        currentTemplateHex = currentTemplate,
                        statusHex = statusHex,
                        protocolVerified = protocolVerified
                    )
                )
            }) { Text("Salvar") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancelar") } }
    )
}
