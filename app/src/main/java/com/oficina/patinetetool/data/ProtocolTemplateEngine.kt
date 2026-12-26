package com.oficina.patinetetool.data

/**
 * Renderizador de quadros configuráveis. Não presume que exista um protocolo universal.
 * Tokens suportados (separados por espaços):
 * {V}/{V8}, {V16LE}, {V16BE}, {A10}/{A10_8}, {A10_16LE}, {A10_16BE},
 * {SUM8}, {XOR8}, {CRC8}, {CRC16LE}, {CRC16BE}.
 * SUM8/XOR8/CRC8/CRC16 são calculados sobre os bytes anteriores do quadro
 * (do início até o token, exclusive).
 *
 * {CRC8}  = CRC-8/MAXIM (poly 0x31, init 0x00, refletido, xorout 0x00) — o
 *           mesmo usado por 1-Wire/Dallas e por vários controladores clone.
 * {CRC16} = CRC-16/MODBUS (poly 0xA001 refletido, init 0xFFFF).
 * Nenhum dos dois é garantido para o seu modelo: confirme comparando com
 * quadros reais capturados do app oficial ou do display antes de validar.
 */
object ProtocolTemplateEngine {
    private fun crc8Maxim(bytes: List<Int>): Int {
        var crc = 0x00
        for (b in bytes) {
            var cur = crc xor b
            repeat(8) {
                cur = if (cur and 0x01 != 0) (cur ushr 1) xor 0x8C else cur ushr 1
            }
            crc = cur
        }
        return crc and 0xFF
    }

    private fun crc16Modbus(bytes: List<Int>): Int {
        var crc = 0xFFFF
        for (b in bytes) {
            crc = crc xor b
            repeat(8) {
                crc = if (crc and 0x01 != 0) (crc ushr 1) xor 0xA001 else crc ushr 1
            }
        }
        return crc and 0xFFFF
    }

    fun render(template: String, rawValue: Long): ByteArray {
        require(template.isNotBlank()) { "Modelo de quadro vazio." }
        require(rawValue in 0..0xFFFFFFFFL) { "Valor fora da faixa suportada." }
        val output = ArrayList<Int>()
        val tokens = template.trim().split(Regex("\\s+"))
        require(tokens.size <= 512) { "Quadro excede 512 tokens." }

        fun append(value: Long) {
            require(value in 0..255) { "Byte fora da faixa: $value" }
            output.add(value.toInt())
        }
        fun append16(value: Long, littleEndian: Boolean) {
            require(value in 0..65535) { "Valor excede campo de 16 bits." }
            val lo = value and 0xFF
            val hi = (value shr 8) and 0xFF
            if (littleEndian) { append(lo); append(hi) } else { append(hi); append(lo) }
        }

        tokens.forEach { token ->
            when (token.uppercase()) {
                "{V}", "{V8}", "{A10}", "{A10_8}" -> append(rawValue)
                "{V16LE}", "{A10_16LE}" -> append16(rawValue, true)
                "{V16BE}", "{A10_16BE}" -> append16(rawValue, false)
                "{SUM8}" -> append(output.sum().toLong() and 0xFF)
                "{XOR8}" -> append(output.fold(0) { acc, b -> acc xor b }.toLong())
                "{CRC8}" -> append(crc8Maxim(output).toLong())
                "{CRC16LE}" -> append16(crc16Modbus(output).toLong(), true)
                "{CRC16BE}" -> append16(crc16Modbus(output).toLong(), false)
                else -> {
                    val clean = token.removePrefix("0x").removePrefix("0X")
                    require(clean.matches(Regex("[0-9A-Fa-f]{1,2}"))) {
                        "Token inválido '$token'. Use bytes hexadecimais ou um token documentado."
                    }
                    append(clean.toInt(16).toLong())
                }
            }
        }
        require(output.isNotEmpty() && output.size <= 512) { "Quadro vazio ou grande demais." }
        return output.map { it.toByte() }.toByteArray()
    }
}
