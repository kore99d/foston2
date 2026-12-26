package com.oficina.patinetetool.data

import java.util.UUID

/**
 * Perfil criado PELO USUÁRIO na oficina, a partir do que ele descobriu no
 * Explorador BLE genérico (ou copiou do app oficial de uma marca). É assim
 * que o app passa a suportar marcas diferentes: cada marca nova vira um
 * registro aqui, sem precisar mexer no código do app.
 *
 * Os campos *Hex guardam bytes em texto, ex: "55 AA 03 01 19 7F".
 * Use "{V}" dentro de speedTemplateHex / currentTemplateHex para marcar
 * onde entra o valor (km/h ou amperagem*10) como um byte em hexadecimal.
 */
data class CustomProfileData(
    val name: String,
    val serviceUuid: String,
    val writeCharUuid: String,
    val notifyCharUuid: String,
    val maxSpeedKmh: Int,
    val speedTemplateHex: String,   // ex: "55 AA 02 01 {V}"
    val lockOnHex: String,          // bytes completos para travar
    val lockOffHex: String,         // bytes completos para destravar
    val currentTemplateHex: String, // ex: "55 AA 02 03 {V}"
    val statusHex: String,          // bytes completos para pedir status
    val protocolVerified: Boolean = false
)

fun parseHex(hex: String): ByteArray {
    val cleaned = hex.trim()
    require(cleaned.isNotEmpty()) { "Informe os bytes em hexadecimal." }
    val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
    require(tokens.size <= 512) { "Pacote muito grande (máximo 512 bytes)." }
    return tokens.map { token ->
        val value = token.removePrefix("0x").removePrefix("0X")
        require(value.matches(Regex("[0-9A-Fa-f]{1,2}"))) { "Byte hexadecimal inválido: $token" }
        value.toInt(16).toByte()
    }.toByteArray()
}

fun bytesToHex(bytes: ByteArray): String =
    bytes.joinToString(" ") { "%02X".format(it) }

private class CustomCommandSet(private val data: CustomProfileData) : ScooterCommandSet {
    override fun setSpeedLimit(kmh: Int): ByteArray =
        ProtocolTemplateEngine.render(data.speedTemplateHex, kmh.toLong())

    override fun setWheelLock(locked: Boolean): ByteArray = parseHex(if (locked) data.lockOnHex else data.lockOffHex)

    override fun setCurrentLimitAmps(amps: Double): ByteArray {
        require(amps.isFinite() && amps in 0.1..100.0) { "Corrente fora da faixa permitida no editor." }
        return ProtocolTemplateEngine.render(data.currentTemplateHex, kotlin.math.round(amps * 10).toLong())
    }

    override fun requestStatus(): ByteArray = parseHex(data.statusHex)
}

fun CustomProfileData.toProfile(): ScooterProtocolProfile = ScooterProtocolProfile(
    modelId = "CUSTOM_$name",
    displayName = "$name (perfil salvo)",
    serviceUuid = UUID.fromString(serviceUuid),
    writeCharUuid = UUID.fromString(writeCharUuid),
    notifyCharUuid = UUID.fromString(notifyCharUuid),
    maxSpeedKmhHardware = maxSpeedKmh,
    commands = CustomCommandSet(this),
    commandsVerified = protocolVerified
)
