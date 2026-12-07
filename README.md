<p align="center">
  <img src="docs/banner.svg" alt="Capri: assistente de voz para Android" width="100%">
</p>

<p align="center">
  <a href="https://github.com/MatheusTogni/Capri/releases/latest"><img src="https://img.shields.io/badge/BAIXAR-capri.apk-FF1F4B?style=for-the-badge&logo=android&logoColor=white&labelColor=0B0710" alt="Baixar o APK"></a>
  <img src="https://img.shields.io/badge/Android-8.0%2B-39FF6A?style=for-the-badge&logo=android&logoColor=39FF6A&labelColor=0B0710" alt="Android 8.0+">
  <img src="https://img.shields.io/badge/Kotlin-2.0-8A3BFF?style=for-the-badge&logo=kotlin&logoColor=8A3BFF&labelColor=0B0710" alt="Kotlin 2.0">
  <img src="https://img.shields.io/badge/IA-Groq%20gr%C3%A1tis-2E7BFF?style=for-the-badge&labelColor=0B0710" alt="IA Groq, plano grátis">
  <img src="https://img.shields.io/badge/licen%C3%A7a-MIT-8C7A8A?style=for-the-badge&labelColor=0B0710" alt="Licença MIT">
</p>

A **Capri** é uma assistente de voz para Android, em português, chamada **segurando o botão de ligar** do celular (ela é escolhida como "App de assistente digital"). Não fica escutando nada: o microfone só abre quando você a chama e fecha quando a conversa termina.

As perguntas são respondidas por IA (Groq, no plano gratuito), que também **age no celular**: liga e manda mensagens pelo WhatsApp, pesquisa na web, cria alarmes e timers, mexe na lanterna e no volume e cuida de uma lista de tarefas.

<!--
  Capturas de tela: salve as imagens em docs/ e descomente o bloco abaixo.
<p align="center">
  <img src="docs/inicio.png" width="230" alt="Tela inicial">
  <img src="docs/ouvindo.png" width="230" alt="Barra ouvindo">
  <img src="docs/config.png" width="230" alt="Configurações">
</p>
-->

## ✨ O que ela faz

Segure o botão de ligar e diga:

| | Você diz | A Capri |
|---|---|---|
| 📞 | "liga pra mãe pelo WhatsApp" | acha o contato na agenda e inicia a ligação (ou a chamada de vídeo); se houver mais de um, pergunta qual |
| 💬 | "envie mensagem para as pessoas de hoje" | manda a mensagem pronta de cada contato do dia, sem você tocar em Enviar ([como configurar](#-mensagens-do-dia)) |
| ✉️ | "manda pra Ana: chego em dez minutos" | mensagem avulsa: acha o contato, lê o que vai mandar, confirma e envia do mesmo jeito |
| 🔎 | "vai chover hoje?" | pesquisa na web e responde em voz alta |
| ⏰ | "me lembra de tomar remédio às oito" | cria o alarme no app de relógio |
| ⏱️ | "timer de cinco minutos" | inicia o timer |
| ✅ | "adiciona pão na lista" · "o que tem na lista?" · "risca o pão" | mantém uma lista de tarefas por voz |
| 🔦 | "liga a lanterna" · "aumenta o volume" · "que horas são?" | executa na hora, sem passar pela IA |
| 💭 | qualquer outra pergunta | conversa, lembrando o contexto das últimas trocas |

E também:

- **Só pelo botão de ligar** — o mesmo gesto que abre o assistente do Google. Não há escuta contínua nem palavra de ativação.
- **Modo conversa** — depois de responder, ela ouve mais uma vez sem você segurar o botão de novo.
- **Interromper** — apertar o botão de ligar de novo enquanto ela fala corta a resposta e ela volta a ouvir.
- **Funciona com a tela bloqueada** — uma barra "ouvindo" aparece por cima de qualquer app e até da tela de bloqueio.
- **Voz personalizável** — escolha entre as vozes do celular e ajuste tom, velocidade e efeitos robóticos; ela tem volume próprio e abaixa a música enquanto fala.
- **Saudações configuráveis** ("Fala aí!") no lugar do bipe.
- **Despedida sem IA** — "valeu Capri", "blz valeu", "tchau", "obrigado" (e variações) encerram a conversa na hora, sem gastar cota: ela responde com uma frase sorteada da sua lista ("De nada!", "Me deve essa."...). Só vale se a frase for só despedida; "valeu, e que horas são?" continua sendo pergunta. Em silêncio, ela encerra sem falar nada.
- **Visual cyberpunk** — ao ser chamada, a tela ganha um glitch de uns 2 segundos (clarão, faixas com os canais RGB separados, linhas de varredura, um HUD que se "decodifica") e depois fica livre. Dá para desligar nas configurações.

## 💬 Mensagens do dia

Cadastre quem recebe o quê e em que dia da semana, e peça tudo de uma vez por voz.

1. Em **Configurações → Mensagens do dia**, toque em **+ Adicionar contato**, escolha a pessoa na agenda, marque os **dias da semana** e escreva a **mensagem pronta**.
2. Configure o **Envio automático (acessibilidade)**, em **Permissões**. O jeito recomendado é rodar **uma vez**, no PC e com o celular em depuração USB:
   ```bash
   adb shell pm grant com.capri.assistente android.permission.WRITE_SECURE_SETTINGS
   ```
   Assim a Capri liga a acessibilidade sozinha só durante o envio e a desliga ao terminar. Sem o `adb`, ligue o serviço à mão, na tela de Acessibilidade do Android, antes de cada envio (ele também se desliga sozinho ao terminar).
3. Segure o botão de ligar e diga **"envie mensagem para as pessoas de hoje"**. A Capri diz quem vai receber ("Vou mandar mensagem para Ana e João. Pode?"), espera o seu "pode" e envia uma mensagem por vez.

Quem já recebeu hoje é pulado se você repetir o pedido, e o resultado ("Enviei 3 de 3") chega numa notificação. Se um contato falhar (por exemplo, número sem WhatsApp), os outros seguem normalmente.

> [!NOTE]
> **Apps de banco costumam marcar como suspeito um app com acessibilidade ligada.** Por isso a Capri mantém o serviço desligado e o liga só enquanto envia; se ninguém o usar logo depois de ligado, ele se desliga sozinho. Enquanto ele estiver ligado, o app do banco pode reclamar.

> [!IMPORTANT]
> Para enviar, o celular precisa estar **desbloqueado e com a tela acesa**. No Android 13+, o Android pode bloquear o botão do serviço de acessibilidade: abra *Informações do app → ⋮ → Permitir configurações restritas* e tente de novo.

> [!WARNING]
> O WhatsApp não tem API oficial para o número pessoal e o link `wa.me` só deixa o texto pronto na conversa. O toque em Enviar é uma **automação**: uma atualização do WhatsApp pode mudar a tela e exigir ajuste, e automação de mensagens vai contra os termos de uso dele. Com poucos contatos pessoais o risco de bloqueio é baixo, mas existe.

## 🧭 Como funciona

```
segurar o botão de ligar ─▶ sessão do assistente (mostra a barra "ouvindo") ─▶ acorda o serviço da Capri
                                                                          │
                                                                          ▼
                                       saudação + reconhecedor do Android ouve a pergunta
                                                                          │
                                                                          ▼
                                    comando simples? ─ sim ─▶ executa direto no celular
                                          │ não
                                          ▼
                       Groq (gpt-oss) com function calling ─▶ resposta, busca na web ou ação no celular
                       (modelo sem cota? o reserva responde; os dois sem cota? avisa e espera)
                                          │
                                          ▼
                       TTS + efeitos de áudio ─▶ ouve de novo (modo conversa) ou desliga
```

## 🎨 As cores da Capri

A barra "ouvindo" e a tela mudam de cor conforme o que ela está fazendo. A paleta vem da arte do ícone: vermelho, verde-neon, roxo e preto.

| Cor | Estado | Código |
|---|---|---|
| 🟢 | Ouvindo | `#39FF6A` |
| 🔵 | Pode falar | `#2E7BFF` |
| 🟣 | Pensando | `#8A3BFF` |
| 🔴 | Falando | `#FF1F4B` |
| ⚪ | Aguardando o botão de ligar | `#8C7A8A` |
| 🟡 | Carregando e outros estados | `#FFE14D` |

Fundo `#0B0710` e painéis `#160C16`, com os cantos superior esquerdo e inferior direito cortados em toda a interface.

## 🚀 Instalação

1. Baixe o `capri.apk` em **[Releases → latest](https://github.com/MatheusTogni/Capri/releases/latest)** pelo celular e instale.
2. Na engrenagem (configurações), cole uma chave do Groq — o plano gratuito basta: [console.groq.com](https://console.groq.com) → *API Keys*. Escolha o modelo principal e o reserva na lista (padrão: `gpt-oss-20b` e `gpt-oss-120b`).
3. Libere as permissões listadas nas configurações, principalmente o **microfone**.
4. Na tela inicial, toque em **Escolher como assistente** e selecione a Capri em **App de assistente digital**. Depois é só segurar o botão de ligar e falar.

> [!TIP]
> Versões novas não precisam ser baixadas de novo pelo GitHub: quando sai uma, aparece um card no topo da tela da Capri. Toque em **Atualizar** e confirme a instalação (na primeira vez, o Android pede para permitir que a Capri instale apps). As configurações e o histórico continuam salvos.

### Permissões

| | Permissão | Para quê |
|---|---|---|
| ✅ | Microfone e serviço em primeiro plano | ouvir a pergunta durante a conversa |
| ✅ | Notificações | o Android exige uma notificação para usar o microfone enquanto ela conversa |
| ✅ | Assistente digital padrão | ser chamada pelo botão de ligar (é a única forma de ativá-la) |
| ✅ | Aparecer sobre outros apps | abrir o WhatsApp ou o relógio quando o app não está aberto |
| ➕ | Contatos e telefone | encontrar o contato e iniciar a chamada no WhatsApp |
| ➕ | Acessibilidade | tocar em Enviar no WhatsApp para mandar as mensagens (só vê o WhatsApp e fica ligada só durante o envio) |
| ➕ | Alterar configurações seguras *(só por `adb`)* | a Capri ligar e desligar sozinha o serviço de acessibilidade, só ao enviar; sem ela, você liga o serviço à mão |
| ➕ | Alarmes | criar timers e alarmes no app de relógio |
| ➕ | Instalar apps desconhecidos | instalar as versões novas pelo card de atualização (sempre com a sua confirmação) |

✅ necessária · ➕ opcional (sem ela, só a função correspondente fica de fora)

## 🔐 Privacidade

- O microfone **só abre depois que você segura o botão de ligar**; fora disso, nada é ouvido.
- A pergunta é transcrita pelo reconhecedor de voz do Android e o **texto** vai para o Groq.
- A chave de API fica salva apenas no aparelho, e o backup automático do Android está desativado.
- O histórico do que ela ouviu e respondeu fica num arquivo local e pode ser apagado pelo app.
- Os contatos e as mensagens de *Mensagens do dia* ficam só no aparelho (`mensagens.json`).
- O serviço de acessibilidade é opcional e fica **desligado**: ele liga durante um envio que você pediu e confirmou e se desliga ao terminar. Enquanto ligado, só recebe a tela do WhatsApp e nunca lê nem guarda conversas.

<details>
<summary><b>🧩 Destaques técnicos</b></summary>

<br>

- **Assistente do sistema, sem escuta contínua** — um `VoiceInteractionService` (com sessão e reconhecedor, que o Android exige) coloca a Capri na lista de assistentes digitais. A sessão mostra a barrinha "ouvindo", o que mantém o app em primeiro plano e libera o microfone, e acorda o serviço principal em modo "uma conversa só": ele responde e se desliga. O reconhecedor de voz que acompanha o assistente apenas repassa os pedidos para o do Google, para não deixar outros apps sem reconhecimento de voz.
- **Serviço em primeiro plano do tipo microfone, só durante a conversa** — sobe quando o botão é apertado e cai quando a conversa termina, então não há o que o Android silenciar ou rebaixar em segundo plano.
- **Mensagens no WhatsApp sem tocar em Enviar** — o WhatsApp só deixa abrir a conversa com o texto pronto (`wa.me/<número>?text=...`); o toque em Enviar é feito por um **serviço de acessibilidade** ([`WhatsAppSender.kt`](app/src/main/java/com/capri/assistente/WhatsAppSender.kt)). Pela configuração, o Android só entrega a ele a tela do WhatsApp (`packageNames`); ele ignora tudo enquanto não há uma fila de envio pedida por voz e só procura o botão Enviar. Manda um contato por vez, confere que o botão sumiu e segue; quem falhar não trava os outros. Como apps de banco marcam como suspeito um app com acessibilidade ligada, o serviço só fica ligado durante o envio: com a permissão `WRITE_SECURE_SETTINGS` (concedida uma vez por `adb`) a Capri o liga e desliga sozinha, mexendo só na entrada dela na lista de serviços do Android; ele se desliga ao terminar e, se ninguém o usar, alguns segundos depois de ligado.
- **Function calling** com 9 ferramentas (ligação e mensagem no WhatsApp, mensagens do dia, pesquisa na web, lanterna, volume, timer, alarme, lista de tarefas) atrás de uma interface `AiProvider`. A busca na web do Groq (`browser_search`) vai na mesma chamada das funções, então uma pergunta que precisa de pesquisa custa uma chamada só; se o Groq recusar a mistura, ela cai sozinha para o modo de duas chamadas.
- **Feita para o plano gratuito** — distingue cota esgotada, servidor sobrecarregado, timeout e chave inválida; só troca para o modelo reserva em recusas rápidas (sem somar esperas), lê o `retry-after` do 429 para não fazer pedido nenhum enquanto a cota não volta e avisa em voz alta em quanto tempo ela volta. Modelo principal e reserva se escolhem numa lista nas configurações.
- **Comandos locais sem IA** (regex sobre o texto normalizado) para os pedidos mais comuns, entre eles "envie mensagem para as pessoas de hoje": resposta instantânea e sem gastar cota.
- **Ligações pelo WhatsApp sem API oficial** — localiza no `ContactsContract` as entradas de voz/vídeo que o WhatsApp cria em cada contato, com pontuação por nome e desambiguação por voz ("qual deles?").
- **Processamento de áudio próprio** — a fala do TTS é gerada em PCM e passa por modulação em anel, redução de bits e eco antes de tocar no `AudioTrack`.
- **Latência medida por etapa** (abrir o microfone, fala, silêncio, resposta da IA, início da voz) e registrada no histórico, para achar onde a resposta demora.
- **Sem dependências de terceiros** — HTTP com `HttpURLConnection`, JSON com `org.json` e interface montada em código.
- **CI/CD com GitHub Actions** — compila e publica o APK em [Releases](https://github.com/MatheusTogni/Capri/releases/latest) a cada push, numerando a versão pelo número da execução e publicando junto um `version.json`.
- **Atualização dentro do app** ([`Updater.kt`](app/src/main/java/com/capri/assistente/update/Updater.kt)) — ao abrir, a Capri compara o `version.json` da release com a versão instalada e, se houver uma nova, mostra um card no topo da tela. O APK só é baixado quando você toca em *Atualizar*, e a instalação usa o `PackageInstaller` do Android, sempre com a confirmação do sistema.

</details>

<details>
<summary><b>🗂️ Estrutura do código</b></summary>

<br>

Tudo fica em `app/src/main/java/com/capri/assistente/`:

| Arquivo | O que faz |
|---|---|
| `CapriService.kt` | a conversa: ouvir, pensar, falar; sobe só durante ela e cuida das perguntas pendentes ("qual deles?", "pode mandar?") |
| `assist/AssistantSession.kt` | serviço de assistente digital, sessão e barra "ouvindo" |
| `assist/RecognitionProxy.kt` | reconhecedor que repassa os pedidos ao do Google |
| `Ai.kt`, `Groq.kt`, `Brain.kt` | ferramentas e prompts, provedor Groq (cota e modelo reserva) e histórico da conversa |
| `Commands.kt` | comandos locais sem IA, despedida, "sim/não" e "pessoas de hoje", e a execução dos comandos |
| `Todo.kt` | lista de tarefas por voz |
| `WhatsApp.kt` | achar o contato e ligar pelo WhatsApp |
| `WhatsAppSender.kt`, `MessageStore.kt` | envio automático (acessibilidade) e contatos com mensagem pronta |
| `RoboVoice.kt`, `PhoneVoices.kt` | voz robótica e vozes do celular |
| `MainActivity.kt`, `SettingsActivity.kt` | telas principal e de configurações |
| `Neon.kt`, `NeonActivity.kt`, `CapriBarView.kt`, `GlitchView.kt` | paleta, peças visuais e efeitos |
| `Common.kt` | configurações (`Prefs`), histórico (`CapriBus`) e latência (`Timing`) |
| `update/Updater.kt` | atualização dentro do app |

</details>

## 🛠️ Compilando

Requer JDK 17 e Android SDK 35:

```bash
gradle assembleDebug
```

Ou faça um fork e deixe o GitHub Actions compilar ([`build.yml`](.github/workflows/build.yml)).

## 📄 Licença

[MIT](LICENSE) © 2026 Matheus Togni
