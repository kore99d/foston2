package com.oficina.patinetetool.data

import java.util.UUID

/**
 * Formato de frame genérico muito usado por controladores clone (estilo
 * "55 AA LEN CMD PAYLOAD... CHECKSUM"). Serve de ponto de partida — troque
 * CMD_* e os UUIDs assim que descobrir os valores reais do seu modelo.
 */
private fun genericFrame(cmd: Byte, payload: ByteArray): ByteArray {
    val body = byteArrayOf(cmd) + payload
    val len = body.size.toByte()
    val header = byteArrayOf(0x55, 0xAA.toByte(), len)
    val frame = header + body
    val checksum = frame.fold(0) { acc, b -> acc + (b.toInt() and 0xFF) }.toByte()
    return frame + checksum
}

private class GenericCloneCommandSet(
    private val cmdSpeed: Byte = 0x01,
    private val cmdLock: Byte = 0x02,
    private val cmdCurrent: Byte = 0x03,
    private val cmdStatus: Byte = 0x10
) : ScooterCommandSet {
    override fun setSpeedLimit(kmh: Int): ByteArray =
        genericFrame(cmdSpeed, byteArrayOf(kmh.coerceIn(0, 120).toByte()))

    override fun setWheelLock(locked: Boolean): ByteArray =
        genericFrame(cmdLock, byteArrayOf(if (locked) 0x01 else 0x00))

    override fun setCurrentLimitAmps(amps: Double): ByteArray =
        // payload em 0,1 A por byte (0..25,5 A); para correntes maiores use um
        // perfil customizado com {A10_16LE}/{A10_16BE} (16 bits) em vez deste
        // template de 1 byte.
        genericFrame(cmdCurrent, byteArrayOf((amps * 10).toInt().coerceIn(0, 255).toByte()))

    override fun requestStatus(): ByteArray = genericFrame(cmdStatus, byteArrayOf())
}

object ScooterProtocols {

    // UUID genérico de serial-over-BLE (padrão "Nordic UART Service"), muito
    // comum em placas chinesas. CONFIRME se o seu modelo usa este mesmo.
    private val NUS_SERVICE = UUID.fromString("6E400001-B5A3-F393-E0A9-E50E24DCCA9E")
    private val NUS_WRITE = UUID.fromString("6E400002-B5A3-F393-E0A9-E50E24DCCA9E")
    private val NUS_NOTIFY = UUID.fromString("6E400003-B5A3-F393-E0A9-E50E24DCCA9E")

    // Segundo padrão de serial-over-BLE extremamente comum em módulos baratos
    // tipo HM-10/AT-09/JDY (mesma característica faz TX e RX). CONFIRME se o
    // seu módulo usa este UUID antes de validar qualquer comando.
    private val FFE_SERVICE = UUID.fromString("0000FFE0-0000-1000-8000-00805F9B34FB")
    private val FFE_CHAR = UUID.fromString("0000FFE1-0000-1000-8000-00805F9B34FB")

    val PROFILES: List<ScooterProtocolProfile> = listOf(
        ScooterProtocolProfile(
            modelId = "GENERIC_BLE_TEMPLATE_1",
            displayName = "Perfil genérico BLE — NUS (não validado)",
            serviceUuid = NUS_SERVICE,
            writeCharUuid = NUS_WRITE,
            notifyCharUuid = NUS_NOTIFY,
            maxSpeedKmhHardware = 70,
            commands = GenericCloneCommandSet()
        ),
        ScooterProtocolProfile(
            modelId = "GENERIC_BLE_TEMPLATE_2",
            displayName = "Perfil genérico BLE — NUS alternativo (não validado)",
            serviceUuid = NUS_SERVICE,
            writeCharUuid = NUS_WRITE,
            notifyCharUuid = NUS_NOTIFY,
            maxSpeedKmhHardware = 70,
            commands = GenericCloneCommandSet()
        ),
        ScooterProtocolProfile(
            modelId = "GENERIC_BLE_TEMPLATE_FFE",
            displayName = "Perfil genérico BLE — módulo HM-10/AT-09/FFE0 (não validado)",
            serviceUuid = FFE_SERVICE,
            writeCharUuid = FFE_CHAR,
            notifyCharUuid = FFE_CHAR,
            maxSpeedKmhHardware = 70,
            commands = GenericCloneCommandSet()
        ),
        ScooterProtocolProfile(
            modelId = "GENERIC_TEMPLATE",
            displayName = "Novo modelo (template não validado)",
            serviceUuid = NUS_SERVICE,
            writeCharUuid = NUS_WRITE,
            notifyCharUuid = NUS_NOTIFY,
            maxSpeedKmhHardware = 70,
            commands = GenericCloneCommandSet()
        )
    )

    fun byId(modelId: String): ScooterProtocolProfile? = PROFILES.find { it.modelId == modelId }

    /** Perfis de fábrica + perfis que a oficina já salvou neste celular. */
    fun allProfiles(customStore: CustomProfileStore): List<ScooterProtocolProfile> =
        PROFILES + customStore.loadAll().mapNotNull { data ->
            runCatching { data.toProfile() }.getOrNull()
        }
}
