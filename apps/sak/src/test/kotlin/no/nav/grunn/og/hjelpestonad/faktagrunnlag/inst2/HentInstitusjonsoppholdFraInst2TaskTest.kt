package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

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
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.http.HttpStatus
import java.time.Instant
import java.util.UUID

class HentInstitusjonsoppholdFraInst2TaskTest {
    private val behandlingService = mockk<BehandlingService>()
    private val inst2FaktagrunnlagService = mockk<Inst2FaktagrunnlagService>(relaxed = true)
    private val task = HentInstitusjonsoppholdFraInst2Task(behandlingService, inst2FaktagrunnlagService)

    @Test
    fun `henter institusjonsopphold når behandlingen kan redigeres`() {
        val behandling = behandling(BehandlingStatus.UTREDES)

        task.utfor(kontekst(behandling.id))

        verify(exactly = 1) { inst2FaktagrunnlagService.innhentFaktagrunnlagFraInst2(behandling) }
    }

    @Test
    fun `henter ikke når behandlingen er låst, så faktagrunnlaget ikke endres etter at den er sendt til beslutter`() {
        val behandling = behandling(BehandlingStatus.FATTER_VEDTAK)

        task.utfor(kontekst(behandling.id))

        verify(exactly = 0) { inst2FaktagrunnlagService.innhentFaktagrunnlagFraInst2(any<Behandling>()) }
    }

    @Test
    fun `feil fra inst2 kastes videre, så tasken prøver igjen`() {
        val behandling = behandling(BehandlingStatus.UTREDES)
        every { inst2FaktagrunnlagService.innhentFaktagrunnlagFraInst2(behandling) } throws Feil("Henting av institusjonsopphold feilet", HttpStatus.BAD_GATEWAY)

        assertThatThrownBy { task.utfor(kontekst(behandling.id)) }.isInstanceOf(Feil::class.java)
    }

    private fun behandling(status: BehandlingStatus): Behandling {
        val behandling = Behandling(fagsakId = UUID.randomUUID(), status = status, resultat = BehandlingResultat.IKKE_SATT)
        every { behandlingService.hentBehandlingEllerKast(behandling.id) } returns behandling
        return behandling
    }

    private fun kontekst(behandlingId: UUID) =
        TaskKontekst(
            task =
                Task(
                    id = 1,
                    type = HentInstitusjonsoppholdFraInst2Task.TYPE.navn,
                    status = Status.KJØRER,
                    payload = HentInstitusjonsoppholdFraInst2Task.TYPE.serialiser(behandlingId),
                    triggerTid = Instant.now(),
                    opprettetTid = Instant.now(),
                    plukketTid = null,
                    antallFeil = 0,
                    stoppaarsak = null,
                    versjon = 0,
                    sistEndretTid = Instant.now(),
                ),
            payload = behandlingId,
            transaksjon = mockk<Transaksjon>(),
            produsent = mockk<TaskProdusent>(),
        )
}
