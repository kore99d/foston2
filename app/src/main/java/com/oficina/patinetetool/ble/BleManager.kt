package com.oficina.patinetetool.ble

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import com.oficina.patinetetool.data.ScooterProtocolProfile
import com.oficina.patinetetool.data.bytesToHex
import java.util.ArrayDeque
import java.util.UUID

/**
 * Uma operação GATT pendente (escrita de característica, leitura ou escrita
 * de descritor). O Android só aceita UMA operação GATT por vez; a fila abaixo
 * serializa tudo em vez de simplesmente recusar quando o app está ocupado,
 * o que antes fazia comandos reais (velocidade/corrente/bloqueio) serem
 * silenciosamente perdidos quando chegavam em sequência rápida.
 */
private sealed class GattOp {
    data class WriteChar(val char: BluetoothGattCharacteristic, val bytes: ByteArray, val label: String) : GattOp()
    data class ReadChar(val char: BluetoothGattCharacteristic) : GattOp()
    data class WriteDescriptor(val descriptor: BluetoothGattDescriptor, val value: ByteArray) : GattOp()
}

data class DiscoveredDevice(val name: String, val address: String, val device: BluetoothDevice)

data class DiscoveredChar(
    val serviceUuid: UUID,
    val charUuid: UUID,
    val canRead: Boolean,
    val canWrite: Boolean,
    val canNotify: Boolean,
    val canIndicate: Boolean = false,
    val canWriteNoResponse: Boolean = false
)

data class LogEntry(val direction: String, val text: String) // direction: "TX" ou "RX"

@SuppressLint("MissingPermission")
class BleManager(private val context: Context) {

    private val adapter: BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private var scanner: BluetoothLeScanner? = null
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var negotiatedMtu = 23

    // --- Fila GATT serializada: o Android só aceita 1 operação por vez ---
    private val mainHandler = Handler(Looper.getMainLooper())
    private val opQueue = ArrayDeque<GattOp>()
    private var opInFlight = false
    private var opTimeoutRunnable: Runnable? = null

    val discovered = mutableStateListOf<DiscoveredDevice>()
    val connectionState = mutableStateOf("Desconectado")
    val lastStatusBytes = mutableStateOf<ByteArray?>(null)

    // --- Modo explorador genérico (funciona com qualquer marca/controladora) ---
    val exploredChars = mutableStateListOf<DiscoveredChar>()
    val rawLog = mutableStateListOf<LogEntry>()

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val dev = result.device
            val name = dev.name ?: result.scanRecord?.deviceName ?: "Dispositivo sem nome"
            if (discovered.none { it.address == dev.address }) {
                discovered.add(DiscoveredDevice(name, dev.address, dev))
            }
        }

        override fun onScanFailed(errorCode: Int) {
            connectionState.value = "Falha na busca BLE (código $errorCode). Verifique Bluetooth e permissões."
        }
    }

    fun startScan() {
        if (adapter == null || adapter?.isEnabled != true) {
            connectionState.value = "Bluetooth desligado ou indisponível."
            return
        }
        discovered.clear()
        scanner = adapter?.bluetoothLeScanner
        try {
            stopScan()
            scanner?.startScan(scanCallback)
            connectionState.value = "Buscando dispositivos BLE..."
        } catch (e: SecurityException) {
            connectionState.value = "Permissão Bluetooth negada. Autorize o acesso nas configurações."
        } catch (e: Exception) {
            connectionState.value = "Não foi possível iniciar a busca: ${e.message ?: "erro desconhecido"}"
        }
    }

    fun stopScan() {
        scanner?.stopScan(scanCallback)
    }

    /** Conecta usando um perfil conhecido (já sabe UUIDs e comandos). */
    fun connect(device: BluetoothDevice, profile: ScooterProtocolProfile) {
        disconnect()
        connectionState.value = "Conectando..."
        gatt = device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    connectionState.value = "Falha na conexão GATT (código $status)."
                    g.close()
                    return
                }
                handleConnectionState(newState)
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    runCatching { g.requestMtu(247) }
                    g.discoverServices()
                } else {
                    opQueue.clear()
                    finishOp()
                }
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) negotiatedMtu = mtu
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                rawLog.add(0, LogEntry(if (status == BluetoothGatt.GATT_SUCCESS) "TX OK" else "TX ERRO", "${c.uuid}: status GATT $status"))
                finishOp()
                processQueueIfIdle()
            }

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    rawLog.add(0, LogEntry("ERRO", "Falha ao escrever descritor ${d.uuid} (status GATT $status)."))
                }
                finishOp()
                processQueueIfIdle()
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    connectionState.value = "Conectado, mas não foi possível descobrir os serviços (código $status)."
                    return
                }
                val service = g.getService(profile.serviceUuid)
                writeChar = service?.getCharacteristic(profile.writeCharUuid)
                enableNotify(g, service?.getCharacteristic(profile.notifyCharUuid))
                if (writeChar == null) {
                    connectionState.value =
                        "Conectado, mas UUID do perfil '${profile.displayName}' não bateu. Use o Explorador BLE para descobrir os UUIDs certos."
                }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                lastStatusBytes.value = c.value
                rawLog.add(0, LogEntry("RX", bytesToHex(c.value ?: ByteArray(0))))
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                lastStatusBytes.value = value.copyOf()
                rawLog.add(0, LogEntry("RX", bytesToHex(value)))
            }
        }, BluetoothDevice.TRANSPORT_LE, mainHandler)
    }

    /** Conecta em modo exploração: não assume nada, só descobre tudo. */
    fun connectForExploration(device: BluetoothDevice) {
        disconnect()
        connectionState.value = "Conectando (modo exploração)..."
        exploredChars.clear()
        rawLog.clear()
        gatt = device.connectGatt(context, false, object : BluetoothGattCallback() {
            override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    connectionState.value = "Falha na conexão GATT (código $status)."
                    g.close()
                    return
                }
                handleConnectionState(newState)
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    runCatching { g.requestMtu(247) }
                    g.discoverServices()
                } else {
                    opQueue.clear()
                    finishOp()
                }
            }

            override fun onMtuChanged(g: BluetoothGatt, mtu: Int, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) negotiatedMtu = mtu
            }

            override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
                rawLog.add(0, LogEntry(if (status == BluetoothGatt.GATT_SUCCESS) "TX OK" else "TX ERRO", "${c.uuid}: status GATT $status"))
                finishOp()
                processQueueIfIdle()
            }

            override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    rawLog.add(0, LogEntry("ERRO", "Falha ao escrever descritor ${d.uuid} (status GATT $status)."))
                }
                finishOp()
                processQueueIfIdle()
            }

            override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    connectionState.value = "Conectado, mas falhou ao descobrir serviços (código $status)."
                    return
                }
                exploredChars.clear()
                for (service in g.services) {
                    for (c in service.characteristics) {
                        val props = c.properties
                        exploredChars.add(
                            DiscoveredChar(
                                serviceUuid = service.uuid,
                                charUuid = c.uuid,
                                canRead = props and BluetoothGattCharacteristic.PROPERTY_READ != 0,
                                canWrite = props and (BluetoothGattCharacteristic.PROPERTY_WRITE or
                                        BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0,
                                canNotify = props and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0,
                                canIndicate = props and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0,
                                canWriteNoResponse = props and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0
                            )
                        )
                        if (props and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0) {
                            enableNotify(g, c)
                        }
                    }
                }
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
                rawLog.add(0, LogEntry("RX  [${c.uuid}]", bytesToHex(c.value ?: ByteArray(0))))
            }

            override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
                rawLog.add(0, LogEntry("RX  [${c.uuid}]", bytesToHex(value)))
            }

            override fun onCharacteristicRead(
                g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS) rawLog.add(0, LogEntry("READ [${c.uuid}]", bytesToHex(c.value ?: ByteArray(0))))
                else rawLog.add(0, LogEntry("READ ERRO", "${c.uuid}: status GATT $status"))
                finishOp()
                processQueueIfIdle()
            }

            override fun onCharacteristicRead(
                g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int
            ) {
                if (status == BluetoothGatt.GATT_SUCCESS) rawLog.add(0, LogEntry("READ [${c.uuid}]", bytesToHex(value)))
                else rawLog.add(0, LogEntry("READ ERRO", "${c.uuid}: status GATT $status"))
                finishOp()
                processQueueIfIdle()
            }
        }, BluetoothDevice.TRANSPORT_LE, mainHandler)
    }

    private fun handleConnectionState(newState: Int) {
        connectionState.value = if (newState == BluetoothProfile.STATE_CONNECTED)
            "Conectado" else "Desconectado"
    }

    // --- Fila GATT: toda operação (escrita, leitura, descritor) passa por aqui ---

    private val OP_TIMEOUT_MS = 6000L

    private fun enqueueOp(op: GattOp) {
        opQueue.add(op)
        processQueueIfIdle()
    }

    private fun processQueueIfIdle() {
        if (opInFlight) return
        val g = gatt
        if (g == null) {
            if (opQueue.isNotEmpty()) {
                rawLog.add(0, LogEntry("ERRO", "Fila GATT descartada: conexão perdida."))
                opQueue.clear()
            }
            return
        }
        val next = opQueue.poll() ?: return
        opInFlight = true
        startTimeout()
        val accepted = executeOp(g, next)
        if (!accepted) {
            finishOp()
            processQueueIfIdle()
        }
    }

    private fun executeOp(g: BluetoothGatt, op: GattOp): Boolean = when (op) {
        is GattOp.WriteChar -> {
            op.char.value = op.bytes.copyOf()
            val accepted = g.writeCharacteristic(op.char)
            if (accepted) rawLog.add(0, LogEntry("TX AGUARDANDO", "${op.label}${bytesToHex(op.bytes)}"))
            else rawLog.add(0, LogEntry("ERRO", "Android recusou o envio GATT (${op.char.uuid})."))
            accepted
        }
        is GattOp.ReadChar -> {
            val accepted = g.readCharacteristic(op.char)
            if (!accepted) rawLog.add(0, LogEntry("ERRO", "Android recusou a leitura GATT (${op.char.uuid})."))
            accepted
        }
        is GattOp.WriteDescriptor -> {
            op.descriptor.value = op.value
            val accepted = g.writeDescriptor(op.descriptor)
            if (!accepted) rawLog.add(0, LogEntry("ERRO", "Android recusou a escrita de descritor (${op.descriptor.uuid})."))
            accepted
        }
    }

    private fun startTimeout() {
        val r = Runnable {
            rawLog.add(0, LogEntry("ERRO", "Tempo esgotado aguardando resposta GATT; operação cancelada, seguindo para a próxima da fila."))
            finishOp()
            processQueueIfIdle()
        }
        opTimeoutRunnable = r
        mainHandler.postDelayed(r, OP_TIMEOUT_MS)
    }

    /** Chamar em TODO callback de conclusão (write/read/descriptor) antes de seguir a fila. */
    private fun finishOp() {
        opInFlight = false
        opTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        opTimeoutRunnable = null
    }

    private fun enableNotify(g: BluetoothGatt, c: BluetoothGattCharacteristic?) {
        if (c == null) return
        g.setCharacteristicNotification(c, true)
        val cccd = c.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")) ?: run {
            rawLog.add(0, LogEntry("ERRO", "Característica ${c.uuid} não tem descritor CCCD; notificação pode não funcionar."))
            return
        }
        val enableValue = when {
            c.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0 -> BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            c.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE != 0 -> BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            else -> return
        }
        enqueueOp(GattOp.WriteDescriptor(cccd, enableValue))
    }

    fun disconnect() {
        runCatching { gatt?.disconnect() }
        runCatching { gatt?.close() }
        gatt = null
        writeChar = null
        opQueue.clear()
        finishOp()
        negotiatedMtu = 23
        lastStatusBytes.value = null
        connectionState.value = "Desconectado"
    }

    /** Envio usando o perfil conhecido (telas normais do app). */
    fun sendCommand(bytes: ByteArray) {
        val c = writeChar ?: run {
            rawLog.add(0, LogEntry("ERRO", "Característica de escrita não encontrada; comando não enviado."))
            return
        }
        queueWrite(c, bytes, "[${c.uuid}] ")
    }

    /** Envio manual no modo exploração: escolhe serviço/característica na hora. */
    fun sendRawTo(serviceUuid: UUID, charUuid: UUID, bytes: ByteArray) {
        val g = gatt ?: run {
            rawLog.add(0, LogEntry("ERRO", "Sem conexão BLE; comando não enviado."))
            return
        }
        val c = g.getService(serviceUuid)?.getCharacteristic(charUuid) ?: run {
            rawLog.add(0, LogEntry("ERRO", "Serviço/característica não encontrados; comando não enviado."))
            return
        }
        queueWrite(c, bytes, "[$charUuid] ")
    }

    fun readFrom(serviceUuid: UUID, charUuid: UUID) {
        if (gatt == null) {
            rawLog.add(0, LogEntry("ERRO", "Sem conexão BLE; leitura não realizada."))
            return
        }
        val c = gatt?.getService(serviceUuid)?.getCharacteristic(charUuid) ?: run {
            rawLog.add(0, LogEntry("ERRO", "Característica não encontrada para leitura."))
            return
        }
        if (c.properties and BluetoothGattCharacteristic.PROPERTY_READ == 0) {
            rawLog.add(0, LogEntry("ERRO", "A característica não oferece leitura."))
            return
        }
        enqueueOp(GattOp.ReadChar(c))
    }

    private fun queueWrite(c: BluetoothGattCharacteristic, bytes: ByteArray, label: String) {
        if (bytes.isEmpty() || bytes.size > 512) {
            rawLog.add(0, LogEntry("ERRO", "Pacote vazio ou maior que 512 bytes; envio cancelado."))
            return
        }
        if (bytes.size > negotiatedMtu - 3) {
            rawLog.add(0, LogEntry("ERRO", "Quadro de ${bytes.size} bytes excede o limite de escrita atual (${negotiatedMtu - 3}). Fragmentação exige suporte explícito do protocolo; envio cancelado."))
            return
        }
        val props = c.properties
        if (props and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) == 0) {
            rawLog.add(0, LogEntry("ERRO", "A característica não oferece escrita."))
            return
        }
        c.writeType = if (props and BluetoothGattCharacteristic.PROPERTY_WRITE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
        enqueueOp(GattOp.WriteChar(c, bytes, label))
    }
}
