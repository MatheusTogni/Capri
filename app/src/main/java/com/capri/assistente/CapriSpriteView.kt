package com.capri.assistente

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LightingColorFilter
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * A Capri de corpo inteiro, em pé sobre a barrinha. A cada pose nova ela "se teletransporta": a imagem se fatia
 * em faixas de glitch e some, ela troca de lugar na tela e a pose nova se monta com o mesmo efeito, ao contrário.
 * Parada, ela respira de leve. Com os efeitos de glitch desligados, a troca é um fade simples.
 */
class CapriSpriteView(ctx: Context) : View(ctx) {

    private enum class Phase { IDLE, OUT, IN }

    private val main = Handler(Looper.getMainLooper())
    private val d = resources.displayMetrics.density
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val pink = Paint(paint).apply { colorFilter = LightingColorFilter(0xFF2E7A, 0) }
    private val green = Paint(paint).apply { colorFilter = LightingColorFilter(0x39FF6A, 0) }
    private val src = Rect()
    private val dst = RectF()

    private var shown: Pose? = null
    private var bitmap: Bitmap? = null
    private var wanted: Pose? = null // a próxima pose (a última pedida, se pedirem várias durante a troca)
    private var nextBitmap: Bitmap? = null
    private var phase = Phase.IDLE
    private var phaseStart = 0L
    private var slot = 1 // 0 esquerda, 1 centro, 2 direita
    private var seeds = FloatArray(BANDS) { Random.nextFloat() }

    /** Linha onde ficam os pés (o topo da barrinha). */
    var floorY = 0f
        set(v) { field = v; invalidate() }

    /** Agenda aberta: ela fica menor, à esquerda, apresentando o painel. */
    var docked = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /** Efeito de glitch nas trocas (preferência "Efeito cyberpunk"); desligado, só fade. */
    var glitch = true

    private val cache = android.util.LruCache<Pose, Bitmap>(3)

    /** Mostra [p]; se já há uma troca em andamento, ela vira a próxima (só a última pedida vale). */
    fun show(p: Pose) {
        if (p == wanted || (wanted == null && p == shown && phase == Phase.IDLE)) return
        wanted = p
        nextBitmap = null
        load(p)
        if (phase == Phase.IDLE) {
            if (bitmap == null) startIn() else start(Phase.OUT)
        }
    }

    /** Some sem trocar de pose (a janela vai fechar). */
    fun clear() {
        wanted = null
        shown = null
        bitmap = null
        nextBitmap = null
        phase = Phase.IDLE
        invalidate()
    }

    private fun load(p: Pose) {
        cache.get(p)?.let { nextBitmap = it; return }
        val targetH = (resources.displayMetrics.heightPixels * HEIGHT).toInt()
        io.execute {
            val b = decode(p, targetH)
            main.post {
                if (b != null) cache.put(p, b)
                if (wanted == p) {
                    nextBitmap = b
                    // estava esperando a imagem para começar a entrada
                    if (phase == Phase.IDLE && bitmap == null) startIn()
                }
            }
        }
    }

    /** Lê a imagem já reduzida para perto da altura em que vai aparecer (as originais têm 1536 px). */
    private fun decode(p: Pose, targetH: Int): Bitmap? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeResource(resources, p.res, bounds)
        var sample = 1
        while (bounds.outHeight / (sample * 2) >= targetH) sample *= 2
        BitmapFactory.decodeResource(resources, p.res, BitmapFactory.Options().apply { inSampleSize = sample })
    } catch (e: Throwable) {
        CapriBus.log("⚠️ Não consegui carregar a pose ${p.name}: ${e.message}")
        null
    }

    private fun start(ph: Phase) {
        phase = ph
        phaseStart = SystemClock.uptimeMillis()
        seeds = FloatArray(BANDS) { Random.nextFloat() }
        invalidate()
    }

    private fun startIn() {
        val b = nextBitmap ?: run { phase = Phase.IDLE; bitmap = null; invalidate(); return } // espera o load
        bitmap = b
        shown = wanted
        wanted = null
        nextBitmap = null
        // teleporte: um lugar diferente do anterior (com a agenda aberta, sempre à esquerda)
        if (!docked) slot = listOf(0, 1, 2).filter { it != slot }.random()
        start(Phase.IN)
    }

    override fun onDraw(canvas: Canvas) {
        val b = bitmap
        val now = SystemClock.uptimeMillis()
        val dur = if (phase == Phase.OUT) OUT_MS else IN_MS
        val t = if (phase == Phase.IDLE) 1f else ((now - phaseStart).toFloat() / dur).coerceIn(0f, 1f)

        if (b != null && floorY > 0f) {
            // quanto ela está "desmontada": 0 = inteira, 1 = sumiu
            val broken = when (phase) {
                Phase.OUT -> t
                Phase.IN -> 1f - t
                Phase.IDLE -> 0f
            }
            drawCapri(canvas, b, broken, now)
        }

        when {
            phase == Phase.OUT && t >= 1f -> { if (nextBitmap != null) startIn() else { phase = Phase.IDLE; bitmap = null } }
            phase == Phase.IN && t >= 1f -> {
                phase = Phase.IDLE
                if (wanted == shown) wanted = null
                if (wanted != null) start(Phase.OUT) // pediram outra durante a entrada
            }
        }
        // respira o tempo todo (e as trocas precisam de quadros)
        if (bitmap != null || wanted != null) postInvalidateOnAnimation()
    }

    private fun drawCapri(canvas: Canvas, b: Bitmap, broken: Float, now: Long) {
        val h = if (docked) floorY * DOCKED_HEIGHT else minOf(floorY * HEIGHT, width * 1.35f)
        val w = h * b.width / b.height
        val cx = if (docked) width * 0.2f else width * SLOTS[slot]
        // respiração: a escala varia bem pouco, ancorada nos pés
        val breath = 1f + 0.008f * sin((now % BREATH_MS) * 2f * PI.toFloat() / BREATH_MS)
        val hh = h * breath
        val ww = w * breath
        val left = cx - ww / 2
        val top = floorY - hh

        if (broken <= 0f) {
            paint.alpha = 255
            dst.set(left, top, left + ww, floorY)
            canvas.drawBitmap(b, null, dst, paint)
            return
        }
        if (!glitch) {
            paint.alpha = ((1f - broken) * 255).toInt()
            dst.set(left, top, left + ww, floorY)
            canvas.drawBitmap(b, null, dst, paint)
            return
        }
        // fatias horizontais: cada uma desliza para um lado, com rosa e verde descolados, e algumas já sumiram
        val bandH = b.height / BANDS
        val split = 10f * d * broken
        for (i in 0 until BANDS) {
            if (seeds[i] < broken * 0.9f) continue
            val dx = (seeds[(i * 7 + 3) % BANDS] - 0.5f) * 2f * ww * 0.35f * broken
            src.set(0, i * bandH, b.width, if (i == BANDS - 1) b.height else (i + 1) * bandH)
            val y0 = top + hh * src.top / b.height
            val y1 = top + hh * src.bottom / b.height
            val alpha = ((1f - broken * 0.6f) * 255).toInt()
            pink.alpha = alpha / 2
            green.alpha = alpha / 2
            paint.alpha = alpha
            dst.set(left + dx - split, y0, left + dx - split + ww, y1)
            canvas.drawBitmap(b, src, dst, pink)
            dst.set(left + dx + split, y0, left + dx + split + ww, y1)
            canvas.drawBitmap(b, src, dst, green)
            dst.set(left + dx, y0, left + dx + ww, y1)
            canvas.drawBitmap(b, src, dst, paint)
        }
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacksAndMessages(null)
        super.onDetachedFromWindow()
    }

    private companion object {
        val io = Executors.newSingleThreadExecutor()
        const val BANDS = 18
        const val OUT_MS = 120L
        const val IN_MS = 180L
        const val BREATH_MS = 3200L
        const val HEIGHT = 0.62f // da tela acima da barrinha
        const val DOCKED_HEIGHT = 0.42f
        val SLOTS = floatArrayOf(0.32f, 0.5f, 0.68f)
    }
}
