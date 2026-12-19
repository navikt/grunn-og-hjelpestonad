package no.nav.grunn.og.hjelpestonad.hendelser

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
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

class VurderKonsekvensForYtelseOppgaveServiceTest {
    private val fagsakId = UUID.randomUUID()
    private val publiseringsmåned = YearMonth.of(2026, 2)
    private val idempotensUuid = UUID.randomUUID()

    // Strenge mocks: et oppslag testen ikke har satt opp, feiler testen.
    private val behandlingService = mockk<BehandlingService>()
    private val utbetalingsoppdragService = mockk<UtbetalingsoppdragService>()
    private val oppgaveService = mockk<OppgaveService>(relaxed = true)
    private val vurderKonsekvensForYtelseOppgaveService =
        VurderKonsekvensForYtelseOppgaveService(
            behandlingService = behandlingService,
            utbetalingsoppdragService = utbetalingsoppdragService,
            oppgaveService = oppgaveService,
        )

    @Test
    fun `åpen behandling velges uten å slå opp siste iverksatte behandling eller andeler`() {
        val iverksattBehandling = iverksattBehandling(opprettetTid = LocalDateTime.of(2025, 1, 1, 10, 0))
        val åpenBehandling = behandling(status = BehandlingStatus.UTREDES, opprettetTid = LocalDateTime.of(2026, 1, 1, 10, 0))
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(iverksattBehandling, åpenBehandling)
        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse()

        verify(exactly = 1) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = åpenBehandling.id,
                beskrivelse = BESKRIVELSE,
                idempotensUuid = idempotensUuid,
            )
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
        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse()

        verify(exactly = 1) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = iverksattBehandling.id,
                beskrivelse = BESKRIVELSE,
                idempotensUuid = idempotensUuid,
            )
        }
    }

    @Test
    fun `oppretter ikke oppgave når siste iverksatte behandling ikke har løpende ytelse`() {
        val iverksattBehandling = iverksattBehandling()
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(iverksattBehandling)
        every { behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId) } returns iverksattBehandling
        every { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = iverksattBehandling.id) } returns
            listOf(andel(tom = LocalDate.of(2025, 1, 31)))

        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse()

        verify(exactly = 0) { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), beskrivelse = any(), idempotensUuid = any()) }
    }

    @Test
    fun `oppretter ikke oppgave og slår ikke opp andeler uten åpen eller iverksatt behandling`() {
        val avslåttBehandling = behandling(status = BehandlingStatus.FERDIGSTILT, resultat = BehandlingResultat.AVSLÅTT)
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(avslåttBehandling)
        every { behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId) } returns null

        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse()

        verify(exactly = 0) { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = any()) }
        verify(exactly = 0) { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), beskrivelse = any(), idempotensUuid = any()) }
    }

    @Test
    fun `dødsfall gir oppgave på siste iverksatte behandling når den har utbetaling etter dødsmåneden`() {
        val iverksattBehandling = iverksattBehandling()
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(iverksattBehandling)
        every { behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId) } returns iverksattBehandling
        every { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = iverksattBehandling.id) } returns
            listOf(andel(tom = LocalDate.of(2025, 1, 31)))

        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(dødsdato = LocalDate.of(2024, 12, 15))

        verify(exactly = 1) {
            oppgaveService.opprettVurderKonsekvensForYtelseOppgave(
                behandlingId = iverksattBehandling.id,
                beskrivelse = BESKRIVELSE,
                idempotensUuid = idempotensUuid,
            )
        }
    }

    @Test
    fun `dødsfall gir ikke oppgave når ytelsen sluttet i dødsmåneden`() {
        val iverksattBehandling = iverksattBehandling()
        every { behandlingService.hentBehandlingerFraFagsak(fagsakId = fagsakId) } returns listOf(iverksattBehandling)
        every { behandlingService.finnSisteIverksatteBehandling(fagsakId = fagsakId) } returns iverksattBehandling
        every { utbetalingsoppdragService.hentUtbetalingsandeler(behandlingId = iverksattBehandling.id) } returns
            listOf(andel(tom = LocalDate.of(2024, 12, 31)))

        opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(dødsdato = LocalDate.of(2024, 12, 15))

        verify(exactly = 0) { oppgaveService.opprettVurderKonsekvensForYtelseOppgave(behandlingId = any(), beskrivelse = any(), idempotensUuid = any()) }
    }

    private fun opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(dødsdato: LocalDate) {
        vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerUtbetalingEtterDødsmåneden(
            fagsakId = fagsakId,
            dødsdato = dødsdato,
            beskrivelse = BESKRIVELSE,
            idempotensUuid = idempotensUuid,
        )
    }

    private fun opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse() {
        vurderKonsekvensForYtelseOppgaveService.opprettOppgaveHvisFagsakenHarÅpenBehandlingEllerLøpendeYtelse(
            fagsakId = fagsakId,
            publiseringsmåned = publiseringsmåned,
            beskrivelse = BESKRIVELSE,
            idempotensUuid = idempotensUuid,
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

    private companion object {
        const val BESKRIVELSE = "Bruker har fått registrert en hendelse"
    }
}
