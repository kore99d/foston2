# Diretrizes de desenvolvimento — Oficina Patinete Tool

## Objetivo
Ferramenta Android de bancada para diagnóstico de displays e controladoras de patinetes, scooters e motos elétricas de diferentes fabricantes. O projeto não deve ser apresentado como universal sem validação por protocolo, modelo e versão de firmware.

## Regras obrigatórias
1. Preservar funcionalidades existentes ao adicionar recursos.
2. Não inventar UUIDs, comandos, escalas, checksums ou limites elétricos como se fossem oficiais.
3. Perfis genéricos são apenas modelos de exploração e nunca podem enviar comandos de controle.
4. Comandos de velocidade, corrente e bloqueio só podem ser habilitados depois de validar o protocolo em bancada para o modelo/firmware específico.
5. Não transmitir comandos durante o movimento de sliders; o usuário deve revisar e aplicar explicitamente.
6. Não assumir que todos os dispositivos usam BLE. USB, UART e CAN exigem adaptadores e módulos próprios.
7. Preservar dados locais e compatibilidade de perfis antigos; validar dados importados/salvos antes de usá-los.
8. Registrar erros reais de conexão, leitura e escrita. Não informar sucesso se o Android/GATT não aceitou a operação.
9. Nunca sugerir que aumentar velocidade ou corrente é seguro sem especificação do motor, bateria, BMS, controlador, cabos e freios.
10. Atualizar este documento em cada versão.

## Estado da versão 1.3.0

### Feito nesta revisão
- Substituída a trava simples de "1 escrita por vez" por uma **fila GATT real**: escritas, leituras e escritas de descritor (notify/indicate) agora são enfileiradas e processadas uma de cada vez, em vez de serem recusadas/perdidas quando chegavam em sequência rápida. Isso ataca diretamente o sintoma de "não conecta de verdade"/comando que parecia não sair.
- Adicionado `onDescriptorWrite` nos dois callbacks GATT (faltava antes: a inscrição em notificação era disparada mas nunca confirmada nem serializada com o resto da fila).
- Adicionado timeout de 6 s por operação GATT: se o Android/controlador não responder, a fila loga o erro e segue para o próximo comando em vez de travar o app.
- `connectGatt` agora é chamado com `TRANSPORT_LE` e um `Handler` do main thread, para os callbacks do Android pararem de chegar numa thread de binder arbitrária e a fila ficar consistente.
- Adicionado um segundo transporte genérico muito comum: serviço/característica `FFE0`/`FFE1`, usado por módulos baratos tipo HM-10/AT-09/JDY (várias controladoras/displays chineses usam esse padrão em vez do Nordic UART Service). Continua um perfil **não validado**.
- Adicionados tokens `{CRC8}` (CRC-8/MAXIM) e `{CRC16LE}`/`{CRC16BE}` (CRC-16/MODBUS) ao `ProtocolTemplateEngine`, além de `{SUM8}`/`{XOR8}` que já existiam. Continuam não garantidos para nenhum modelo específico — servem para o técnico testar se o checksum real bate com um desses padrões.
- Faixas de velocidade/corrente na tela principal ampliadas (perfis de fábrica genéricos agora com `maxSpeedKmhHardware = 70`; slider de corrente ampliado para até 100 A) para acompanhar o pedido de testar velocidades até 70 km/h e amperagens maiores em bancada — isso NÃO torna nenhum comando mais "verdadeiro"; o perfil ainda precisa estar com `commandsVerified/protocolVerified = true` para os botões de aplicar saírem do modo desabilitado.
- Atualizado versionCode para 4 e versionName para 1.3.0.

### Limitações que permanecem
- **Nenhum protocolo real de nenhuma controladora/display foi incluído.** Continua impossível eu (ou o app) "simplesmente conectar" numa controladora/display desconhecido e já mandar comando de verdade — isso depende de capturar e confirmar o protocolo de cada placa específica no Explorador BLE, modelo por modelo, exatamente como o app já orienta.
- Só BLE/GATT está implementado. Muitas controladoras e displays de patinete/e-bike conversam por **UART serial** (fio direto) ou Bluetooth clássico SPP, não por BLE GATT — para essas, este app ainda não serve sem um adaptador BLE-UART (ex.: módulo HM-10/JDY ligado nos pinos TX/RX da controladora) ou um módulo USB-serial (ainda não implementado, ver prioridades).
- CRC-8/CRC-16 adicionados são os algoritmos públicos mais comuns usados por controladoras clone — não são garantia de bater com a placa do cliente.
- Ainda falta exportação/importação JSON de perfis e banco de dados de fabricantes/modelos (itens 2 e 3 da lista de prioridades, abaixo).
- Aumentar velocidade/corrente/soltar bloqueio sem conhecer os limites reais de motor, bateria, BMS, chicote e freios da placa específica continua podendo queimar componentes ou causar acidente; os valores mais altos na UI só existem para permitir que o técnico, em bancada, descubra onde está o limite seguro de cada placa — não são uma afirmação de que 70 km/h ou mais seja seguro em qualquer motor.
- Não foi possível compilar o APK neste ambiente (sem Android SDK/Gradle, sem acesso aos repositórios do Google Maven); a build deve ser confirmada no Android Studio.

## Estado da versão 1.2.0

### Feito nesta revisão
- Criado `ProtocolTemplateEngine`, permitindo campos de 8 e 16 bits, little-endian e big-endian.
- Mantida compatibilidade com perfis antigos que usam `{V}`.
- Adicionados tokens de corrente escalada ×10 (`{A10_8}`, `{A10_16LE}`, `{A10_16BE}`).
- Adicionados checksums simples configuráveis `{SUM8}` e `{XOR8}`; CRCs específicos ainda precisam ser implementados por algoritmo/documentação do protocolo.
- Perfis marcados como validados passam por validação dos templates e comandos obrigatórios ao salvar e ao carregar; perfis incompletos são rejeitados/ignorados.
- Adicionada validação de valores, tokens e tamanho dos quadros antes de gerar bytes.
- BLE solicita MTU maior e respeita o MTU negociado; não fragmenta quadros automaticamente sem especificação do protocolo.
- Escritas GATT concorrentes são recusadas com mensagem clara até a confirmação da operação anterior, evitando sobrescrita silenciosa.
- Registrados callbacks de sucesso/erro de escrita, leitura, notificações e indicações, incluindo callbacks modernos do Android 13+.
- Descoberta BLE agora identifica características com indicação e escrita sem resposta.
- Inscrição em notify/indicate seleciona o modo anunciado pela característica.
- Leituras verificam a propriedade READ e o retorno do Android.
- Removida orientação fixa de retrato.
- Atualizado versionCode para 3 e versionName para 1.2.0.

### Limitações que permanecem
- O módulo de comunicação implementado nesta versão é BLE/GATT. Bluetooth clássico, USB-serial, UART e CAN ainda não estão implementados.
- A fila GATT completa para serializar escritas, leituras e descritores ainda é necessária; nesta versão, escritas simultâneas são bloqueadas em vez de enfileiradas.
- A negociação MTU e callbacks precisam ser testados em aparelhos Android e dispositivos reais de diferentes fabricantes.
- `{SUM8}` e `{XOR8}` não substituem CRC-8/CRC-16 proprietários; não usar sem evidência do protocolo.
- Não há protocolos de fábrica comprovados neste pacote. Perfis genéricos continuam não validados e comandos seguem bloqueados.
- Não foi possível compilar APK neste ambiente sem Android SDK/Gradle.

## Estado da versão 1.1.0

### Feito nesta revisão
- Removidos nomes Foston de perfis que eram apenas templates genéricos.
- Todos os perfis de fábrica permanecem explicitamente não validados.
- Bloqueados comandos de velocidade, amperagem, bloqueio e consulta de status para perfis não validados.
- Sliders deixam de transmitir continuamente; exigem botão de aplicação.
- Perfil customizado possui indicação explícita de validação em bancada.
- Validação básica de bytes hexadecimais e tamanho máximo do pacote.
- Validação de UUIDs e faixa de velocidade ao salvar perfis.
- Perfis locais malformados são ignorados em vez de derrubar o carregamento do app.
- Melhorados estados de erro de busca BLE, conexão e descoberta de serviços.
- Fechamento da conexão GATT anterior antes de iniciar outra.
- Registro TX e erros de envio no log.
- Removida orientação fixa de tela retrato para permitir melhor adaptação.
- Versão do app atualizada para 1.1.0.

### Limitações conhecidas
- Ainda não há protocolos de fabricantes comprovados incluídos no projeto.
- O explorador atual cobre Bluetooth Low Energy (BLE), não Bluetooth clássico, USB, UART ou CAN diretamente.
- O editor de comandos agora suporta campos de 8/16 bits, endianness e checksums simples; CRCs proprietários, offsets e escalas diferentes ainda exigem extensão específica e validação.
- A tela de exploração ainda precisa de uma fila GATT serializada para operações concorrentes, suporte completo a indicações, exportação/importação de perfis e captura de anúncios/serviços mais detalhada.
- Não foi possível executar uma compilação Android neste ambiente porque não há Gradle/Android SDK configurados. A compilação deve ser confirmada no Android Studio antes de instalar em telefone.

## Próximas etapas prioritárias
1. ~~Completar fila GATT~~ — feito na 1.3.0 (escrita/leitura/descritor serializados, com timeout). Falta só cancelamento manual pelo usuário.
2. Implementar exportação/importação JSON com versão de esquema, validação e backup.
3. Adicionar banco de dados de fabricantes/modelos com fonte, firmware, evidência de captura e estado de validação.
4. ~~Ampliar codecs com CRC-8/CRC-16~~ — feito na 1.3.0 (CRC-8/MAXIM, CRC-16/MODBUS); ainda faltam offsets, escalas alternativas e interpretação de respostas documentadas.
5. Implementar Bluetooth clássico SPP e USB-host/serial (prioridade alta: é o que provavelmente resolve "conectar de verdade" em controladoras/displays que não são BLE) e, por fim, CAN por adaptadores compatíveis.
6. Implementar diagnóstico interpretado somente para dados cuja semântica esteja documentada.
7. Testar em bancada com fonte limitada, roda suspensa e sem pessoas próximas antes de qualquer teste dinâmico.
8. Compilar APK debug e release, testar permissões Android 8–15 e documentar resultados reais.

## Evidências necessárias para adicionar um protocolo validado
- Fabricante, modelo exato, revisão da controladora e firmware.
- Tipo de conexão e UUIDs/serviços/características.
- Capturas RX/TX de cada operação e respostas esperadas.
- Formato de frame, tamanho, endianness, escala, checksum/CRC e limites permitidos.
- Confirmação em mais de uma sessão de bancada, sem depender de bytes presumidos.
