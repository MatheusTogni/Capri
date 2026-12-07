package com.capri.assistente

import android.Manifest
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.ContactsContract
import android.provider.Settings
import android.speech.tts.TextToSpeech
import android.speech.tts.Voice
import android.text.InputType
import android.text.method.PasswordTransformationMethod
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

/** Tela de configurações, aberta pela engrenagem da tela principal. */
class SettingsActivity : NeonActivity() {

    private lateinit var prefs: Prefs
    private var tts: TextToSpeech? = null // só para listar e testar as vozes
    private var ttsReady = false
    private var voices: List<Voice> = emptyList()
    private var selectedVoice = ""
    private lateinit var voicePicker: TextView
    private var groqModel = "" // modelos do Groq escolhidos na tela (salvos no "Salvar configurações")
    private var groqBackup = ""
    private lateinit var modelPicker: TextView
    private lateinit var backupPicker: TextView
    private var speaker: RoboSpeaker? = null
    private var fx = RoboFx.CAPRI // ajustes da voz robótica na tela (salvos no "Salvar configurações")
    private var volume = 70 // volume da Capri na tela (idem)
    private val fxRefresh = mutableListOf<() -> Unit>() // redesenha as barras depois do "Restaurar"
    private lateinit var permsHeader: Button
    private lateinit var permsBox: LinearLayout
    private lateinit var assistBox: LinearLayout
    private lateinit var msgBox: LinearLayout
    private lateinit var msgStore: MessageStore
    private var permsOpen = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        msgStore = MessageStore(this)
        applyWindowColors()

        val pad = dp(16)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad * 2)
        }

        // ---- topo: título + voltar ----
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(section("Configurações").apply { setPadding(0, 0, 0, 0) },
                LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(neonButton("✕ Fechar", Neon.MUTED).apply {
                textSize = 12f
                setOnClickListener { finish() }
            }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(42)))
        })

        root.addView(label("Chave da API do Groq"))
        val groqInput = input().apply {
            setText(prefs.groqKey)
            hint = "Cole aqui a chave do console.groq.com"
            isSingleLine = true
            // inputType/transformação depois do isSingleLine, senão a chave aparece em texto puro
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            transformationMethod = PasswordTransformationMethod.getInstance()
            typeface = Typeface.MONOSPACE
        }
        root.addView(groqInput, blockParams(dp(6)))
        root.addView(mono(11f, Neon.MUTED).apply {
            text = "Use a conta no plano grátis. Quando a cota acaba, o Groq só recusa os pedidos e a Capri para de " +
                "responder perguntas até a cota voltar (lanterna, volume, timer e lista continuam funcionando)."
            setPadding(0, dp(4), 0, 0)
        })

        root.addView(label("Modelo principal"))
        groqModel = prefs.groqModel
        modelPicker = choiceBox {
            pickGroq("Modelo principal", groqModel, allowNone = false) { groqModel = it; refreshGroqPickers() }
        }
        root.addView(modelPicker, blockParams(dp(6)))

        root.addView(label("Modelo reserva (responde quando o principal recusa)"))
        groqBackup = prefs.groqBackup
        backupPicker = choiceBox {
            pickGroq("Modelo reserva", groqBackup, allowNone = true) { groqBackup = it; refreshGroqPickers() }
        }
        root.addView(backupPicker, blockParams(dp(6)))
        refreshGroqPickers()

        root.addView(label("Voz da Capri"))
        selectedVoice = prefs.voice
        voicePicker = TextView(this).apply {
            textSize = 15f
            setTextColor(Neon.TEXT)
            background = CutDrawable(Neon.PANEL, Neon.PURPLE, dp(1).toFloat(), dp(8).toFloat())
            setPadding(dp(12), dp(12), dp(12), dp(12))
            setOnClickListener { pickVoice() }
        }
        val testButton = neonButton("▶ Testar", Neon.CYAN).apply {
            textSize = 12f
            setOnClickListener { testVoice() }
        }
        root.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(voicePicker, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
            addView(testButton, LinearLayout.LayoutParams(WRAP_CONTENT, dp(46)).apply { marginStart = dp(8) })
        }, blockParams(dp(6)))
        root.addView(neonButton("⬇ Baixar mais vozes", Neon.PURPLE).apply {
            textSize = 12f
            setOnClickListener { PhoneVoices.openDownload(this@SettingsActivity, tts?.defaultEngine) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { topMargin = dp(8) })
        refreshVoice()
        tts = TextToSpeech(this) { st ->
            if (st == TextToSpeech.SUCCESS) {
                ttsReady = true
                tts?.let { speaker = RoboSpeaker(this, it) }
            }
            refreshVoice()
        }

        // ---- volume próprio + voz robótica: ajusta ouvindo no "Testar" ----
        volume = prefs.volume
        root.addView(slider("Volume da Capri (independente do celular)", 0..100, { volume }) { volume = it },
            blockParams(dp(12)))
        fx = prefs.robo
        root.addView(fxSlider("Tom", 50..200, { it.pitch }) { f, v -> f.copy(pitch = v) },
            blockParams(dp(12)))
        root.addView(fxSlider("Velocidade", 50..200, { it.rate }) { f, v -> f.copy(rate = v) },
            blockParams(dp(4)))
        root.addView(fxSlider("Metálico", 0..100, { it.metal }) { f, v -> f.copy(metal = v) },
            blockParams(dp(4)))
        root.addView(fxSlider("Digital", 0..100, { it.digital }) { f, v -> f.copy(digital = v) },
            blockParams(dp(4)))
        root.addView(fxSlider("Eco sintético", 0..100, { it.echo }) { f, v -> f.copy(echo = v) },
            blockParams(dp(4)))
        root.addView(neonButton("↺ Restaurar padrão Capri", Neon.MUTED).apply {
            textSize = 12f
            setOnClickListener { fx = RoboFx.CAPRI; fxRefresh.forEach { it() } }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { topMargin = dp(8) })

        root.addView(label("Conversa"))
        var conversation = prefs.conversationMode
        root.addView(toggle("Modo conversa (ouvir de novo após responder)", conversation) { conversation = it },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })
        var greetOn = prefs.greetOn
        root.addView(toggle("Responder ao ser ativada (no lugar do bipe)", greetOn) { greetOn = it },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { topMargin = dp(8) })
        root.addView(label("Frases de resposta (uma por linha; sorteia uma a cada chamada)"))
        val greetInput = input().apply {
            setText(prefs.greetings)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
        }
        root.addView(greetInput, blockParams(dp(6)))
        root.addView(neonButton("↺ Frases padrão", Neon.MUTED).apply {
            textSize = 12f
            setOnClickListener { greetInput.setText(Prefs.DEFAULT_GREETINGS) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { topMargin = dp(8) })

        root.addView(label("Frases de despedida (quando você diz \"valeu\", \"tchau\"...; uma por linha, sorteia uma; vazio = sai sem falar)"))
        val farewellInput = input().apply {
            setText(prefs.farewells)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
        }
        root.addView(farewellInput, blockParams(dp(6)))
        root.addView(neonButton("↺ Despedidas padrão", Neon.MUTED).apply {
            textSize = 12f
            setOnClickListener { farewellInput.setText(Prefs.DEFAULT_FAREWELLS) }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { topMargin = dp(8) })

        root.addView(label("Visual"))
        var glitchFx = prefs.glitchFx
        root.addView(toggle("Efeito cyberpunk (glitch) na entrada, ao chamar a Capri", glitchFx) { glitchFx = it },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })

        root.addView(label("Histórico"))
        var debugLogs = prefs.debugLogs
        root.addView(toggle("Mostrar logs de debug", debugLogs) { debugLogs = it },
            LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })

        root.addView(neonButton("Salvar configurações", Neon.GREEN).apply {
            setOnClickListener {
                prefs.groqKey = groqInput.text.toString()
                prefs.groqModel = groqModel
                prefs.groqBackup = groqBackup
                prefs.voice = selectedVoice
                prefs.robo = fx
                prefs.volume = volume
                prefs.conversationMode = conversation
                prefs.greetOn = greetOn
                prefs.greetings = greetInput.text.toString()
                prefs.farewells = farewellInput.text.toString()
                prefs.glitchFx = glitchFx
                prefs.debugLogs = debugLogs
                Toast.makeText(this@SettingsActivity, "Salvo!", Toast.LENGTH_SHORT).show()
                finish()
            }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { topMargin = dp(18) })

        // ---- mensagens do dia: contatos com mensagem pronta e dia(s) da semana (salvos na hora, sem o "Salvar") ----
        root.addView(label("Mensagens do dia"))
        root.addView(mono(11f, Neon.MUTED).apply {
            text = "Cadastre contatos com uma mensagem pronta e os dias da semana. Depois diga \"envie mensagem para as " +
                "pessoas de hoje\" e a Capri manda sozinha, sem você tocar em Enviar. Precisa do envio automático " +
                "(acessibilidade), em Permissões, mais abaixo."
            setPadding(0, dp(4), 0, 0)
        })
        msgBox = panel(Neon.GREEN)
        root.addView(msgBox, blockParams(dp(6)))
        root.addView(neonButton("+ Adicionar contato", Neon.GREEN).apply {
            textSize = 12f
            setOnClickListener { pickMessageContact() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { topMargin = dp(8) })
        refreshMessages()

        // ---- botão de ligar: a Capri como assistente do celular ----
        root.addView(label("Botão de ligar"))
        assistBox = panel(Neon.CYAN)
        root.addView(assistBox, blockParams(dp(6)))

        // ---- permissões: lista que abre e fecha, com o que está OK e o que falta ----
        root.addView(label("Permissões"))
        permsHeader = neonButton("", Neon.GREEN).apply {
            isAllCaps = false
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(14), 0, dp(14), 0)
            setOnClickListener { permsOpen = !permsOpen; refreshPerms() }
        }
        root.addView(permsHeader, LinearLayout.LayoutParams(MATCH_PARENT, dp(48)).apply { topMargin = dp(6) })
        permsBox = panel(Neon.PURPLE)
        root.addView(permsBox, blockParams(dp(6)))
        // começa aberta se faltar alguma, para ninguém deixar passar
        permsOpen = perms().any { !granted(it) }

        setContentView(ScrollView(this).apply {
            setBackgroundColor(Neon.BG)
            isFillViewport = true
            addView(root)
        })
    }

    override fun onResume() {
        super.onResume()
        // atualiza ao voltar da tela de permissão do Android (ou de baixar vozes)
        refreshPerms()
        refreshVoice()
        refreshAssist()
    }

    private fun refreshAssist() {
        val on = isAssistant()
        assistBox.removeAllViews()
        assistBox.addView(mono(14f, if (on) Neon.GREEN else Neon.YELLOW).apply {
            text = if (on) "✓  A Capri é o assistente do celular" else "⚠  A Capri ainda não é o assistente do celular"
        })
        assistBox.addView(mono(11f, Neon.MUTED).apply {
            text = "A Capri só acorda pelo botão de ligar: segure-o para chamá-la. O microfone só abre nessa hora. " +
                "Em \"App de assistente digital\", escolha a Capri."
            setPadding(0, dp(4), 0, 0)
        })
        assistBox.addView(neonButton(if (on) "Trocar de assistente" else "Escolher a Capri", Neon.CYAN).apply {
            textSize = 12f
            setOnClickListener { openAssistantPicker() }
        }, LinearLayout.LayoutParams(MATCH_PARENT, dp(44)).apply { topMargin = dp(10) })
    }

    // ---------- mensagens do dia ----------

    private fun refreshMessages() {
        msgBox.removeAllViews()
        val list = msgStore.all()
        if (list.isEmpty()) {
            msgBox.addView(mono(12f, Neon.MUTED).apply { text = "Nenhum contato cadastrado." })
            return
        }
        list.forEachIndexed { i, m ->
            msgBox.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                addView(mono(14f, Neon.GREEN).apply { text = m.name })
                addView(mono(11f, Neon.CYAN).apply {
                    text = Weekdays.label(m.days)
                    setPadding(0, dp(2), 0, 0)
                })
                addView(mono(11f, Neon.MUTED).apply {
                    text = m.text.replace('\n', ' ').take(70) + if (m.text.length > 70) "…" else ""
                    setPadding(0, dp(2), 0, 0)
                })
                setOnClickListener { editMessage(m) }
            }, blockParams(if (i == 0) 0 else dp(12)))
        }
    }

    /** Abre a agenda do celular; o contato escolhido volta em [onActivityResult] e o diálogo de edição abre. */
    private fun pickMessageContact() {
        try {
            startActivityForResult(Intent(Intent.ACTION_PICK, ContactsContract.CommonDataKinds.Phone.CONTENT_URI), REQ_PICK)
        } catch (_: Exception) {
            Toast.makeText(this, "Não consegui abrir a agenda do celular.", Toast.LENGTH_LONG).show()
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_PICK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        var name = ""
        var number = ""
        try {
            contentResolver.query(
                uri,
                arrayOf(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME, ContactsContract.CommonDataKinds.Phone.NUMBER),
                null, null, null
            )?.use { c ->
                if (c.moveToFirst()) { name = c.getString(0).orEmpty(); number = c.getString(1).orEmpty() }
            }
        } catch (_: Exception) {}
        val phone = toWaNumber(number)
        if (name.isBlank() || phone.length < 10) {
            Toast.makeText(this, "Esse contato não tem um número válido.", Toast.LENGTH_LONG).show()
            return
        }
        editMessage(ScheduledMessage(0, name, phone, "", 0))
    }

    /** Diálogo do contato: dias da semana e mensagem. Salva na hora; id 0 = contato novo. */
    private fun editMessage(m: ScheduledMessage) {
        var days = m.days
        val dayButtons = Weekdays.SHORT.mapIndexed { i, label ->
            neonButton(label, Neon.MUTED).apply {
                textSize = 10f
                letterSpacing = 0f
                minWidth = 0
                minimumWidth = 0
                setPadding(0, 0, 0, 0)
                val paint = { val on = days and (1 shl i) != 0; styleButton(this, if (on) Neon.GREEN else Neon.MUTED, filled = on) }
                paint()
                setOnClickListener { days = days xor (1 shl i); paint() }
            }
        }
        val daysRow = LinearLayout(this).apply {
            dayButtons.forEach { addView(it, LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(3) }) }
        }
        val textInput = input().apply {
            setText(m.text)
            hint = "A mensagem que a Capri vai mandar"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            isSingleLine = false
            minLines = 3
            gravity = Gravity.TOP or Gravity.START
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(mono(11f, Neon.MUTED).apply { text = "DIAS DA SEMANA" })
            addView(daysRow, blockParams(dp(6)))
            addView(mono(11f, Neon.MUTED).apply { text = "MENSAGEM"; setPadding(0, dp(14), 0, 0) })
            addView(textInput, blockParams(dp(6)))
        }
        val builder = AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(m.name)
            .setView(ScrollView(this).apply { addView(content) })
            .setPositiveButton("Salvar", null) // o clique é ligado abaixo, para o diálogo não fechar com dados faltando
            .setNegativeButton("Cancelar", null)
        if (m.id != 0L) builder.setNeutralButton("Remover", null)
        val dialog = builder.create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val text = textInput.text.toString().trim()
            when {
                days == 0 -> Toast.makeText(this, "Marque pelo menos um dia.", Toast.LENGTH_SHORT).show()
                text.isBlank() -> Toast.makeText(this, "Escreva a mensagem.", Toast.LENGTH_SHORT).show()
                else -> { msgStore.save(m.copy(text = text, days = days)); refreshMessages(); dialog.dismiss() }
            }
        }
        if (m.id != 0L) {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                msgStore.remove(m.id)
                refreshMessages()
                dialog.dismiss()
            }
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERM) return
        val p = permissions.firstOrNull() ?: return
        // negada sem poder perguntar de novo ("não perguntar novamente"): só dá para liberar na tela do app
        if (checkSelfPermission(p) != PackageManager.PERMISSION_GRANTED && !shouldShowRequestPermissionRationale(p)) {
            Toast.makeText(this, "Libere em Permissões, na tela do aplicativo.", Toast.LENGTH_LONG).show()
            openScreen(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        }
        refreshPerms()
    }

    /**
     * Uma permissão da lista. [runtime] é pedida pela janelinha do Android;
     * as especiais ([check] + [screen]) só se liberam numa tela de configurações do sistema.
     */
    private class Perm(
        val title: String,
        val why: String,
        val runtime: String? = null,
        val check: (() -> Boolean)? = null,
        val screen: (() -> Intent)? = null,
        val fallback: (() -> Intent)? = null, // se o celular não tiver a [screen]
    )

    private fun perms(): List<Perm> = buildList {
        add(Perm("Microfone", "Ouvir o que você fala depois de apertar o botão de ligar.",
            runtime = Manifest.permission.RECORD_AUDIO))
        add(Perm("Contatos", "Achar o contato para ligar pelo WhatsApp.",
            runtime = Manifest.permission.READ_CONTACTS))
        add(Perm("Ligações", "Abrir a chamada no WhatsApp.",
            runtime = Manifest.permission.CALL_PHONE))
        if (Build.VERSION.SDK_INT >= 33) {
            add(Perm("Notificações", "O aviso que o Android exige enquanto a Capri conversa com você.",
                runtime = Manifest.permission.POST_NOTIFICATIONS))
        }
        // sem isso o Android bloqueia abrir o WhatsApp ou o relógio quando o app não está aberto
        add(Perm("Aparecer sobre outros apps", "Abrir o WhatsApp ou o relógio quando o app não está aberto.",
            check = { Settings.canDrawOverlays(this@SettingsActivity) },
            screen = { Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")) }))
        // Toca em Enviar no WhatsApp. Apps de banco marcam a Capri como suspeita com a acessibilidade ligada, então o
        // ideal é ela ficar desligada e a Capri ligar só durante o envio: isso exige a permissão especial (por adb).
        // Sem ela, vale o serviço ligado à mão (no Android 13+: Informações do app > ⋮ > Permitir configurações restritas).
        add(Perm("Envio automático (acessibilidade)",
            "Tocar em Enviar no WhatsApp. Só age no WhatsApp, durante um envio, e não lê conversas. Apps de banco estranham " +
                "a acessibilidade ligada: para a Capri ligá-la só ao enviar, rode uma vez no PC:\n" +
                "adb shell pm grant $packageName android.permission.WRITE_SECURE_SETTINGS\n" +
                "Sem isso, ligue-a à mão antes de cada envio (ela se desliga sozinha ao terminar).",
            check = { WhatsAppSendService.canToggle(this@SettingsActivity) || WhatsAppSendService.isEnabled(this@SettingsActivity) },
            screen = { Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS) }))
    }

    private fun granted(p: Perm): Boolean =
        p.runtime?.let { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } ?: p.check!!()

    private fun request(p: Perm) {
        if (p.runtime != null) requestPermissions(arrayOf(p.runtime), REQ_PERM)
        else openScreen(p.screen!!(), p.fallback?.invoke())
    }

    /** Redesenha o cabeçalho (X/Y OK) e, se estiver aberta, as linhas de cada permissão. */
    private fun refreshPerms() {
        val list = perms()
        val ok = list.count { granted(it) }
        val allOk = ok == list.size
        permsHeader.text = "${if (permsOpen) "▾" else "▸"}  ${if (allOk) "✓" else "⚠"}  $ok de ${list.size} liberadas"
        styleButton(permsHeader, if (allOk) Neon.GREEN else Neon.YELLOW, filled = false)

        permsBox.removeAllViews()
        permsBox.visibility = if (permsOpen) View.VISIBLE else View.GONE
        if (!permsOpen) return
        list.forEachIndexed { i, p ->
            val on = granted(p)
            permsBox.addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(LinearLayout(this@SettingsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    addView(mono(14f, if (on) Neon.GREEN else Neon.RED).apply {
                        text = (if (on) "✓  " else "✕  ") + p.title
                    })
                    addView(mono(11f, Neon.MUTED).apply {
                        text = p.why
                        setPadding(0, dp(2), 0, 0)
                    })
                }, LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f))
                if (!on) {
                    addView(neonButton("Liberar", Neon.YELLOW).apply {
                        textSize = 11f
                        setOnClickListener { request(p) }
                    }, LinearLayout.LayoutParams(WRAP_CONTENT, dp(40)).apply { marginStart = dp(8) })
                }
            }, blockParams(if (i == 0) 0 else dp(12)))
        }
    }

    override fun onDestroy() {
        speaker?.stop()
        try { tts?.stop(); tts?.shutdown() } catch (_: Exception) {}
        super.onDestroy()
    }

    /** Botão liga/desliga: verde com ◉ quando ligado, apagado com ○ quando desligado. */
    private fun toggle(title: String, initial: Boolean, onChange: (Boolean) -> Unit): Button {
        var on = initial
        return neonButton("", Neon.GREEN).apply {
            isAllCaps = false
            textSize = 13f
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            setPadding(dp(14), 0, dp(14), 0)
            fun refresh() {
                text = (if (on) "◉  " else "○  ") + title
                styleButton(this, if (on) Neon.GREEN else Neon.MUTED, filled = false)
            }
            refresh()
            setOnClickListener { on = !on; refresh(); onChange(on) }
        }
    }

    /** Relê as vozes instaladas (podem ter sido baixadas agora) e atualiza o texto do seletor. */
    private fun refreshVoice() {
        val t = tts
        voices = if (ttsReady && t != null) PhoneVoices.list(t) else emptyList()
        val name = if (!ttsReady && selectedVoice.isNotBlank()) "Carregando vozes..."
                   else PhoneVoices.label(selectedVoice, voices)
        voicePicker.text = "$name   ▾"
    }

    private fun pickVoice() {
        if (!ttsReady) { Toast.makeText(this, "Ainda carregando as vozes do celular...", Toast.LENGTH_SHORT).show(); return }
        val values = listOf("") + voices.map { it.name }
        val labels = values.map { PhoneVoices.label(it, voices) }.toTypedArray()
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("Voz da Capri")
            .setSingleChoiceItems(labels, values.indexOf(selectedVoice).coerceAtLeast(0)) { d, i ->
                selectedVoice = values[i]
                refreshVoice()
                d.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Caixa clicável, com o visual do seletor de voz, que abre uma lista. */
    private fun choiceBox(onClick: () -> Unit) = TextView(this).apply {
        textSize = 15f
        setTextColor(Neon.TEXT)
        background = CutDrawable(Neon.PANEL, Neon.PURPLE, dp(1).toFloat(), dp(8).toFloat())
        setPadding(dp(12), dp(12), dp(12), dp(12))
        setOnClickListener { onClick() }
    }

    private fun groqLabel(id: String): String =
        if (id.isBlank()) "Nenhum (sem reserva)" else Groq.CHOICES.firstOrNull { it.first == id }?.second ?: id

    private fun refreshGroqPickers() {
        modelPicker.text = "${groqLabel(groqModel)}   ▾"
        backupPicker.text = "${groqLabel(groqBackup)}   ▾"
    }

    /** Lista dos modelos do Groq; [allowNone] acrescenta "Nenhum" (para a reserva). */
    private fun pickGroq(title: String, current: String, allowNone: Boolean, onPick: (String) -> Unit) {
        val ids = buildList {
            Groq.CHOICES.forEach { add(it.first) }
            if (allowNone) add("")
        }
        AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle(title)
            .setSingleChoiceItems(ids.map { groqLabel(it) }.toTypedArray(), ids.indexOf(current).coerceAtLeast(0)) { d, i ->
                onPick(ids[i])
                d.dismiss()
            }
            .setNegativeButton("Cancelar", null)
            .show()
    }

    /** Fala uma frase curta com a voz escolhida (mesmo sem salvar). */
    private fun testVoice() {
        val t = tts
        if (!ttsReady || t == null) { Toast.makeText(this, "Ainda carregando as vozes do celular...", Toast.LENGTH_SHORT).show(); return }
        PhoneVoices.apply(t, selectedVoice)
        speaker?.speak(TEST_PHRASE, fx, volume)
    }

    /** Barra de um ajuste da voz robótica: mexer nela muda [fx] (o "Testar" já usa). */
    private fun fxSlider(title: String, range: IntRange, get: (RoboFx) -> Int, set: (RoboFx, Int) -> RoboFx): View =
        slider(title, range, { get(fx) }) { fx = set(fx, it) }

    /** "Metálico · 35%" com a barra embaixo. [value] é relido no "Restaurar". */
    private fun slider(title: String, range: IntRange, value: () -> Int, onChange: (Int) -> Unit): View {
        val text = mono(12f, Neon.TEXT)
        val bar = SeekBar(this).apply {
            max = range.last - range.first
            progressTintList = ColorStateList.valueOf(Neon.CYAN)
            thumbTintList = ColorStateList.valueOf(Neon.CYAN)
            progressBackgroundTintList = ColorStateList.valueOf(Neon.MUTED)
        }
        fun refresh() {
            text.text = "$title · ${value()}%"
            bar.progress = value() - range.first
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(s: SeekBar, p: Int, fromUser: Boolean) {
                if (!fromUser) return
                onChange(p + range.first)
                text.text = "$title · ${value()}%"
            }
            override fun onStartTrackingTouch(s: SeekBar) {}
            override fun onStopTrackingTouch(s: SeekBar) {}
        })
        refresh()
        fxRefresh.add { refresh() }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text)
            addView(bar, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    companion object {
        // tem a palavra de ativação: se a Capri estiver ligada, o teste pode ativá-la
        private const val TEST_PHRASE = "Oi! Eu sou a Capri."
        private const val REQ_PERM = 7
        private const val REQ_PICK = 8
    }
}
