package com.oficina.patinetetool.data

import java.util.UUID

/**
 * Perfil de protocolo de UM modelo/firmware de patinete.
 *
 * IMPORTANTE: os UUIDs e os bytes de comando abaixo (nos perfis de
 * ScooterProtocols.kt) são TEMPLATES/EXEMPLOS baseados em padrões comuns
 * usados por controladores "white label" chineses. Eles NÃO foram
 * confirmados especificamente para a Foston. Antes de usar em um patinete
 * de cliente, confirme os valores reais (veja README.md, seção
 * "Como descobrir o protocolo real do seu modelo").
 */
data class ScooterProtocolProfile(
    val modelId: String,                 // ex: "FOSTON_S09_PRO"
    val displayName: String,             // ex: "Foston FS-S09 Pro"
    val serviceUuid: UUID,
    val writeCharUuid: UUID,             // característica para ENVIAR comandos
    val notifyCharUuid: UUID,            // característica para RECEBER status
    val maxSpeedKmhHardware: Int,        // limite físico do motor (não ultrapassar)
    val commands: ScooterCommandSet,
    val commandsVerified: Boolean = false // somente protocolos comprovados podem enviar comandos
)

/**
 * Monta os pacotes de bytes para cada ação. Cada função recebe o valor
 * desejado e devolve o ByteArray pronto para GATT write.
 */
interface ScooterCommandSet {
    fun setSpeedLimit(kmh: Int): ByteArray
    fun setWheelLock(locked: Boolean): ByteArray
    fun setCurrentLimitAmps(amps: Double): ByteArray
    fun requestStatus(): ByteArray
}
