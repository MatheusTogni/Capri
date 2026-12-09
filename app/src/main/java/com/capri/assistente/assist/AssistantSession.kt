package com.capri.assistente.assist

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import com.capri.assistente.AgendaPanelView
import com.capri.assistente.CapriBarView
import com.capri.assistente.CapriBus
import com.capri.assistente.CapriService
import com.capri.assistente.CapriSpriteView
import com.capri.assistente.GlitchView
import com.capri.assistente.Pose
import com.capri.assistente.Prefs

/**
 * É isto que faz a Capri aparecer em "App de assistente digital". Escolhida lá, o botão de ligar
 * (segurar) chama a [CapriSession]: o microfone só abre nessa hora.
 * A classe em si não precisa fazer nada; o Android a mantém ligada e abre a sessão quando o botão é apertado.
 */
class CapriInteractionService : VoiceInteractionService()

/** O Android pede uma sessão nova a cada vez que o assistente é chamado. */
class CapriSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession = CapriSession(this)
}

/**
 * Uma chamada pelo botão de ligar. A sessão mostra a Capri de corpo inteiro (na pose que o serviço pedir), a
 * barrinha "ouvindo" e, quando pedida, a agenda (a janela mantém o app em primeiro plano, que é o que libera o
 * microfone), e acorda o [CapriService], que faz o resto: ouvir a pergunta, responder e desligar sozinho.
 * Com a agenda aberta, a janela fica depois do fim da conversa: tocar na barrinha faz a Capri ouvir de novo.
 */
class CapriSession(ctx: Context) : VoiceInteractionSession(ctx) {

    private val main = Handler(Looper.getMainLooper())
    private var bar: CapriBarView? = null
    private var glitch: GlitchView? = null
    private var sprite: CapriSpriteView? = null
    private var panel: AgendaPanelView? = null
    private var bodyOn = true
    private var seenBar = false // a barra já apareceu; quando sumir, a conversa acabou
    private val barListener: () -> Unit = { update() }
    private val poseListener: () -> Unit = { if (bodyOn) sprite?.show(CapriBus.pose) }
    private val agendaListener: () -> Unit = { showAgenda() }
    private val giveUp = Runnable { if (!CapriBus.barVisible && !seenBar) hide() } // o serviço não acordou

    override fun onCreateContentView(): View {
        val d = context.resources.displayMetrics.density
        val screen = context.resources.displayMetrics
        val g = GlitchView(context).also { glitch = it }
        val s = CapriSpriteView(context).also { sprite = it }
        val p = AgendaPanelView(context).also { panel = it; it.visibility = View.GONE }
        val b = CapriBarView(context).also { bar = it; it.setStatus(WAKING) }
        // com a agenda aberta, tocar na barrinha (depois do fim da conversa) faz a Capri ouvir de novo
        b.setOnClickListener { if (CapriBus.agenda != null) wake() }
        return FrameLayout(context).apply {
            // o efeito cobre a tela toda; o mínimo evita a janela encolher até a altura da barra
            minimumHeight = screen.heightPixels
            addView(g, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(s, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(p, FrameLayout.LayoutParams((screen.widthPixels * 0.62f).toInt(), WRAP_CONTENT, Gravity.BOTTOM or Gravity.END).apply {
                setMargins(0, 0, (12 * d).toInt(), (120 * d).toInt())
            })
            addView(b, FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply {
                setMargins((16 * d).toInt(), 0, (16 * d).toInt(), (48 * d).toInt())
            })
            // os pés da Capri ficam no topo da barrinha; o painel vai do topo da barrinha até quase o topo da tela
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                val floor = b.top.toFloat() - 6 * d
                if (s.floorY != floor) s.floorY = floor
                val lp = p.layoutParams as FrameLayout.LayoutParams
                val bottom = (height - b.top + 10 * d).toInt()
                if (lp.bottomMargin != bottom) { lp.bottomMargin = bottom; p.layoutParams = lp }
                p.maxHeight = (b.top * 0.8f).toInt()
            }
            setOnClickListener { dismiss() } // toque fora da barra fecha
        }
    }

    override fun onShow(args: Bundle?, showFlags: Int) {
        super.onShow(args, showFlags)
        CapriBus.init(context)
        CapriBus.onBar = barListener
        CapriBus.onPose = poseListener
        CapriBus.onAgenda = agendaListener
        CapriBus.agenda(null) // de uma chamada anterior
        seenBar = false
        val prefs = Prefs(context)
        bodyOn = prefs.capriBody
        sprite?.glitch = prefs.glitchFx
        sprite?.clear()
        if (bodyOn) sprite?.show(Pose.CHEGANDO)
        CapriBus.pose(Pose.CHEGANDO)
        if (prefs.glitchFx) {
            glitch?.start()
            bar?.glitchIn()
        }
        update()
        main.postDelayed(giveUp, GIVE_UP_MS)
        if (!wake()) hide()
    }

    /** Acorda o serviço (ou, se ele já está na conversa, faz ele ouvir de novo). */
    private fun wake(): Boolean = try {
        context.startForegroundService(Intent(context, CapriService::class.java).setAction(CapriService.ACTION_ASSIST))
        true
    } catch (e: Exception) {
        CapriBus.log("❌ Não consegui acordar a Capri pelo botão: ${e.javaClass.simpleName}: ${e.message}")
        false
    }

    /** Abre, atualiza ou fecha o painel da agenda; aberto, a Capri vai para o lado dele. */
    private fun showAgenda() {
        val v = CapriBus.agenda
        val p = panel ?: return
        if (v == null) {
            p.visibility = View.GONE
            sprite?.docked = false
            if (seenBar && !CapriBus.barVisible) hide() // a conversa já tinha acabado: só o painel segurava a janela
            return
        }
        p.show(v)
        p.visibility = View.VISIBLE
        sprite?.docked = true
    }

    override fun onHide() {
        super.onHide()
        cleanup()
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    override fun onBackPressed() = dismiss()

    /** O usuário fechou: o serviço para de ouvir e de falar. */
    private fun dismiss() {
        CapriBus.onAssistCancel?.invoke()
        hide()
    }

    private fun update() {
        when {
            CapriBus.barVisible -> {
                seenBar = true
                bar?.setStatus(CapriBus.status)
                glitch?.setStatus(CapriBus.status)
            }
            seenBar && CapriBus.agenda != null -> {
                // a conversa acabou, mas a agenda está aberta: a janela fica até tocar fora
                bar?.setStatus(TAP_TO_TALK)
                glitch?.setStatus(TAP_TO_TALK)
            }
            seenBar -> hide() // o serviço terminou a conversa
            else -> {
                bar?.setStatus(WAKING)
                glitch?.setStatus(WAKING)
            }
        }
    }

    private fun cleanup() {
        main.removeCallbacks(giveUp)
        glitch?.stop()
        if (CapriBus.onBar === barListener) CapriBus.onBar = null
        if (CapriBus.onPose === poseListener) CapriBus.onPose = null
        if (CapriBus.onAgenda === agendaListener) CapriBus.onAgenda = null
        CapriBus.agenda(null)
        panel?.visibility = View.GONE
        sprite?.docked = false
        sprite?.clear()
        seenBar = false
    }

    private companion object {
        const val GIVE_UP_MS = 10_000L
        const val WAKING = "Acordando a Capri..."
        const val TAP_TO_TALK = "Toque aqui para falar"
    }
}
