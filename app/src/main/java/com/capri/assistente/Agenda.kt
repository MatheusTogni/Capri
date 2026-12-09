package com.capri.assistente

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/**
 * Um compromisso da agenda. Ou é de um dia só ([date]), ou se repete nos dias da semana de [days]
 * (máscara de bits de [Weekdays]; ex.: "toda quarta mandar mensagem pro Gabriel").
 */
data class AgendaItem(val id: Long, val text: String, val date: LocalDate?, val days: Int = 0) {
    val recurring get() = date == null

    fun on(day: LocalDate): Boolean = if (date != null) date == day else days and Weekdays.bit(day) != 0
}

/** Dias da semana como bits: segunda = 1, terça = 2 ... domingo = 64. */
object Weekdays {
    val SHORT = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")
    val LONG = listOf("segunda", "terça", "quarta", "quinta", "sexta", "sábado", "domingo")
    const val ALL = 127
    const val WORK = 31 // segunda a sexta

    /** 0 = segunda ... 6 = domingo. */
    fun index(d: LocalDate): Int = d.dayOfWeek.value - 1

    fun bit(d: LocalDate): Int = 1 shl index(d)

    /** "toda quarta", "toda segunda e sexta", "todo sábado", "todo dia", "dias úteis". */
    fun spoken(days: Int): String {
        if (days == ALL) return "todo dia"
        if (days == WORK) return "dias úteis"
        val names = LONG.filterIndexed { i, _ -> days and (1 shl i) != 0 }
        if (names.isEmpty()) return "nenhum dia"
        val first = if (names[0] == "sábado" || names[0] == "domingo") "todo" else "toda"
        return "$first ${spokenList(names)}"
    }
}

/** Datas em português falado: "hoje", "amanhã", "sexta", "dia quinze de dezembro", "toda quarta", "essa semana". */
object AgendaDates {

    /** O que foi achado na frase, entre as palavras [start] e [end] (exclusivo). */
    sealed class Found(val start: Int, val end: Int) {
        class Day(val date: LocalDate, start: Int, end: Int) : Found(start, end)
        class Every(val days: Int, start: Int, end: Int) : Found(start, end)
        class Range(val from: LocalDate, val to: LocalDate, start: Int, end: Int) : Found(start, end)
    }

    // índice do dia (0 = segunda); "feira" depois é opcional
    private val WEEKDAY = mapOf("segunda" to 0, "terca" to 1, "quarta" to 2, "quinta" to 3, "sexta" to 4,
        "sabado" to 5, "domingo" to 6)
    private val WEEKDAYS = mapOf("segundas" to 0, "tercas" to 1, "quartas" to 2, "quintas" to 3, "sextas" to 4,
        "sabados" to 5, "domingos" to 6)
    private val MONTH = mapOf("janeiro" to 1, "fevereiro" to 2, "marco" to 3, "abril" to 4, "maio" to 5, "junho" to 6,
        "julho" to 7, "agosto" to 8, "setembro" to 9, "outubro" to 10, "novembro" to 11, "dezembro" to 12)
    private val UNITS = mapOf("um" to 1, "uma" to 1, "primeiro" to 1, "dois" to 2, "duas" to 2, "tres" to 3,
        "quatro" to 4, "cinco" to 5, "seis" to 6, "sete" to 7, "oito" to 8, "nove" to 9)
    private val TEENS = mapOf("dez" to 10, "onze" to 11, "doze" to 12, "treze" to 13, "quatorze" to 14,
        "catorze" to 14, "quinze" to 15, "dezesseis" to 16, "dezasseis" to 16, "dezessete" to 17, "dezoito" to 18,
        "dezenove" to 19)
    private val TENS = mapOf("vinte" to 20, "trinta" to 30)
    private val EVERY = setOf("toda", "todo", "todas", "todos")
    // palavras de ligação que vão junto com a data ("no dia 15", "pra sexta", "nessa semana")
    private val LEAD = setOf("no", "na", "nos", "nas", "pra", "pro", "para", "em", "de", "do", "da", "o", "a", "os", "as",
        "ate", "nesta", "nessa", "neste", "nesse", "esta", "essa", "este", "esse")

    /** Converte "15/12" e "15/12/2027" em palavras que o resto entende ("dia 15 de dezembro de 2027"). */
    fun expandSlashes(spoken: String): String =
        Regex("""\b(\d{1,2})/(\d{1,2})(?:/(\d{2,4}))?\b""").replace(spoken) { m ->
            val month = m.groupValues[2].toInt()
            val name = MONTH.entries.firstOrNull { it.value == month }?.key ?: return@replace m.value
            val year = m.groupValues[3].takeIf { it.isNotEmpty() }?.let { if (it.length == 2) "20$it" else it }
            "dia ${m.groupValues[1]} de $name" + (year?.let { " de $it" } ?: "")
        }

    /** Primeira data da frase (palavras já normalizadas); null se não houver. */
    fun find(n: List<String>, today: LocalDate): Found? {
        for (i in n.indices) {
            val f = at(n, i, today) ?: continue
            var s = f.start
            while (s > 0 && n[s - 1] in LEAD) s--
            return when (f) {
                is Found.Day -> Found.Day(f.date, s, f.end)
                is Found.Every -> Found.Every(f.days, s, f.end)
                is Found.Range -> Found.Range(f.from, f.to, s, f.end)
            }
        }
        return null
    }

    /** Data que começa exatamente na palavra [i]. */
    private fun at(n: List<String>, i: Int, today: LocalDate): Found? {
        val w = n[i]
        fun next(k: Int) = n.getOrNull(i + k)

        // ---- repetição: "toda quarta", "todas as segundas e sextas", "todo dia", "dias úteis", "nas quartas"
        if (w in EVERY) {
            var j = i + 1
            if (n.getOrNull(j) in setOf("a", "as", "o", "os")) j++
            val d = n.getOrNull(j)
            if (d == "dia" || d == "dias") return Found.Every(Weekdays.ALL, i, j + 1)
            if (d == "santo" && n.getOrNull(j + 1) == "dia") return Found.Every(Weekdays.ALL, i, j + 2)
            weekdayList(n, j)?.let { (days, end) -> return Found.Every(days, i, end) }
        }
        if ((w == "dias" && next(1) == "uteis") || (w == "dia" && next(1) == "util")) return Found.Every(Weekdays.WORK, i, i + 2)
        if (w == "de" && next(1) == "segunda" && next(2) == "a" && next(3) == "sexta") return Found.Every(Weekdays.WORK, i, i + 4)
        if (w in WEEKDAYS && (i == 0 || n[i - 1] in setOf("as", "nas", "aos", "nos"))) {
            weekdayList(n, i)?.let { (days, end) -> return Found.Every(days, i, end) }
        }

        // ---- períodos
        if (w == "semana") {
            val prev = n.getOrNull(i - 1)
            if (next(1) == "que" && next(2) == "vem") return week(today.plusWeeks(1), i, i + 3)
            if (next(1) == "seguinte") return week(today.plusWeeks(1), i, i + 2)
            if (prev == "proxima") return week(today.plusWeeks(1), i - 1, i + 1)
            return week(today, i, i + 1)
        }
        if (w == "fim" && next(1) == "de" && next(2) == "semana") {
            // no domingo, o fim de semana é só o que resta dele: hoje
            if (today.dayOfWeek == DayOfWeek.SUNDAY) return Found.Range(today, today, i, i + 3)
            val sat = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.SATURDAY))
            return Found.Range(sat, sat.plusDays(1), i, i + 3)
        }

        // ---- dias
        if (w == "hoje") return Found.Day(today, i, i + 1)
        if (w == "amanha") return Found.Day(today.plusDays(1), i, i + 1)
        if (w == "depois" && next(1) == "de" && next(2) == "amanha") return Found.Day(today.plusDays(2), i, i + 3)
        if (w in WEEKDAY) {
            var end = i + 1
            if (n.getOrNull(end) == "feira") end++
            var date = today.with(TemporalAdjusters.nextOrSame(DayOfWeek.of(WEEKDAY.getValue(w) + 1)))
            val later = n.getOrNull(end) == "que" && n.getOrNull(end + 1) == "vem"
            val nextWeek = later || (n.getOrNull(end) == "da" && n.getOrNull(end + 1) == "semana" &&
                n.getOrNull(end + 2) == "que" && n.getOrNull(end + 3) == "vem")
            if (later) end += 2 else if (nextWeek) end += 4
            if (nextWeek) {
                // "quarta que vem": a da semana que vem, não a desta
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)).plusWeeks(1)
                date = monday.plusDays(WEEKDAY.getValue(w).toLong())
            }
            return Found.Day(date, i, end)
        }

        // "dia 15", "dia quinze de dezembro", "15 de dezembro", "primeiro de janeiro de 2027"
        val startsWithDia = w == "dia"
        val numAt = if (startsWithDia) i + 1 else i
        val (day, afterNum) = number(n, numAt) ?: return null
        if (day !in 1..31) return null
        var end = afterNum
        var month: Int? = null
        if (n.getOrNull(end) == "de" && n.getOrNull(end + 1) in MONTH) {
            month = MONTH.getValue(n[end + 1]); end += 2
        } else if (!startsWithDia) return null // "15" sozinho não é data
        var year: Int? = null
        if (month != null && n.getOrNull(end) == "de" && n.getOrNull(end + 1)?.matches(Regex("\\d{4}")) == true) {
            year = n[end + 1].toInt(); end += 2
        }
        val date = resolve(day, month, year, today) ?: return null
        return Found.Day(date, i, end)
    }

    /** "quarta", "segunda e sexta", "segunda, quarta e sexta-feira" a partir de [j]: (bits, fim). */
    private fun weekdayList(n: List<String>, j: Int): Pair<Int, Int>? {
        var k = j
        var days = 0
        while (k < n.size) {
            val idx = WEEKDAY[n[k]] ?: WEEKDAYS[n[k]] ?: break
            days = days or (1 shl idx)
            k++
            if (n.getOrNull(k) == "feira" || n.getOrNull(k) == "feiras") k++
            // "e" só continua a lista se vier outro dia da semana
            if (n.getOrNull(k) == "e" && (n.getOrNull(k + 1) in WEEKDAY || n.getOrNull(k + 1) in WEEKDAYS)) k++
        }
        return if (days == 0) null else days to k
    }

    /** Número de 1 a 31, em algarismos ou por extenso ("vinte e três"): (valor, palavra seguinte). */
    fun number(n: List<String>, i: Int): Pair<Int, Int>? {
        val w = n.getOrNull(i) ?: return null
        w.toIntOrNull()?.let { return it to i + 1 }
        UNITS[w]?.let { return it to i + 1 }
        TEENS[w]?.let { return it to i + 1 }
        val tens = TENS[w] ?: return null
        val u = if (n.getOrNull(i + 1) == "e") UNITS[n.getOrNull(i + 2)] else null
        // "vinte e três", "trinta e um" (não existe dia 32)
        if (u != null && tens + u <= 31) return tens + u to i + 3
        return tens to i + 1
    }

    /** Dia [day] no mês/ano dados; o que faltar é o próximo que ainda não passou. */
    private fun resolve(day: Int, month: Int?, year: Int?, today: LocalDate): LocalDate? {
        fun safe(y: Int, m: Int): LocalDate? = try { LocalDate.of(y, m, day) } catch (_: Exception) { null }
        if (month == null) {
            // "dia 15": este mês se ainda não passou, senão o próximo que tenha esse dia
            for (k in 0..12) {
                val base = today.withDayOfMonth(1).plusMonths(k.toLong())
                val d = safe(base.year, base.monthValue) ?: continue
                if (!d.isBefore(today)) return d
            }
            return null
        }
        if (year != null) return safe(year, month)
        val d = safe(today.year, month) ?: safe(today.year + 1, month) ?: return null
        return if (d.isBefore(today)) safe(today.year + 1, month) else d
    }

    private fun week(ref: LocalDate, start: Int, end: Int): Found.Range {
        val monday = ref.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return Found.Range(monday, monday.plusDays(6), start, end)
    }

    // ---- como a data é falada ----

    private val MONTH_NAMES = listOf("janeiro", "fevereiro", "março", "abril", "maio", "junho", "julho", "agosto",
        "setembro", "outubro", "novembro", "dezembro")

    /** "hoje", "amanhã", "quinta, 15 de dezembro" (com o ano, se não for este). */
    fun spoken(d: LocalDate, today: LocalDate): String = when (d) {
        today -> "hoje"
        today.plusDays(1) -> "amanhã"
        else -> "${Weekdays.LONG[Weekdays.index(d)]}, ${d.dayOfMonth} de ${MONTH_NAMES[d.monthValue - 1]}" +
            if (d.year != today.year) " de ${d.year}" else ""
    }

    /** "15 dez" */
    fun short(d: LocalDate): String = "${d.dayOfMonth} ${MONTH_NAMES[d.monthValue - 1].take(3)}"
}

/** Comandos da agenda; quem executa é o serviço, com a [AgendaStore]. */
sealed class AgendaCommand : Command() {
    data class Show(val from: LocalDate, val to: LocalDate) : AgendaCommand()
    /** [date] null = recorrente nos [days]. */
    data class Add(val text: String, val date: LocalDate?, val days: Int = 0) : AgendaCommand()
    /** Pelo [number] mostrado no painel (1 = primeiro), ou pelo nome ([query]), opcionalmente num dia ([on]). */
    data class Remove(val query: String, val number: Int = 0, val on: LocalDate? = null) : AgendaCommand()
    /** Apaga o que é só daquele período; sem período, apaga a agenda inteira (inclusive o que se repete). */
    data class Clear(val from: LocalDate?, val to: LocalDate?) : AgendaCommand()
}

/** O que o painel mostra: os dias do período, cada item com o número que se usa para remover. */
data class AgendaView(val from: LocalDate, val to: LocalDate, val days: List<Day>, val highlight: Long = 0) {
    data class Day(val date: LocalDate, val items: List<Pair<Int, AgendaItem>>)

    /** Item pelo número do painel. */
    fun byNumber(k: Int): AgendaItem? = days.flatMap { it.items }.firstOrNull { it.first == k }?.second

    val count get() = days.sumOf { it.items.size }
}

/** O que a Capri fala depois de mexer na agenda; pode deixar uma pergunta pendente e um painel para mostrar. */
class AgendaReply(
    val text: String,
    val view: AgendaView? = null,
    val choices: List<AgendaItem>? = null, // "qual delas?" aguardando resposta
    val confirmClear: AgendaCommand.Clear? = null, // "tem certeza?" aguardando sim/não
    val confused: Boolean = false, // não achou / não entendeu
)

/**
 * A agenda: um arquivo JSON no celular. Na primeira vez, traz o que havia na lista de tarefas (`tarefas.txt`, vira
 * compromisso de hoje) e nas mensagens do dia (`mensagens.json`, vira "Mandar mensagem para X" nos mesmos dias).
 */
class AgendaStore(private val dir: File) {
    constructor(ctx: Context) : this(ctx.filesDir)

    private val file = File(dir, "agenda.json")

    fun all(today: LocalDate = LocalDate.now()): List<AgendaItem> = synchronized(LOCK) { migrate(today); read() }

    fun on(day: LocalDate): List<AgendaItem> = all(day).filter { it.on(day) }.sortedWith(ORDER)

    fun view(from: LocalDate, to: LocalDate, today: LocalDate, highlight: Long = 0): AgendaView {
        val items = all(today)
        var k = 0
        val days = generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { d ->
            AgendaView.Day(d, items.filter { it.on(d) }.sortedWith(ORDER).map { ++k to it })
        }.toList()
        return AgendaView(from, to, days, highlight)
    }

    fun add(text: String, date: LocalDate?, days: Int, today: LocalDate = LocalDate.now()): AgendaItem = synchronized(LOCK) {
        migrate(today)
        val list = read()
        val item = AgendaItem((list.maxOfOrNull { it.id } ?: 0L) + 1, text, date, if (date == null) days else 0)
        write(list + item)
        item
    }

    fun remove(ids: Collection<Long>) = synchronized(LOCK) { write(read().filter { it.id !in ids }) }

    /** Itens que batem com [query]: igual, ou com todas as palavras dela ("pão" acha "comprar pão"). */
    fun find(query: String, among: List<AgendaItem>): List<AgendaItem> {
        val q = normalize(query)
        among.filter { normalize(it.text) == q }.let { if (it.isNotEmpty()) return it }
        val words = q.split(" ").filter { it.isNotBlank() && it !in STOP }
        if (words.isEmpty()) return emptyList()
        return among.filter { item ->
            val w = normalize(item.text).split(" ")
            words.all { qw -> w.any { it.startsWith(qw) } }
        }
    }

    // ---------- o que a Capri fala ----------

    fun run(c: AgendaCommand, today: LocalDate, shown: AgendaView?): AgendaReply = when (c) {
        is AgendaCommand.Show -> show(c.from, c.to, today)
        is AgendaCommand.Add -> addReply(c, today)
        is AgendaCommand.Remove -> removeReply(c, today, shown)
        is AgendaCommand.Clear -> clearAsk(c, today, shown)
    }

    private fun show(from: LocalDate, to: LocalDate, today: LocalDate): AgendaReply {
        val v = view(from, to, today)
        val period = periodName(from, to, today)
        if (v.count == 0) return AgendaReply("${period.replaceFirstChar { it.uppercase() }} não tem nada na agenda.", v)
        if (from == to) {
            val names = v.days[0].items.map { it.second.text }
            return AgendaReply("${period.replaceFirstChar { it.uppercase() }} você tem ${count(names.size)}: ${spokenList(names)}.", v)
        }
        val busy = v.days.filter { it.items.isNotEmpty() }
        if (v.count > MAX_SPOKEN) {
            return AgendaReply("${period.replaceFirstChar { it.uppercase() }} tem ${count(v.count)}. Tá tudo aqui na tela.", v)
        }
        val parts = busy.map { d ->
            val name = if (d.date == today) "hoje" else if (d.date == today.plusDays(1)) "amanhã" else Weekdays.LONG[Weekdays.index(d.date)]
            "$name, ${spokenList(d.items.map { it.second.text })}"
        }
        return AgendaReply("${period.replaceFirstChar { it.uppercase() }} tem ${count(v.count)}. ${parts.joinToString(". ").replaceFirstChar { it.uppercase() }}.", v)
    }

    private fun addReply(c: AgendaCommand.Add, today: LocalDate): AgendaReply {
        val text = c.text.trim().replaceFirstChar { it.uppercase() }
        val same = all(today).firstOrNull {
            normalize(it.text) == normalize(text) && it.date == c.date && (c.date != null || it.days == c.days)
        }
        if (same != null) return AgendaReply("Isso já está na agenda.", viewFor(same, today))
        if (c.date != null && c.date.isBefore(today)) {
            return AgendaReply("Esse dia já passou. Fala de novo com a data certa.", confused = true)
        }
        val item = add(text, c.date, c.days, today)
        val v = viewFor(item, today)
        val whenText = if (c.date != null) "para ${AgendaDates.spoken(c.date, today)}" else Weekdays.spoken(c.days)
        return AgendaReply("Anotado $whenText: $text.", v)
    }

    private fun removeReply(c: AgendaCommand.Remove, today: LocalDate, shown: AgendaView?): AgendaReply {
        if (c.number > 0) {
            val v = shown ?: currentWeek(today)
            val item = v.byNumber(c.number)
                ?: return AgendaReply("Não tem o número ${c.number} na agenda da tela.", v, confused = true)
            return removeItem(item, today, v)
        }
        val pool = all(today).let { list -> if (c.on != null) list.filter { it.on(c.on) }.ifEmpty { list } else list }
        val found = find(c.query, pool)
        return when (found.size) {
            0 -> AgendaReply("Não achei ${c.query} na agenda.", shown, confused = true)
            1 -> removeItem(found[0], today, shown)
            else -> {
                val options = found.take(4)
                AgendaReply("Tem ${found.size} parecidos: ${spokenList(options.map { describe(it, today) })}. Qual deles?",
                    shown, choices = options)
            }
        }
    }

    /** Resposta ao "qual deles?": pela posição ("o segundo") ou pelo nome. */
    fun removeChoice(answer: String, options: List<AgendaItem>, today: LocalDate, shown: AgendaView?): AgendaReply {
        val words = normalize(answer).split(" ")
        val byPosition = words.firstNotNullOfOrNull { AgendaParser.ORDINAL[it] ?: it.toIntOrNull() }
            ?.takeIf { it in 1..options.size }?.let { options[it - 1] }
        val pick = byPosition ?: options
            .map { o -> o to normalize(o.text).split(" ").count { it !in STOP && it in words } }
            .filter { it.second > 0 }
            .sortedByDescending { it.second }
            .let { if (it.size == 1 || (it.size > 1 && it[0].second > it[1].second)) it[0].first else null }
            ?: return AgendaReply("Não entendi qual deles. Pode pedir de novo.", shown, confused = true)
        if (all(today).none { it.id == pick.id }) return AgendaReply("Isso já não está mais na agenda.", shown)
        return removeItem(pick, today, shown)
    }

    private fun clearAsk(c: AgendaCommand.Clear, today: LocalDate, shown: AgendaView?): AgendaReply {
        val doomed = doomed(c, today)
        if (doomed.isEmpty()) return AgendaReply("Não tem nada para apagar.", shown)
        val where = if (c.from == null) "a agenda inteira, ${count(doomed.size)}" else
            "${count(doomed.size)} de ${periodName(c.from, c.to ?: c.from, today)}"
        return AgendaReply("Tem certeza? Vou apagar $where.", shown, confirmClear = c)
    }

    fun confirmClear(answer: String, c: AgendaCommand.Clear, today: LocalDate): AgendaReply {
        if (!Yes.matches(answer)) return AgendaReply("Tá bom, não apaguei nada.")
        val doomed = doomed(c, today)
        remove(doomed.map { it.id })
        val v = if (c.from != null) view(c.from, c.to ?: c.from, today) else currentWeek(today)
        val kept = if (c.from != null && v.count > 0) " O que se repete toda semana continua." else ""
        return AgendaReply("Pronto, apaguei ${count(doomed.size)}.$kept", v)
    }

    /** O que o "limpar" apaga: num período, só o que é daqueles dias (o que se repete fica). */
    private fun doomed(c: AgendaCommand.Clear, today: LocalDate): List<AgendaItem> {
        val list = all(today)
        if (c.from == null) return list
        val to = c.to ?: c.from
        return list.filter { it.date != null && !it.date.isBefore(c.from) && !it.date.isAfter(to) }
    }

    private fun removeItem(item: AgendaItem, today: LocalDate, shown: AgendaView?): AgendaReply {
        remove(listOf(item.id))
        val v = shown?.let { view(it.from, it.to, today) } ?: viewFor(item, today)
        val extra = if (item.recurring) " Não aparece mais ${Weekdays.spoken(item.days)}." else ""
        return AgendaReply("Pronto, tirei ${item.text}.$extra", v)
    }

    /** "comprar pão, sexta" / "mandar mensagem, toda quarta" */
    private fun describe(i: AgendaItem, today: LocalDate) =
        "${i.text}, ${if (i.date != null) AgendaDates.spoken(i.date, today) else Weekdays.spoken(i.days)}"

    /** Semana do item (a atual, se ele se repete). */
    private fun viewFor(item: AgendaItem, today: LocalDate): AgendaView {
        val ref = item.date ?: today
        val monday = ref.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return view(monday, monday.plusDays(6), today, item.id)
    }

    fun currentWeek(today: LocalDate): AgendaView {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return view(monday, monday.plusDays(6), today)
    }

    private fun periodName(from: LocalDate, to: LocalDate, today: LocalDate): String {
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        return when {
            from == to -> AgendaDates.spoken(from, today)
            from == monday && to == monday.plusDays(6) -> "essa semana"
            from == monday.plusWeeks(1) && to == monday.plusDays(13) -> "a semana que vem"
            else -> "de ${AgendaDates.short(from)} a ${AgendaDates.short(to)}"
        }
    }

    private fun count(n: Int) = if (n == 1) "1 compromisso" else "$n compromissos"

    // ---------- arquivo ----------

    private fun read(): List<AgendaItem> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { arr.getJSONObject(it) }.map {
                AgendaItem(
                    id = it.optLong("id"), text = it.optString("text"),
                    date = it.optString("date").takeIf { d -> d.isNotBlank() }?.let { d -> LocalDate.parse(d) },
                    days = it.optInt("days"),
                )
            }
        }
    } catch (_: Exception) { emptyList() }

    private fun write(list: List<AgendaItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("text", it.text)
                .put("date", it.date?.toString() ?: "").put("days", it.days))
        }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }

    /** Traz a lista de tarefas e as mensagens do dia das versões antigas (uma vez só: os arquivos antigos são apagados). */
    private fun migrate(today: LocalDate) {
        val tasks = File(dir, "tarefas.txt")
        val messages = File(dir, "mensagens.json")
        if (!tasks.exists() && !messages.exists()) return
        val list = read().toMutableList()
        var id = list.maxOfOrNull { it.id } ?: 0L
        try {
            if (messages.exists()) {
                val arr = JSONArray(messages.readText(Charsets.UTF_8))
                for (k in 0 until arr.length()) {
                    val o = arr.getJSONObject(k)
                    val name = o.optString("name").trim()
                    val days = o.optInt("days")
                    if (name.isNotBlank() && days != 0) list += AgendaItem(++id, "Mandar mensagem para $name", null, days)
                }
            }
        } catch (_: Exception) {}
        try {
            if (tasks.exists()) {
                tasks.readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotBlank() }
                    .forEach { list += AgendaItem(++id, it, today) }
            }
        } catch (_: Exception) {}
        write(list)
        tasks.delete()
        messages.delete()
    }

    companion object {
        private val LOCK = Any() // o serviço e a tela podem mexer no mesmo arquivo
        private const val MAX_SPOKEN = 6 // mais que isso, ela só diz quantos são (o painel mostra)
        // primeiro o que é só daquele dia, depois o que se repete; na ordem em que foi anotado
        private val ORDER = compareBy<AgendaItem>({ it.recurring }, { it.id })
        private val STOP = setOf("a", "o", "as", "os", "de", "da", "do", "das", "dos", "e", "pra", "pro", "para", "com",
            "na", "no", "um", "uma")
    }
}

/**
 * Pedidos diretos da agenda, entendidos sem a IA. O texto do compromisso sai da frase original (com acentos),
 * tirando o verbo, a palavra "agenda" e a data.
 */
object AgendaParser {

    private val ADD = setOf("adiciona", "adicione", "adicionar", "coloca", "coloque", "colocar", "bota", "bote", "botar",
        "poe", "ponha", "inclui", "inclua", "incluir", "acrescenta", "acrescente", "anota", "anote", "anotar",
        "salva", "salve", "guarda", "guarde", "cadastra", "cadastre", "marca", "marque", "marcar", "agende", "agendar")
    private val REMOVE = setOf("tira", "tire", "tirar", "remove", "remova", "remover", "apaga", "apague", "apagar",
        "risca", "risque", "riscar", "exclui", "exclua", "excluir", "deleta", "delete", "cancela", "cancele", "cancelar",
        "desmarca", "desmarque", "desmarcar", "conclui", "concluir", "terminei", "fiz")
    private val CLEAR = setOf("limpa", "limpe", "limpar", "zera", "zere", "zerar", "esvazia", "esvazie", "esvaziar",
        "apaga", "apague", "apagar")
    // o que indica que o pedido é da agenda
    private val MARK = setOf("agenda", "compromisso", "compromissos", "lista", "tarefas", "afazeres", "programacao")
    // palavras em volta de "agenda" ("na minha agenda") que não fazem parte do compromisso
    private val GLUE = setOf("na", "no", "a", "o", "as", "os", "em", "minha", "minhas", "meu", "meus", "da", "do",
        "das", "dos", "de", "pra", "para", "nova", "novo", "um", "uma", "agenda", "compromisso", "compromissos", "lista",
        "tarefas", "afazeres", "programacao", "item", "itens")
    private val ALL = setOf("tudo", "todas", "todos", "toda", "inteira", "inteiro", "por", "favor")
    private val LEAD = setOf("que", "a", "o", "as", "os", "de", "da", "do", "pra", "para", "e", "ja", "tarefa", "um", "uma")
    private val TRAIL = setOf("por", "favor", "ai", "pfv", "e", "na", "no")
    private val READ = setOf("le", "leia", "ler", "fala", "fale", "diz", "diga", "mostra", "mostre", "quais", "qual",
        "que", "tem", "ve", "ver", "abre", "abra", "abrir", "como", "esta", "ta", "olha", "olhe", "confere", "confira")
    private val QUESTION_OK = GLUE + READ + setOf("sao", "e", "estao", "ai", "ainda", "pendentes", "me", "eu", "tenho",
        "ha", "quantas", "quantos", "coisas", "por", "favor", "agora", "capri", "pro", "pros", "ficou", "minha", "vai", "ser")

    val ORDINAL = mapOf("primeira" to 1, "primeiro" to 1, "segunda" to 2, "segundo" to 2, "terceira" to 3,
        "terceiro" to 3, "quarta" to 4, "quarto" to 4, "quinta" to 5, "quinto" to 5, "sexta" to 6, "sexto" to 6,
        "setima" to 7, "setimo" to 7, "oitava" to 8, "oitavo" to 8, "nona" to 9, "nono" to 9, "decima" to 10, "decimo" to 10)
    private val NUMBER = ORDINAL + mapOf("um" to 1, "uma" to 1, "dois" to 2, "duas" to 2, "tres" to 3, "quatro" to 4,
        "cinco" to 5, "seis" to 6, "sete" to 7, "oito" to 8, "nove" to 9, "dez" to 10)

    /**
     * [exists] diz se há um compromisso com esse nome: sem falar "agenda" ("risca pão"), só remove se existir,
     * senão é outro pedido.
     */
    fun parse(spoken: String, today: LocalDate, exists: (String) -> Boolean = { false }): AgendaCommand? {
        // o texto do compromisso mantém as maiúsculas de quem falou ("Gabriel")
        var pairs = AgendaDates.expandSlashes(spoken).replace(Regex("[^\\p{L}\\p{N} ]"), " ").split(" ")
            .map { it to normalize(it) }
            .filter { it.second.isNotBlank() && ' ' !in it.second }
        if (pairs.firstOrNull()?.second == "capri") pairs = pairs.drop(1)
        val o = pairs.map { it.first }
        val n = pairs.map { it.second }
        if (n.isEmpty()) return null
        val hasMark = n.any { it in MARK }
        val date = AgendaDates.find(n, today)
        val outside = n.indices.filter { date == null || it !in date.start until date.end }.map { n[it] }

        // "limpa a agenda", "apaga tudo da agenda de amanhã"
        val clearAt = n.indexOfFirst { it in CLEAR }
        if (hasMark && clearAt >= 0 && outside.all { it in GLUE || it in ALL || it in CLEAR || it == "capri" }) {
            return when (date) {
                is AgendaDates.Found.Day -> AgendaCommand.Clear(date.date, date.date)
                is AgendaDates.Found.Range -> AgendaCommand.Clear(date.from, date.to)
                else -> AgendaCommand.Clear(null, null)
            }
        }

        // "adiciona na agenda toda quarta mandar mensagem pro Gabriel", "dia quinze de dezembro adiciona na agenda X"
        val addAt = n.indexOfFirst { it in ADD }
        if (addAt >= 0 && (hasMark || n[addAt] in setOf("agende", "agendar"))) {
            val text = itemText(o, n, addAt, date)
            if (text.isBlank()) return null
            return when (date) {
                is AgendaDates.Found.Every -> AgendaCommand.Add(text, null, date.days)
                is AgendaDates.Found.Day -> AgendaCommand.Add(text, date.date)
                else -> AgendaCommand.Add(text, today) // sem data (ou um período): hoje
            }
        }

        val removeAt = n.indexOfFirst { it in REMOVE }
        if (removeAt >= 0) {
            val rest = n.drop(removeAt + 1).filter { it !in GLUE }
            // pelo número do painel: "tira o segundo", "remove o item 3", "apaga o número dois"
            if (rest.size == 1) (ORDINAL[rest[0]] ?: rest[0].toIntOrNull())?.let { return AgendaCommand.Remove("", it) }
            if (rest.size == 2 && rest[0] in setOf("numero", "n")) {
                (rest[1].toIntOrNull() ?: NUMBER[rest[1]])?.let { return AgendaCommand.Remove("", it) }
            }
            val k = n.indexOfLast { it == "item" || it == "numero" }
            if (k > removeAt) (n.getOrNull(k + 1)?.let { it.toIntOrNull() ?: NUMBER[it] })?.let { return AgendaCommand.Remove("", it) }
            val text = itemText(o, n, removeAt, date)
            if (text.isBlank()) return null
            if (!hasMark && !exists(text)) return null
            return AgendaCommand.Remove(text, on = (date as? AgendaDates.Found.Day)?.date)
        }

        // "como está minha agenda essa semana", "o que eu tenho amanhã", "mostra a agenda"
        val asks = n.any { it in READ }
        val talksAboutWeek = date is AgendaDates.Found.Range && n.any { it == "minha" || it == "agenda" }
        val iHave = n.containsAll(listOf("que", "tenho")) && date != null
        if (asks && (hasMark || talksAboutWeek || iHave) && outside.all { it in QUESTION_OK }) {
            return when (date) {
                is AgendaDates.Found.Day -> AgendaCommand.Show(date.date, date.date)
                is AgendaDates.Found.Range -> AgendaCommand.Show(date.from, date.to)
                else -> {
                    val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    AgendaCommand.Show(monday, monday.plusDays(6))
                }
            }
        }
        return null
    }

    /** O pedido que a IA montou com a ferramenta "agenda" (datas em AAAA-MM-DD). null se faltar o essencial. */
    fun fromTool(acao: String, texto: String, data: String, dias: String, inicio: String, fim: String, numero: Int,
                 today: LocalDate): AgendaCommand? {
        fun date(s: String): LocalDate? = try { s.trim().takeIf { it.isNotEmpty() }?.let { LocalDate.parse(it) } } catch (_: Exception) { null }
        val text = texto.trim()
        val from = date(inicio)
        val to = date(fim) ?: from
        return when (normalize(acao)) {
            "mostrar" -> if (from != null && to != null && !to.isBefore(from)) AgendaCommand.Show(from, to) else {
                val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                AgendaCommand.Show(monday, monday.plusDays(6))
            }
            "adicionar" -> {
                if (text.isBlank()) return null
                val days = weekdayBits(dias)
                if (days != 0) AgendaCommand.Add(text, null, days) else AgendaCommand.Add(text, date(data) ?: today)
            }
            "remover" -> if (text.isNotBlank() || numero > 0) AgendaCommand.Remove(text, numero, date(data)) else null
            "limpar" -> AgendaCommand.Clear(from, to)
            else -> null
        }
    }

    /** "segunda,quarta" / "todos" / "dias uteis" -> bits de [Weekdays]. */
    fun weekdayBits(s: String): Int {
        val t = normalize(s)
        if (t.isBlank()) return 0
        if (t.contains("todos") || t.contains("todo dia")) return Weekdays.ALL
        if (t.contains("uteis")) return Weekdays.WORK
        val names = listOf("segunda", "terca", "quarta", "quinta", "sexta", "sabado", "domingo")
        var bits = 0
        names.forEachIndexed { i, name -> if (t.contains(name)) bits = bits or (1 shl i) }
        return bits
    }

    /** O compromisso: a frase sem o verbo, sem "na agenda" e sem a data. */
    private fun itemText(o: List<String>, n: List<String>, verbAt: Int, date: AgendaDates.Found?): String {
        val keep = BooleanArray(n.size) { true }
        keep[verbAt] = false
        if (date != null) for (k in date.start until date.end) keep[k] = false
        // "na minha agenda", "na lista de tarefas": a palavra-marca e a cola em volta dela
        for (k in n.indices) if (n[k] in MARK) {
            keep[k] = false
            var a = k - 1
            while (a >= 0 && n[a] in GLUE && n[a] !in MARK) { keep[a] = false; a-- }
            var b = k + 1
            while (b < n.size && n[b] in setOf("de", "da", "do") && n.getOrNull(b + 1) in MARK) { keep[b] = false; b++ }
        }
        // tudo antes do verbo que sobrou é enfeite ("capri", "pode") se a data veio antes ("dia 15 adiciona X")
        for (k in 0 until verbAt) if (n[k] in setOf("capri", "pode", "por", "favor", "voce", "me", "e")) keep[k] = false
        val idx = n.indices.filter { keep[it] }
        // corta de novo as pontas soltas ("que", "de", "por favor")
        var a = 0
        var b = idx.size
        while (a < b && n[idx[a]] in LEAD) a++
        while (b > a && n[idx[b - 1]] in TRAIL) b--
        return idx.subList(a, b).joinToString(" ") { o[it] }
    }
}
