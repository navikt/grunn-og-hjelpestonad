package no.nav.grunn.og.hjelpestonad.hendelser.inst2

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

class HåndterInst2HendelseTaskTest {
    private val vurderKonsekvensForYtelseOppgaveService = mockk<VurderKonsekvensForYtelseOppgaveService>(relaxed = true)
    private val håndterInst2HendelseTask = HåndterInst2HendelseTask(vurderKonsekvensForYtelseOppgaveService = vurderKonsekvensForYtelseOppgaveService)

    @Test
    fun `sender fagsak, publiseringsmåned, beskrivelse om institusjonsopphold og UUID fra tasken videre`() {
        val håndterInst2HendelseTaskData =
            HåndterInst2HendelseTaskData(hendelseId = 42L, fagsakId = UUID.randomUUID(), publiseringsmåned = YearMonth.of(2026, 2))
        val taskKontekst = kontekst(håndterInst2HendelseTaskData)

        håndterInst2HendelseTask.utfor(taskKontekst)

        verify(exactly = 1) {
            vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
                fagsakId = håndterInst2HendelseTaskData.fagsakId,
                publiseringsmåned = håndterInst2HendelseTaskData.publiseringsmåned,
                beskrivelse = "Bruker har fått registrert institusjonsopphold",
                idempotensUuid = taskKontekst.idempotensUuid(),
            )
        }
    }

    private fun kontekst(håndterInst2HendelseTaskData: HåndterInst2HendelseTaskData): TaskKontekst<HåndterInst2HendelseTaskData> =
        TaskKontekst(
            task =
                Task(
                    id = 7L,
                    type = HåndterInst2HendelseTask.TYPE.navn,
                    status = Status.KJØRER,
                    payload = HåndterInst2HendelseTask.TYPE.serialiser(håndterInst2HendelseTaskData),
                    triggerTid = Instant.now(),
                    opprettetTid = Instant.now(),
                    plukketTid = null,
                    antallFeil = 0,
                    stoppaarsak = null,
                    versjon = 0,
                    sistEndretTid = Instant.now(),
                ),
            payload = håndterInst2HendelseTaskData,
            transaksjon = mockk<Transaksjon>(),
            produsent = mockk<TaskProdusent>(),
        )
}
