# Oficina Patinete Tool — Android

Aplicativo de bancada em desenvolvimento para inspeção BLE de displays e controladoras de patinetes, scooters e motos elétricas de diferentes fabricantes.

> **Importante:** esta versão não contém protocolos de controle de fabricantes comprovados. Os perfis de fábrica são modelos genéricos de exploração, não perfis Foston/Xiaomi/Ninebot nem comandos prontos. Para evitar danos, velocidade, corrente, bloqueio e consulta ativa ficam desabilitados nesses perfis.

## O que a versão 1.1.0 oferece

- Busca e conexão Bluetooth Low Energy (BLE).
- Exploração de serviços e características GATT.
- Identificação de características com leitura, escrita e notificação.
- Leitura e registro de dados recebidos.
- Envio manual de bytes hexadecimais no modo explorador — somente por técnico que saiba exatamente o que o comando faz.
- Cadastro local de perfis de modelos diferentes.
- Validação básica de UUID, hexadecimal e tamanho de pacote.
- Proteção para impedir comandos de controle em perfis não validados.
- Sliders sem transmissão automática; aplicação explícita quando o perfil está validado.

## Limite de compatibilidade atual

O explorador cobre **BLE**. Ele não acessa diretamente dispositivos que usem apenas Bluetooth clássico, USB, UART/serial ou CAN. Para esses equipamentos serão necessários módulos de comunicação e, em alguns casos, adaptadores físicos compatíveis.

Mesmo dentro de BLE, conectar não significa conseguir programar. Fabricantes e revisões de firmware podem usar serviços, características, autenticação, checksums, escalas e comandos diferentes. Cada protocolo precisa ser identificado e validado separadamente.

## Segurança

- Não envie bytes desconhecidos a uma controladora instalada em veículo em uso.
- Não teste bloqueio/desbloqueio com o veículo em movimento.
- Não aumente corrente sem conhecer limites de motor, bateria, BMS, controlador, chicote e freios.
- Faça testes iniciais em bancada, com roda suspensa, fonte limitada e área isolada.
- A opção de marcar um perfil como validado é uma declaração do técnico, não uma validação automática do aplicativo.

## Compilar no Android Studio

1. Abra a pasta `PatineteTool` no Android Studio.
2. Aguarde a sincronização do Gradle e a instalação do Android SDK indicado pelo projeto.
3. Execute **Build > Build Bundle(s) / APK(s) > Build APK(s)**.
4. O APK debug será gerado em `app/build/outputs/apk/debug/app-debug.apk`.

O projeto usa Kotlin, Jetpack Compose e Android BLE GATT. A compilação deve ser confirmada no Android Studio; este pacote-fonte foi revisado, mas não foi compilado neste ambiente por ausência do Gradle/Android SDK.

## Adicionar modelos e protocolos

Use o Explorador BLE para identificar os serviços e características. Registre fabricante, modelo exato, revisão de hardware e firmware. Não copie um protocolo de outro modelo apenas porque o conector ou a marca parecem iguais.

Antes de habilitar comandos, documente:
- UUID do serviço e características;
- bytes TX e RX capturados em cada função;
- estrutura do frame, comprimento e checksum/CRC;
- escala, unidade, endianness e tamanho dos valores;
- autenticação/handshake, se houver;
- limites elétricos e mecânicos do conjunto;
- evidência de teste repetido em bancada.

**Limitação atual do perfil customizado:** o formato de comando ainda usa um byte para o valor e uma escala fixa para corrente. Portanto, não representa protocolos com valores de 16/32 bits, escalas diferentes, CRC complexo ou autenticação. A próxima refatoração deve corrigir isso antes de adicionar uma biblioteca ampla de comandos.

Consulte `DIRETRIZES_DESENVOLVIMENTO.md` para o estado técnico e a sequência de desenvolvimento.


## Versão 1.2.0 — compatibilidade BLE e quadros configuráveis

Esta versão amplia o explorador BLE/GATT e o formato dos comandos personalizados. O editor aceita campos de 8 e 16 bits (LE/BE), corrente escalada ×10 e checksums simples SUM8/XOR8. Perfis antigos com `{V}` continuam compatíveis.

O aplicativo consulta propriedades de leitura, escrita, notificação e indicação; solicita MTU ampliado e cancela quadros maiores que o MTU negociado quando não existe fragmentação documentada. Escritas simultâneas são bloqueadas para evitar colisão de operações GATT.

**Limite de compatibilidade:** esta versão não é um programador universal. Ela oferece exploração BLE genérica, mas não implementa Bluetooth clássico, USB-serial, UART ou CAN. Nenhum perfil genérico de fábrica representa protocolo confirmado. Só habilite comandos após identificar modelo, revisão de hardware e firmware e validar cada quadro e resposta em bancada.

## Versão 1.3.0 — fila GATT, novo transporte e CRC

- As escritas/leituras/inscrições em notificação agora passam por uma fila GATT real (antes, um comando que chegasse enquanto outro estava em andamento era simplesmente recusado). Isso deve tornar a conexão e o envio de comandos mais confiáveis em controladoras reais.
- Adicionado suporte ao padrão de módulo BLE `FFE0`/`FFE1` (HM-10/AT-09/JDY), muito comum em displays/controladoras chinesas, além do Nordic UART Service já existente.
- Novos tokens de checksum `{CRC8}` e `{CRC16LE}`/`{CRC16BE}` no editor de quadro customizado.
- Faixas de velocidade (até 70 km/h) e corrente (até 100 A) ampliadas na tela principal para permitir testar os limites de cada placa em bancada — isso **não** substitui a etapa de validar o protocolo real do seu modelo; os botões de aplicar continuam desligados até o perfil ser marcado como validado.
- **Isso ainda não conecta "de fábrica" em qualquer controladora/display.** Para um modelo que você ainda não capturou, use o Explorador BLE, descubra os UUIDs e o formato real dos comandos daquela placa específica, e só então crie/valide um perfil customizado. Muitas controladoras/displays de patinete usam UART por fio ou Bluetooth clássico em vez de BLE — para essas, este app ainda não se conecta (ver `DIRETRIZES_DESENVOLVIMENTO.md`, prioridade 5).
