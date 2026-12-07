package com.capri.assistente

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Um contato com mensagem pronta e os dias da semana em que ela vai ("as pessoas de hoje"). */
data class ScheduledMessage(
    val id: Long,
    val name: String,
    val phone: String, // só dígitos, com DDI (ex.: 5541999999999)
    val text: String,
    val days: Int, // máscara de bits, veja [Weekdays]
    val lastSent: String = "", // dia (yyyy-MM-dd) do último envio confirmado
)

/** Dias da semana como bits: segunda = 1, terça = 2 ... domingo = 64. */
object Weekdays {
    val SHORT = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")

    /** Índice de hoje: 0 = segunda ... 6 = domingo. */
    fun todayIndex(cal: Calendar = Calendar.getInstance()): Int = (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7

    fun todayBit(): Int = 1 shl todayIndex()

    /** "Seg, Qua e Sex" */
    fun label(days: Int): String {
        val names = SHORT.filterIndexed { i, _ -> days and (1 shl i) != 0 }
        return when {
            names.isEmpty() -> "nenhum dia"
            days == 127 -> "todos os dias"
            else -> spokenList(names)
        }
    }
}

/** "a, b e c" */
fun spokenList(parts: List<String>): String =
    if (parts.size <= 1) parts.joinToString() else parts.dropLast(1).joinToString(", ") + " e " + parts.last()

/**
 * Número como o WhatsApp quer (só dígitos, com DDI). "+" ou "00" na frente = já tem DDI;
 * senão, número com DDD (10 ou 11 dígitos) é tratado como brasileiro e ganha o 55.
 */
fun toWaNumber(raw: String): String {
    val t = raw.trim()
    val digits = t.filter { it.isDigit() }
    if (t.startsWith("+")) return digits
    if (digits.startsWith("00")) return digits.trimStart('0')
    val local = digits.trimStart('0')
    return if (local.length in 10..11) "55$local" else local
}

/** Contatos com mensagem pronta: um arquivo JSON no celular. Salvo na hora, sem depender do botão "Salvar". */
class MessageStore(ctx: Context) {
    private val file = File(ctx.filesDir, "mensagens.json")

    fun all(): List<ScheduledMessage> = synchronized(LOCK) { read() }

    /** Acrescenta (id 0 = novo) ou troca pelo mesmo id. */
    fun save(m: ScheduledMessage) = synchronized(LOCK) {
        val list = read().toMutableList()
        val i = list.indexOfFirst { it.id == m.id && m.id != 0L }
        if (i >= 0) list[i] = m else list += m.copy(id = nextId(list))
        write(list)
    }

    fun remove(id: Long) = synchronized(LOCK) { write(read().filter { it.id != id }) }

    /** Marca como enviado hoje, para o pedido repetido do mesmo dia pular essa pessoa. */
    fun markSent(id: Long) = synchronized(LOCK) {
        write(read().map { if (it.id == id) it.copy(lastSent = todayKey()) else it })
    }

    /** Todos os de hoje, tenham ou não sido enviados. */
    fun forToday(): List<ScheduledMessage> = all().filter { it.days and Weekdays.todayBit() != 0 }

    /** Os de hoje que ainda não foram enviados hoje. */
    fun dueToday(): List<ScheduledMessage> = forToday().filter { it.lastSent != todayKey() }

    private fun nextId(list: List<ScheduledMessage>): Long = (list.maxOfOrNull { it.id } ?: 0L) + 1L

    private fun read(): List<ScheduledMessage> = try {
        if (!file.exists()) emptyList() else {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            (0 until arr.length()).map { arr.getJSONObject(it) }.map {
                ScheduledMessage(
                    id = it.optLong("id"), name = it.optString("name"), phone = it.optString("phone"),
                    text = it.optString("text"), days = it.optInt("days"), lastSent = it.optString("lastSent"),
                )
            }
        }
    } catch (_: Exception) { emptyList() }

    private fun write(list: List<ScheduledMessage>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("phone", it.phone)
                .put("text", it.text).put("days", it.days).put("lastSent", it.lastSent))
        }
        file.writeText(arr.toString(), Charsets.UTF_8)
    }

    companion object {
        private val LOCK = Any() // a tela, o serviço da conversa e o de acessibilidade mexem no mesmo arquivo

        fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    }
}
