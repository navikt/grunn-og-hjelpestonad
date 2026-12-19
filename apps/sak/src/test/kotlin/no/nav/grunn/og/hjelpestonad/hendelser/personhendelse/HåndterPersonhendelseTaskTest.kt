package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import efterlatte.prosessering.Status
import efterlatte.prosessering.Task
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.Transaksjon
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.hendelser.VurderKonsekvensForYtelseOppgaveService
import no.nav.grunn.og.hjelpestonad.pdl.Dødsfall
import no.nav.grunn.og.hjelpestonad.pdl.PdlService
import no.nav.grunn.og.hjelpestonad.task.idempotensUuid
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class HåndterPersonhendelseTaskTest {
    private val fagsakService = mockk<FagsakService>()
    private val pdlService = mockk<PdlService>()
    private val vurderKonsekvensForYtelseOppgaveService = mockk<VurderKonsekvensForYtelseOppgaveService>(relaxed = true)
    private val håndterPersonhendelseTask =
        HåndterPersonhendelseTask(
            fagsakService = fagsakService,
            pdlService = pdlService,
            vurderKonsekvensForYtelseOppgaveService = vurderKonsekvensForYtelseOppgaveService,
        )

    private val håndterPersonhendelseTaskData =
        HåndterPersonhendelseTaskData(
            hendelseId = "hendelse-42",
            fagsakId = UUID.randomUUID(),
            personhendelsetype = Personhendelsetype.DØDSFALL,
        )

    @BeforeEach
    fun setUp() {
        every { fagsakService.hentAktivIdent(fagsakId = håndterPersonhendelseTaskData.fagsakId) } returns AKTIV_IDENT
    }

    @Test
    fun `dødsfall i PDL gir fagsak, dødsdato, beskrivelse om dødsfall og UUID fra tasken videre`() {
        every { pdlService.hentGjeldendeDødsfallMedMaskinToken(personident = AKTIV_IDENT) } returns listOf(Dødsfall(dødsdato = LocalDate.of(2025, 11, 20)))
        val taskKontekst = kontekst(håndterPersonhendelseTaskData)

        håndterPersonhendelseTask.utfor(taskKontekst)

        verify(exactly = 1) {
            vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(
                fagsakId = håndterPersonhendelseTaskData.fagsakId,
                dødsdato = LocalDate.of(2025, 11, 20),
                beskrivelse = "Bruker har fått endret opplysning om dødsfall i PDL",
                idempotensUuid = taskKontekst.idempotensUuid(),
            )
        }
    }

    @Test
    fun `dødsfall uten dødsdato i PDL legger samme hendelse i kø på nytt om en dag og lager ingen oppgave`() {
        every { pdlService.hentGjeldendeDødsfallMedMaskinToken(personident = AKTIV_IDENT) } returns listOf(Dødsfall(dødsdato = null))
        val taskKontekst =
            mockk<TaskKontekst<HåndterPersonhendelseTaskData>>(relaxed = true) {
                every { payload } returns håndterPersonhendelseTaskData
            }
        val førKjøring = Instant.now()

        håndterPersonhendelseTask.utfor(taskKontekst)

        verify(exactly = 1) {
            taskKontekst.opprettNesteTask(
                HåndterPersonhendelseTask.TYPE,
                håndterPersonhendelseTaskData,
                match { triggerTid -> !triggerTid.isBefore(førKjøring.plus(Duration.ofDays(1))) && !triggerTid.isAfter(Instant.now().plus(Duration.ofDays(1))) },
                any(),
            )
        }
        verify(exactly = 0) {
            vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(
                fagsakId = any(),
                dødsdato = any(),
                beskrivelse = any(),
                idempotensUuid = any(),
            )
        }
    }

    @Test
    fun `personen er ikke registrert som død i PDL, for eksempel etter annullering, og det lages ingen oppgave`() {
        every { pdlService.hentGjeldendeDødsfallMedMaskinToken(personident = AKTIV_IDENT) } returns emptyList()

        håndterPersonhendelseTask.utfor(kontekst(håndterPersonhendelseTaskData))

        verify(exactly = 0) {
            vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(
                fagsakId = any(),
                dødsdato = any(),
                beskrivelse = any(),
                idempotensUuid = any(),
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

    companion object {
        private const val AKTIV_IDENT = "12345678910"
    }
}
