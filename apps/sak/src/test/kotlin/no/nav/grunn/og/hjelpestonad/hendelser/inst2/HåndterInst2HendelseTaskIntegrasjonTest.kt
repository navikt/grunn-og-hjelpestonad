package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import com.ninjasquad.springmockk.MockkBean
import efterlatte.prosessering.ProcessingEngine
import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.Status
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.TaskRepository
import efterlatte.prosessering.TaskStep
import efterlatte.prosessering.spring.ProsesseringLivssyklus
import efterlatte.prosessering.taskSteg
import io.mockk.every
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingRepository
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.FagsakPerson
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Personident
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import no.nav.grunn.og.hjelpestonad.oppgave.OppgaveService
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.springframework.jdbc.core.JdbcTemplate
import java.time.YearMonth
import java.util.UUID
import kotlin.time.Duration

internal class HåndterInst2HendelseTaskIntegrasjonTest(
    private val håndterInst2HendelseTask: HåndterInst2HendelseTask,
    private val registrerteTaskSteg: List<TaskStep<*>>,
    private val taskRepository: TaskRepository,
    private val taskProdusent: TaskProdusent,
    private val fagsakPersonRepository: FagsakPersonRepository,
    private val fagsakRepository: FagsakRepository,
    private val behandlingRepository: BehandlingRepository,
    private val jdbcTemplate: JdbcTemplate,
) : SpringContextTest() {
    @MockkBean(relaxed = true)
    private lateinit var prosesseringLivssyklus: ProsesseringLivssyklus

    @MockkBean(relaxed = true)
    private lateinit var oppgaveService: OppgaveService

    @Test
    fun `spring registrerer ett steg for HåndterInst2HendelseTask`() {
        val registrerteNavn = registrerteTaskSteg.map { steg -> steg.type.navn }

        assertThat(registrerteNavn.filter { navn -> navn == HåndterInst2HendelseTask.TYPE.navn }).hasSize(1)
    }

    @Test
    fun `fagsak uten behandling fullføres uten kall til oppgaveService`() {
        køleggHåndterInst2HendelseTask(opprettFagsak().id)

        kjørHåndterInst2HendelseTask(håndterInst2HendelseTask)

        verify(exactly = 0) { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), idempotensUuid = any()) }
    }

    @Test
    fun `feil etter kallet til oppgaveService gir nytt forsøk med samme behandlingId og idempotensUuid, og tasken fullføres`() {
        val fagsak = opprettFagsak()
        val behandling =
            behandlingRepository.insert(Behandling(fagsakId = fagsak.id, status = BehandlingStatus.UTREDES, resultat = BehandlingResultat.IKKE_SATT))
        køleggHåndterInst2HendelseTask(fagsak.id)
        var antallKallTilOppgaveService = 0
        every { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), idempotensUuid = any()) } answers {
            antallKallTilOppgaveService++
            if (antallKallTilOppgaveService == 1) throw IllegalStateException("Simulert feil fra oppgave-API")
        }
        // Riktig retry-policy venter 30 sekunder før nytt forsøk. Testen bruker null ventetid.
        val håndterInst2HendelseTaskUtenVentetid =
            taskSteg(type = håndterInst2HendelseTask.type, retry = RetryPolicy(maxAntallFeil = 2) { Duration.ZERO }) { kontekst ->
                håndterInst2HendelseTask.utfor(kontekst)
            }

        kjørHåndterInst2HendelseTask(håndterInst2HendelseTaskUtenVentetid)

        val idempotensUuidsFraOppgaveService = mutableListOf<UUID>()
        verify(exactly = 2) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = behandling.id,
                idempotensUuid = capture(idempotensUuidsFraOppgaveService),
            )
        }
        val idempotensUuidFørsteForsøk = idempotensUuidsFraOppgaveService[0]
        val idempotensUuidAndreForsøk = idempotensUuidsFraOppgaveService[1]
        assertThat(idempotensUuidAndreForsøk).isEqualTo(idempotensUuidFørsteForsøk)
        assertThat(jdbcTemplate.queryForObject("SELECT antall_feil FROM prosessering_task WHERE type = ?", Int::class.java, HåndterInst2HendelseTask.TYPE.navn))
            .isEqualTo(1)
    }

    /** Kjører tasken i en motor og venter til den er FULLFØRT. Stopper den, feiler testen. */
    private fun kjørHåndterInst2HendelseTask(steg: TaskStep<HåndterInst2HendelseTaskData>) {
        val motor =
            ProcessingEngine(
                repo = taskRepository,
                produsent = taskProdusent,
                steg = listOf(steg),
                node = "inst2-test",
            )
        runBlocking {
            motor.start()
            try {
                withTimeout(10_000) {
                    while (true) {
                        val status =
                            jdbcTemplate.queryForObject("SELECT status FROM prosessering_task WHERE type = ?", String::class.java, HåndterInst2HendelseTask.TYPE.navn)
                        check(status != Status.STOPPET.name) { "HåndterInst2HendelseTask stoppet" }
                        if (status == Status.FULLFØRT.name) break
                        delay(25)
                    }
                }
            } finally {
                motor.stop()
            }
        }
    }

    private fun køleggHåndterInst2HendelseTask(fagsakId: UUID) {
        taskProdusent.opprettIEgenTransaksjon(
            type = håndterInst2HendelseTask.type,
            payload =
                HåndterInst2HendelseTaskData(
                    hendelseId = HENDELSE_ID,
                    fagsakId = fagsakId,
                    publiseringsmåned = YearMonth.of(2026, 6),
                ),
        )
    }

    private fun opprettFagsak(): Fagsak {
        val fagsakPerson = fagsakPersonRepository.insert(FagsakPerson(identer = setOf(Personident(NORSKIDENT))))
        return fagsakRepository.insert(Fagsak(fagsakPersonId = fagsakPerson.id, stønadstype = StønadType.GRUNNSTØNAD))
    }

    private companion object {
        const val HENDELSE_ID = 42L

        // Syntetisk fnr.
        const val NORSKIDENT = "12345678901"
    }
}
