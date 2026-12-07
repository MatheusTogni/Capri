package com.capri.assistente

import android.Manifest
import android.accessibilityservice.AccessibilityService
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Uma mensagem da fila de envio. [id] > 0 é um contato cadastrado (marca "enviado hoje"); 0 é mensagem avulsa. */
data class SendJob(val id: Long, val name: String, val phone: String, val text: String)

/**
 * Manda mensagens pelo WhatsApp sem ninguém tocar em Enviar. O WhatsApp só deixa abrir a conversa com o texto
 * pronto (`wa.me/<número>?text=...`); o toque no botão Enviar é feito por este serviço de acessibilidade.
 *
 * Ele só fica ligado enquanto envia: apps de banco marcam como suspeito quem tem um serviço de acessibilidade
 * ligado. Com a permissão WRITE_SECURE_SETTINGS (concedida uma vez por adb) a Capri o liga quando o usuário
 * confirma o envio ([setEnabled]); sem ela, o usuário liga à mão. Nos dois casos ele se desliga ao terminar
 * e, se ninguém o usar logo depois de ligado, desliga sozinho.
 *
 * Limites de segurança: pela configuração (res/xml/whatsapp_sender.xml) o Android só entrega a ele a tela do
 * WhatsApp, e ele ignora tudo enquanto não há uma fila de envio pedida pelo usuário. Ele procura só o botão
 * Enviar: nunca lê nem guarda o conteúdo das conversas.
 *
 * Um contato por vez: abre a conversa, espera o botão Enviar, toca nele, confere que ele sumiu e passa ao próximo.
 * Se um contato falhar (número sem WhatsApp, tela diferente...), segue com os outros e avisa no fim.
 */
class WhatsAppSendService : AccessibilityService() {

    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<SendJob>()
    private var current: SendJob? = null
    private var pkg = "" // WhatsApp em uso nesta fila
    private var clicked = false // já tocou em Enviar neste contato
    private var clicks = 0
    private var token = 0 // muda a cada etapa: avisos de tempo de uma etapa anterior são ignorados
    private var total = 0
    private val sent = mutableListOf<String>()
    private val failed = mutableListOf<String>()

    /** Há mensagens sendo enviadas. */
    private val busy get() = current != null || queue.isNotEmpty()

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        CapriBus.init(this)
        // ligado e sem fila: não deixa a acessibilidade ligada à toa (a Capri liga e enfileira em poucos segundos;
        // quem ligou à mão tem mais tempo para voltar e pedir o envio)
        main.postDelayed({ if (!busy) turnOff() }, if (canToggle(this)) IDLE_AUTO_MS else IDLE_MANUAL_MS)
    }

    override fun onInterrupt() {}

    override fun onUnbind(intent: Intent?): Boolean {
        release()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        release()
        super.onDestroy()
    }

    private fun release() {
        main.removeCallbacksAndMessages(null)
        queue.clear()
        current = null
        token++
        if (instance === this) instance = null
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val job = current ?: return
        if (clicked || event?.packageName?.toString() != pkg) return
        trySend(job)
    }

    // ---------- fila ----------

    private fun begin(jobs: List<SendJob>) {
        queue.clear()
        queue.addAll(jobs)
        total = jobs.size
        sent.clear()
        failed.clear()
        next()
    }

    private fun next() {
        val job = queue.removeFirstOrNull()
        current = job
        clicked = false
        clicks = 0
        val my = ++token
        if (job == null) { report(); return }
        val p = WhatsApp.installedPackage(this)
        if (p == null) { finishJob(job, false); return }
        pkg = p
        if (!open(job, p)) { finishJob(job, false); return }
        // não apareceu o botão Enviar a tempo (número sem WhatsApp, tela diferente...): desiste deste contato
        main.postDelayed({ if (my == token) finishJob(job, false) }, JOB_TIMEOUT_MS)
        main.postDelayed({ poll(my) }, POLL_MS)
    }

    private fun open(job: SendJob, p: String): Boolean = try {
        val uri = Uri.parse("https://wa.me/${job.phone}?text=${Uri.encode(job.text)}")
        startActivity(Intent(Intent.ACTION_VIEW, uri).setPackage(p).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        CapriBus.log("❌ Não consegui abrir o WhatsApp: ${e.message}")
        false
    }

    /** Além dos eventos de tela, olha de tempos em tempos: um evento perdido não pode travar a fila. */
    private fun poll(my: Int) {
        if (my != token) return
        current?.let { if (!clicked) trySend(it) }
        main.postDelayed({ poll(my) }, POLL_MS)
    }

    private fun trySend(job: SendJob) {
        if (clicked) return
        val button = findSend() ?: return
        if (!clickNode(button)) return
        clicked = true
        clicks++
        val my = ++token
        main.postDelayed({ verify(job, my) }, VERIFY_MS)
    }

    /** O botão Enviar já sumiu (ou virou o microfone)? Então a mensagem saiu. */
    private fun verify(job: SendJob, my: Int) {
        if (my != token) return
        val inWhatsApp = rootInActiveWindow?.packageName?.toString() == pkg
        val button = if (inWhatsApp) findSend() else null
        when {
            !inWhatsApp -> finishJob(job, false) // saiu do WhatsApp antes de dar para confirmar
            button == null -> finishJob(job, true)
            clicks < MAX_CLICKS && clickNode(button) -> {
                clicks++
                val again = ++token
                main.postDelayed({ verify(job, again) }, VERIFY_MS)
            }
            else -> finishJob(job, false)
        }
    }

    private fun finishJob(job: SendJob, ok: Boolean) {
        token++
        clicked = true // até o próximo contato começar, nada mais é enviado por este (nem se o botão aparecer atrasado)
        if (ok) {
            sent += job.name
            if (job.id > 0) MessageStore(this).markSent(job.id)
        } else {
            failed += job.name
        }
        CapriBus.log(if (ok) "✉️ Mensagem enviada para ${job.name}" else "⚠️ Não consegui enviar para ${job.name}")
        main.postDelayed({ next() }, BETWEEN_MS)
    }

    // ---------- tela do WhatsApp ----------

    /** O botão Enviar da conversa (só aparece com texto na caixa, que é o que o link deixa pronto). */
    private fun findSend(): AccessibilityNodeInfo? {
        val root = rootInActiveWindow ?: return null
        if (root.packageName?.toString() != pkg) return null
        try {
            root.findAccessibilityNodeInfosByViewId("$pkg:id/send").firstOrNull { it.isVisibleToUser }?.let { return it }
            // plano B, se o WhatsApp trocar o id: pela descrição do botão
            for (label in SEND_LABELS) {
                root.findAccessibilityNodeInfosByText(label).firstOrNull { n ->
                    n.isVisibleToUser && n.contentDescription?.toString()?.trim().equals(label, ignoreCase = true)
                }?.let { return it }
            }
        } catch (_: Exception) {}
        return null
    }

    /** Toca no nó ou, se ele não for clicável, no pai mais próximo que for. */
    private fun clickNode(n: AccessibilityNodeInfo): Boolean {
        var node: AccessibilityNodeInfo? = n
        var hops = 0
        while (node != null && hops < 4) {
            if (node.isClickable) return node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            node = node.parent
            hops++
        }
        return false
    }

    // ---------- resultado ----------

    private fun report() {
        val text = when {
            failed.isEmpty() && total == 1 -> "Mensagem enviada para ${sent[0]}."
            failed.isEmpty() -> "Enviei as $total mensagens."
            else -> "Enviei ${sent.size} de $total. Não consegui: ${spokenList(failed)}."
        }
        CapriBus.log("✉️ $text")
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Mensagens enviadas", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(NOTIF_ID, Notification.Builder(this, CHANNEL)
            .setContentTitle("Capri")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.ic_dialog_email)
            .setAutoCancel(true)
            .setContentIntent(open)
            .build())
        turnOff() // acabou: a acessibilidade não fica ligada até o próximo envio
    }

    /** Desliga este serviço nas configurações de acessibilidade (o Android o desconecta em seguida). */
    private fun turnOff() {
        if (instance === this) instance = null // quem pedir um envio agora liga um serviço novo, não este
        try { disableSelf() } catch (_: Exception) {}
    }

    companion object {
        /** O serviço, enquanto o usuário o mantém ligado nas configurações de acessibilidade. */
        @Volatile var instance: WhatsAppSendService? = null
            private set

        /** Há mensagens sendo enviadas agora. */
        val isBusy: Boolean get() = instance?.busy == true

        /** Ligado nas configurações do Android (ainda pode não ter conectado). */
        fun isEnabled(ctx: Context): Boolean {
            val enabled = Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?: return false
            val me = ComponentName(ctx, WhatsAppSendService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == me }
        }

        /** A Capri pode ligar e desligar o serviço sozinha? Só com WRITE_SECURE_SETTINGS (adb shell pm grant). */
        fun canToggle(ctx: Context): Boolean =
            ctx.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) == PackageManager.PERMISSION_GRANTED

        /**
         * Liga ou desliga o serviço nas configurações de acessibilidade, mexendo só nele (os outros serviços
         * que o usuário usa continuam como estão). False se não pode ou se falhou.
         */
        fun setEnabled(ctx: Context, on: Boolean): Boolean {
            if (!canToggle(ctx)) return false
            return try {
                val me = ComponentName(ctx, WhatsAppSendService::class.java)
                val others = (Settings.Secure.getString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: "")
                    .split(':').filter { it.isNotBlank() && ComponentName.unflattenFromString(it) != me }
                val next = if (on) others + me.flattenToString() else others
                Settings.Secure.putString(ctx.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, next.joinToString(":"))
                // ligando, o Android só olha a lista com isto em 1; desligando o último serviço, volta a 0
                if (on) Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
                else if (next.isEmpty()) Settings.Secure.putInt(ctx.contentResolver, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
                true
            } catch (e: Exception) {
                CapriBus.log("❌ Não consegui ${if (on) "ligar" else "desligar"} o envio automático: ${e.message}")
                false
            }
        }

        /** Começa a enviar. False se o serviço não está conectado ou já está enviando. */
        fun enqueue(jobs: List<SendJob>): Boolean {
            val s = instance ?: return false
            if (jobs.isEmpty() || s.busy) return false
            s.begin(jobs)
            return true
        }

        private val SEND_LABELS = listOf("Enviar", "Send")
        private const val CHANNEL = "capri_envio"
        private const val NOTIF_ID = 2
        private const val JOB_TIMEOUT_MS = 20_000L // abrir o WhatsApp do zero pode demorar
        private const val POLL_MS = 700L
        private const val VERIFY_MS = 1_500L
        private const val BETWEEN_MS = 1_200L
        private const val MAX_CLICKS = 2
        private const val IDLE_AUTO_MS = 20_000L // ligado pela Capri: o envio é pedido logo em seguida
        private const val IDLE_MANUAL_MS = 180_000L // ligado à mão: dá tempo de voltar e pedir
    }
}
