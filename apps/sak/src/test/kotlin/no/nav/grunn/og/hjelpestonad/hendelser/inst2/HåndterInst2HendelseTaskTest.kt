package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import efterlatte.prosessering.Status
import efterlatte.prosessering.Task
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.Transaksjon
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.felles.sporbar.Sporbar
import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpYtelsestype
import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import no.nav.grunn.og.hjelpestonad.oppdrag.UtbetalingsoppdragService
import no.nav.grunn.og.hjelpestonad.oppgave.OppgaveService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

class HåndterInst2HendelseTaskTest {
    private val fagsakId = UUID.randomUUID()
    private val publiseringsmåned = YearMonth.of(2026, 2)

    // Strenge mocks: et oppslag testen ikke har satt opp, feiler testen.
    private val behandlingService = mockk<BehandlingService>()
    private val utbetalingsoppdragService = mockk<UtbetalingsoppdragService>()
    private val oppgaveService = mockk<OppgaveService>(relaxed = true)
    private val håndterInst2HendelseTask =
        HåndterInst2HendelseTask(
            behandlingService = behandlingService,
            utbetalingsoppdragService = utbetalingsoppdragService,
            oppgaveService = oppgaveService,
        )

    @Test
    fun `åpen behandling velges uten å slå opp siste iverksatte behandling eller andeler`() {
        val iverksattBehandling = iverksattBehandling(opprettetTid = LocalDateTime.of(2025, 1, 1, 10, 0))
        val åpenBehandling = behandling(status = BehandlingStatus.UTREDES, opprettetTid = LocalDateTime.of(2026, 1, 1, 10, 0))
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(iverksattBehandling, åpenBehandling)

        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))

        verify(exactly = 1) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = åpenBehandling.id, idempotensUuid = any())
        }
        verify(exactly = 0) { behandlingService.finnSisteIverksatteBehandling(fagsakId = any()) }
        verify(exactly = 0) { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = any()) }
    }

    @Test
    fun `uten åpen behandling velges siste iverksatte behandling når ytelsen er løpende`() {
        val iverksattBehandling = iverksattBehandling()
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(iverksattBehandling)
        every { behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId) } returns iverksattBehandling
        every { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = iverksattBehandling.id) } returns listOf(andel(tom = null))

        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))

        verify(exactly = 1) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = iverksattBehandling.id, idempotensUuid = any())
        }
    }

    @Test
    fun `oppretter ikke oppgave når siste iverksatte behandling ikke har løpende ytelse`() {
        val iverksattBehandling = iverksattBehandling()
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(iverksattBehandling)
        every { behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId) } returns iverksattBehandling
        every { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = iverksattBehandling.id) } returns
            listOf(andel(tom = LocalDate.of(2025, 1, 31)))

        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))

        verify(exactly = 0) { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), idempotensUuid = any()) }
    }

    @Test
    fun `oppretter ikke oppgave og slår ikke opp andeler uten åpen eller iverksatt behandling`() {
        val avslåttBehandling = behandling(status = BehandlingStatus.FERDIGSTILT, resultat = BehandlingResultat.AVSLÅTT)
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(avslåttBehandling)
        every { behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId) } returns null

        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))

        verify(exactly = 0) { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = any()) }
        verify(exactly = 0) { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), idempotensUuid = any()) }
    }

    @Test
    fun `idempotensUuid er avledet av task-typen og task-id 7`() {
        val åpenBehandling = stubÅpenBehandlingPåFagsaken()

        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))

        verify(exactly = 1) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = åpenBehandling.id,
                idempotensUuid = UUID.nameUUIDFromBytes("grunn-og-hjelpestonad:HåndterInst2HendelseTask:7".toByteArray()),
            )
        }
    }

    @Test
    fun `samme task-id gir samme uuid ved nytt forsøk`() {
        val åpenBehandling = stubÅpenBehandlingPåFagsaken()

        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))
        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))

        val idempotensUuidsFraOppgaveService = mutableListOf<UUID>()
        verify(exactly = 2) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = åpenBehandling.id,
                idempotensUuid = capture(idempotensUuidsFraOppgaveService),
            )
        }
        val idempotensUuidFørsteForsøk = idempotensUuidsFraOppgaveService[0]
        val idempotensUuidAndreForsøk = idempotensUuidsFraOppgaveService[1]
        assertThat(idempotensUuidAndreForsøk).isEqualTo(idempotensUuidFørsteForsøk)
    }

    @Test
    fun `samme task-id gir samme uuid ved nytt forsøk etter at oppgaveService kastet feil`() {
        val åpenBehandling = stubÅpenBehandlingPåFagsaken()
        var antallKallTilOppgaveService = 0
        every { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), idempotensUuid = any()) } answers {
            antallKallTilOppgaveService++
            if (antallKallTilOppgaveService == 1) throw IllegalStateException("Simulert feil fra oppgave-API")
        }

        assertThatThrownBy { håndterInst2HendelseTask.utfor(kontekst(taskId = 7L)) }.isInstanceOf(IllegalStateException::class.java)
        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))

        val idempotensUuidsFraOppgaveService = mutableListOf<UUID>()
        verify(exactly = 2) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = åpenBehandling.id,
                idempotensUuid = capture(idempotensUuidsFraOppgaveService),
            )
        }
        val idempotensUuidFørsteForsøk = idempotensUuidsFraOppgaveService[0]
        val idempotensUuidAndreForsøk = idempotensUuidsFraOppgaveService[1]
        assertThat(idempotensUuidAndreForsøk).isEqualTo(idempotensUuidFørsteForsøk)
    }

    @Test
    fun `ulik task-id gir ulik uuid`() {
        val åpenBehandling = stubÅpenBehandlingPåFagsaken()

        håndterInst2HendelseTask.utfor(kontekst(taskId = 7L))
        håndterInst2HendelseTask.utfor(kontekst(taskId = 8L))

        val idempotensUuidsFraOppgaveService = mutableListOf<UUID>()
        verify(exactly = 2) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = åpenBehandling.id,
                idempotensUuid = capture(idempotensUuidsFraOppgaveService),
            )
        }
        val idempotensUuidTaskId7 = idempotensUuidsFraOppgaveService[0]
        val idempotensUuidTaskId8 = idempotensUuidsFraOppgaveService[1]
        assertThat(idempotensUuidTaskId8).isNotEqualTo(idempotensUuidTaskId7)
    }

    private fun stubÅpenBehandlingPåFagsaken(): Behandling {
        val åpenBehandling = behandling()
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(åpenBehandling)
        return åpenBehandling
    }

    private fun kontekst(taskId: Long): TaskKontekst<HåndterInst2HendelseTaskData> {
        val håndterInst2HendelseTaskData =
            HåndterInst2HendelseTaskData(hendelseId = 42L, fagsakId = fagsakId, publiseringsmåned = publiseringsmåned)
        return TaskKontekst(
            task =
                Task(
                    id = taskId,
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

    private fun iverksattBehandling(opprettetTid: LocalDateTime = LocalDateTime.of(2025, 6, 1, 12, 0)) =
        behandling(
            status = BehandlingStatus.FERDIGSTILT,
            resultat = BehandlingResultat.INNVILGET,
            opprettetTid = opprettetTid,
        )

    private fun behandling(
        status: BehandlingStatus = BehandlingStatus.UTREDES,
        resultat: BehandlingResultat = BehandlingResultat.IKKE_SATT,
        opprettetTid: LocalDateTime = LocalDateTime.of(2025, 6, 1, 12, 0),
    ) = Behandling(
        fagsakId = fagsakId,
        status = status,
        resultat = resultat,
        sporbar = Sporbar(opprettetTid = opprettetTid),
    )

    private fun andel(tom: LocalDate?) =
        Utbetalingsandel(
            fom = LocalDate.of(2024, 1, 1),
            tom = tom,
            beløp = 1000,
            ytelsestype = GrunnOgHjelpYtelsestype.GRUNNSTØNAD,
            periodeId = 0L,
            forrigePeriodeId = null,
            kildeBehandlingId = UUID.randomUUID(),
        )
}
