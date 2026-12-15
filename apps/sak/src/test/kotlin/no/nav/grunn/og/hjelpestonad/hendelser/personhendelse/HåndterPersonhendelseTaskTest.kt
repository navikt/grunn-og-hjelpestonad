package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import efterlatte.prosessering.Status
import efterlatte.prosessering.Task
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.Transaksjon
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.hendelser.VurderKonsekvensForYtelseOppgaveService
import no.nav.grunn.og.hjelpestonad.task.idempotensUuid
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.YearMonth
import java.util.UUID

class HåndterPersonhendelseTaskTest {
    private val vurderKonsekvensForYtelseOppgaveService = mockk<VurderKonsekvensForYtelseOppgaveService>(relaxed = true)
    private val håndterPersonhendelseTask = HåndterPersonhendelseTask(vurderKonsekvensForYtelseOppgaveService = vurderKonsekvensForYtelseOppgaveService)

    @Test
    fun `dødsfall sender fagsak, publiseringsmåned, beskrivelse om dødsfall og UUID fra tasken videre`() {
        val håndterPersonhendelseTaskData =
            HåndterPersonhendelseTaskData(
                hendelseId = "hendelse-42",
                fagsakId = UUID.randomUUID(),
                personhendelsetype = Personhendelsetype.DØDSFALL,
                publiseringsmåned = YearMonth.of(2026, 2),
            )
        val taskKontekst = kontekst(håndterPersonhendelseTaskData)

        håndterPersonhendelseTask.utfor(taskKontekst)

        verify(exactly = 1) {
            vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
                fagsakId = håndterPersonhendelseTaskData.fagsakId,
                publiseringsmåned = håndterPersonhendelseTaskData.publiseringsmåned,
                beskrivelse = "Bruker har fått endret opplysning om dødsfall i PDL",
                idempotensUuid = taskKontekst.idempotensUuid(),
            )
        }
    }

    private fun kontekst(håndterPersonhendelseTaskData: HåndterPersonhendelseTaskData): TaskKontekst<HåndterPersonhendelseTaskData> =
        TaskKontekst(
            task =
                Task(
                    id = 7L,
                    type = HåndterPersonhendelseTask.TYPE.navn,
                    status = Status.KJØRER,
                    payload = HåndterPersonhendelseTask.TYPE.serialiser(håndterPersonhendelseTaskData),
                    triggerTid = Instant.now(),
                    opprettetTid = Instant.now(),
                    plukketTid = null,
                    antallFeil = 0,
                    stoppaarsak = null,
                    versjon = 0,
                    sistEndretTid = Instant.now(),
                ),
            payload = håndterPersonhendelseTaskData,
            transaksjon = mockk<Transaksjon>(),
            produsent = mockk<TaskProdusent>(),
        )
}
