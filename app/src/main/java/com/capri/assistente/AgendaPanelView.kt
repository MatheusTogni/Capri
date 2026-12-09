package com.capri.assistente

import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.time.LocalDate

/**
 * O painel da agenda na janela da Capri: um dia por linha (hoje em destaque), os compromissos numerados
 * (é o número que se fala para remover: "tira o segundo") e ↻ no que se repete toda semana.
 */
class AgendaPanelView(ctx: Context) : LinearLayout(ctx) {

    private val d = resources.displayMetrics.density
    private val title: TextView
    private val list: LinearLayout
    private val scroll: ScrollView

    /** Altura máxima (o resto da tela é da Capri e da barrinha). */
    var maxHeight = Int.MAX_VALUE
        set(v) { field = v; requestLayout() }

    init {
        orientation = VERTICAL
        background = CutDrawable(0xF20B0710.toInt(), Neon.GREEN, 1.5f * d, 14f * d)
        setPadding(dp(14), dp(12), dp(14), dp(12))
        isClickable = true // tocar no painel não fecha a janela

        title = TextView(ctx).apply {
            textSize = 13f
            setTextColor(Neon.RED)
            letterSpacing = 0.12f
            typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        }
        addView(title)

        list = LinearLayout(ctx).apply { orientation = VERTICAL }
        scroll = ScrollView(ctx).apply {
            isVerticalScrollBarEnabled = false
            addView(list, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        addView(scroll, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(8) })
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val limited = MeasureSpec.makeMeasureSpec(
            minOf(maxHeight, MeasureSpec.getSize(heightMeasureSpec).takeIf { it > 0 } ?: maxHeight),
            MeasureSpec.AT_MOST)
        super.onMeasure(widthMeasureSpec, limited)
    }

    fun show(v: AgendaView, today: LocalDate = LocalDate.now()) {
        title.text = "▌ " + (if (v.from == v.to) AgendaDates.spoken(v.from, today) else
            "SEMANA ${AgendaDates.short(v.from)} – ${AgendaDates.short(v.to)}").uppercase()
        list.removeAllViews()
        var highlighted: TextView? = null
        v.days.forEachIndexed { i, day ->
            val isToday = day.date == today
            val past = day.date.isBefore(today)
            list.addView(text(12f, if (isToday) Neon.GREEN else if (past) Neon.MUTED else Neon.TEXT, bold = true).apply {
                text = "${Weekdays.SHORT[Weekdays.index(day.date)].uppercase()} ${day.date.dayOfMonth}" +
                    if (isToday) "  ◂ HOJE" else ""
                setPadding(0, if (i == 0) 0 else dp(8), 0, 0)
            })
            if (day.items.isEmpty()) {
                list.addView(text(12f, Neon.MUTED).apply { text = "   nada marcado"; alpha = 0.7f })
            }
            day.items.forEach { (k, item) ->
                val hl = item.id == v.highlight
                val row = text(14f, if (hl) Neon.GREEN else if (past) Neon.MUTED else Neon.TEXT).apply {
                    text = "${k.toString().padStart(2)}  ${item.text}" + if (item.recurring) "  ↻" else ""
                    setPadding(0, dp(3), 0, 0)
                    if (hl) setBackgroundColor(0x2239FF6A)
                }
                list.addView(row)
                if (hl && highlighted == null) highlighted = row
            }
        }
        // rola até o compromisso novo; senão, até hoje
        val target = highlighted
        scroll.post { scroll.scrollTo(0, target?.top?.minus(dp(24))?.coerceAtLeast(0) ?: 0) }
    }

    private fun text(size: Float, color: Int, bold: Boolean = false) = TextView(context).apply {
        textSize = size
        setTextColor(color)
        typeface = if (bold) Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) else Typeface.MONOSPACE
        gravity = Gravity.START
    }

    private fun dp(v: Int) = (v * d).toInt()
}
