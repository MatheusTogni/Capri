package com.capri.assistente

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.time.LocalDate

class AgendaParserTest {
    // quarta-feira
    private val today = LocalDate.of(2026, 12, 9)

    private fun parse(s: String, exists: Boolean = false) = AgendaParser.parse(s, today) { exists }

    @Test fun diaPorExtensoComMes() =
        assertEquals(AgendaCommand.Add("X", LocalDate.of(2026, 12, 15)), parse("dia quinze de dezembro adiciona na agenda tarefa X"))

    @Test fun recorrenteTodaQuarta() =
        assertEquals(AgendaCommand.Add("mandar mensagem pro Gabriel", null, 4),
            parse("adicione na minha agenda toda quarta mandar mensagem pro Gabriel"))

    @Test fun recorrenteSegundaESexta() =
        assertEquals(AgendaCommand.Add("academia", null, 1 or 16), parse("adiciona na agenda toda segunda e sexta academia"))

    @Test fun comBarra() =
        assertEquals(AgendaCommand.Add("dentista", LocalDate.of(2026, 12, 15)), parse("anota na agenda pra 15/12 dentista"))

    @Test fun amanha() =
        assertEquals(AgendaCommand.Add("comprar pão", LocalDate.of(2026, 12, 10)), parse("adiciona na agenda amanhã comprar pão"))

    @Test fun sextaDestaSemana() =
        assertEquals(AgendaCommand.Add("reunião", LocalDate.of(2026, 12, 11)), parse("adiciona na agenda sexta reunião"))

    @Test fun sextaQueVem() =
        assertEquals(AgendaCommand.Add("reunião", LocalDate.of(2026, 12, 18)), parse("adiciona na agenda sexta que vem reunião"))

    @Test fun semDataVaiParaHoje() =
        assertEquals(AgendaCommand.Add("pagar a luz", today), parse("Capri, adiciona na agenda pagar a luz por favor"))

    @Test fun mostrarSemana() =
        assertEquals(AgendaCommand.Show(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13)),
            parse("como está minha agenda essa semana"))

    @Test fun mostrarSemanaQueVem() =
        assertEquals(AgendaCommand.Show(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20)),
            parse("mostra a agenda da semana que vem"))

    @Test fun oQueTenhoAmanha() =
        assertEquals(AgendaCommand.Show(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10)), parse("o que eu tenho amanhã"))

    @Test fun removerPeloNumero() = assertEquals(AgendaCommand.Remove("", 2), parse("remove o segundo"))

    @Test fun removerItemNumero() = assertEquals(AgendaCommand.Remove("", 3), parse("tira o item 3 da agenda"))

    @Test fun removerPeloNomeNumDia() =
        assertEquals(AgendaCommand.Remove("reunião", on = LocalDate.of(2026, 12, 11)), parse("cancela a reunião de sexta na agenda"))

    @Test fun removerSemAgendaSoSeExistir() {
        assertNull(parse("risca pão", exists = false))
        assertEquals(AgendaCommand.Remove("pão"), parse("risca pão", exists = true))
    }

    @Test fun limparDia() =
        assertEquals(AgendaCommand.Clear(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10)), parse("limpa a agenda de amanhã"))

    @Test fun limparTudo() = assertEquals(AgendaCommand.Clear(null, null), parse("apaga tudo da agenda"))

    @Test fun outrosPedidosNaoSaoAgenda() {
        assertNull(parse("que horas são"))
        assertNull(parse("quais filmes estão na lista do oscar"))
        assertNull(parse("liga pra minha mãe amanhã"))
    }

    @Test fun ferramentaDaIa() {
        assertEquals(AgendaCommand.Add("academia", null, 4),
            AgendaParser.fromTool("adicionar", "academia", "", "quarta", "", "", 0, today))
        assertEquals(AgendaCommand.Add("dentista", LocalDate.of(2026, 12, 20)),
            AgendaParser.fromTool("adicionar", "dentista", "2026-12-20", "", "", "", 0, today))
        assertEquals(AgendaCommand.Show(LocalDate.of(2026, 12, 7), LocalDate.of(2026, 12, 13)),
            AgendaParser.fromTool("mostrar", "", "", "", "", "", 0, today))
        assertNull(AgendaParser.fromTool("adicionar", "", "", "", "", "", 0, today))
    }
}

class AgendaDatesTest {
    private val today = LocalDate.of(2026, 12, 9)

    private fun day(s: String) = (AgendaDates.find(normalize(AgendaDates.expandSlashes(s)).split(" "), today) as AgendaDates.Found.Day).date
    private fun every(s: String) = (AgendaDates.find(normalize(s).split(" "), today) as AgendaDates.Found.Every).days

    @Test fun datas() {
        assertEquals(LocalDate.of(2027, 1, 1), day("dia primeiro de janeiro"))
        assertEquals(LocalDate.of(2026, 12, 23), day("dia vinte e três"))
        assertEquals(LocalDate.of(2026, 12, 31), day("dia trinta e um"))
        assertEquals(LocalDate.of(2027, 1, 5), day("dia 5")) // dia 5 de dezembro já passou
        assertEquals(LocalDate.of(2027, 3, 2), day("2 de março"))
        assertEquals(LocalDate.of(2027, 2, 10), day("10/02/2027"))
        assertEquals(today, day("hoje"))
        assertEquals(today, day("quarta")) // hoje é quarta
        assertEquals(LocalDate.of(2026, 12, 11), day("depois de amanhã"))
        assertEquals(LocalDate.of(2026, 12, 14), day("segunda-feira"))
    }

    @Test fun repeticoes() {
        assertEquals(4, every("toda quarta"))
        assertEquals(1 or 4 or 16, every("todas as segundas, quartas e sextas"))
        assertEquals(Weekdays.ALL, every("todo dia"))
        assertEquals(Weekdays.WORK, every("dias úteis"))
        assertEquals(32, every("nos sábados"))
    }

    @Test fun nomesFalados() {
        assertEquals("toda quarta", Weekdays.spoken(4))
        assertEquals("todo sábado e domingo", Weekdays.spoken(32 or 64))
        assertEquals("amanhã", AgendaDates.spoken(LocalDate.of(2026, 12, 10), today))
        assertEquals("terça, 15 de dezembro", AgendaDates.spoken(LocalDate.of(2026, 12, 15), today))
    }
}

class AgendaStoreTest {
    @get:Rule val tmp = TemporaryFolder()
    private val today = LocalDate.of(2026, 12, 9)

    @Test fun migraTarefasEMensagens() {
        val dir = tmp.newFolder()
        File(dir, "tarefas.txt").writeText("comprar pão\n\nligar pro banco\n")
        File(dir, "mensagens.json").writeText("""[{"id":1,"name":"Ana","phone":"5541999999999","text":"oi","days":4,"lastSent":""}]""")
        val items = AgendaStore(dir).all(today)
        assertEquals(3, items.size)
        val ana = items.single { it.recurring }
        assertEquals("Mandar mensagem para Ana", ana.text)
        assertEquals(4, ana.days)
        assertTrue(items.filter { !it.recurring }.all { it.date == today })
        assertFalse(File(dir, "tarefas.txt").exists())
        assertFalse(File(dir, "mensagens.json").exists())
        assertEquals(3, AgendaStore(dir).all(today).size) // não migra de novo
    }

    @Test fun painelNumeraERemovePeloNumero() {
        val store = AgendaStore(tmp.newFolder())
        store.add("mandar mensagem pro Gabriel", null, 4, today) // toda quarta
        store.add("dentista", LocalDate.of(2026, 12, 10), 0, today)
        val week = store.currentWeek(today)
        assertEquals("mandar mensagem pro Gabriel", week.byNumber(1)?.text) // quarta 9
        assertEquals("dentista", week.byNumber(2)?.text) // quinta 10
        val r = store.run(AgendaCommand.Remove("", 2), today, week)
        assertEquals("Pronto, tirei dentista.", r.text)
        assertEquals(1, store.all(today).size)
    }

    @Test fun recorrenteApareceTodaSemana() {
        val store = AgendaStore(tmp.newFolder())
        store.add("academia", null, 1, today) // toda segunda
        val next = store.view(LocalDate.of(2026, 12, 14), LocalDate.of(2026, 12, 20), today)
        assertEquals(1, next.count)
        assertEquals(LocalDate.of(2026, 12, 14), next.days.first { it.items.isNotEmpty() }.date)
    }

    @Test fun respostas() {
        val store = AgendaStore(tmp.newFolder())
        assertEquals("Anotado para amanhã: Dentista.",
            store.run(AgendaCommand.Add("dentista", LocalDate.of(2026, 12, 10)), today, null).text)
        assertEquals("Isso já está na agenda.",
            store.run(AgendaCommand.Add("Dentista", LocalDate.of(2026, 12, 10)), today, null).text)
        assertEquals("Anotado toda quarta: Mandar mensagem pro Gabriel.",
            store.run(AgendaCommand.Add("mandar mensagem pro Gabriel", null, 4), today, null).text)
        assertEquals("Amanhã você tem 1 compromisso: Dentista.",
            store.run(AgendaCommand.Show(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 10)), today, null).text)
        val clear = store.run(AgendaCommand.Clear(null, null), today, null)
        assertEquals(AgendaCommand.Clear(null, null), clear.confirmClear)
        assertEquals("Tá bom, não apaguei nada.", store.confirmClear("não", clear.confirmClear!!, today).text)
        store.confirmClear("sim, pode apagar", clear.confirmClear!!, today)
        assertTrue(store.all(today).isEmpty())
    }
}

class MoodTest {
    @Test fun etiqueta() {
        assertEquals(Pose.RINDO to "Essa foi boa!", Mood.split("[rindo] Essa foi boa!"))
        assertEquals(Pose.ANIMADA to "Vai fazer sol!", Mood.split("  [Animada]Vai fazer sol!"))
        assertEquals(null to "Sem humor.", Mood.split("Sem humor."))
        assertEquals(null to "oi", Mood.split("[xyz] oi"))
    }
}
