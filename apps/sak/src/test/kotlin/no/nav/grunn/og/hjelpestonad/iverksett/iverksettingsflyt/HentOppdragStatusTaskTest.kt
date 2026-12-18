package no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandlingService
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragIverksettingService
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragStatus
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragStatusSvar
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class HentOppdragStatusTaskTest {
    private val oppdragIverksettingService = mockk<OppdragIverksettingService>()
    private val årsakBehandlingService = mockk<ÅrsakBehandlingService> { every { erMigrering(any()) } returns false }
    private val task = HentOppdragStatusTask(oppdragIverksettingService, årsakBehandlingService)

    @Test
    fun `KVITTERT_OK for migrering ferdigstiller behandlingen uten vedtaksbrev`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(IverksettingTaskData(behandlingId))
        every { årsakBehandlingService.erMigrering(behandlingId) } returns true
        every { oppdragIverksettingService.hentStatus(behandlingId) } returns OppdragStatusSvar(OppdragStatus.KVITTERT_OK, null)

        task.utfor(kontekst)

        verify(exactly = 1) {
            kontekst.opprettNesteTask(FerdigstillBehandlingTask.TYPE, IverksettingTaskData(behandlingId), any(), any())
        }
        verifiserIngenJournalføringstask(kontekst)
    }

    @Test
    fun `KVITTERT_OK oppretter journalføringstask uten ny statustask`() {
        val behandlingId = UUID.randomUUID()
        val payload = IverksettingTaskData(behandlingId)
        val kontekst = kontekst(payload)
        every { oppdragIverksettingService.hentStatus(behandlingId) } returns OppdragStatusSvar(OppdragStatus.KVITTERT_OK, null)

        task.utfor(kontekst)

        verify(exactly = 0) { kontekst.opprettNesteTask(HentOppdragStatusTask.TYPE, any(), any(), any()) }
        verifiserJournalføringstaskOpprettet(kontekst, behandlingId)
    }

    @Test
    fun `LAGT_PÅ_KØ lar motoren prøve samme task igjen`() {
        val behandlingId = UUID.randomUUID()
        val payload = IverksettingTaskData(behandlingId)
        val kontekst = kontekst(payload)
        every { oppdragIverksettingService.hentStatus(behandlingId) } returns OppdragStatusSvar(OppdragStatus.LAGT_PÅ_KØ, null)

        assertThatThrownBy { task.utfor(kontekst) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Venter på kvittering fra OS for behandling=$behandlingId")

        verify(exactly = 0) { kontekst.opprettNesteTask(HentOppdragStatusTask.TYPE, any(), any(), any()) }
        verifiserIngenJournalføringstask(kontekst)
    }

    @Test
    fun `retry starter raskt og dobler ventetiden opp til 15 minutter`() {
        val ventetider = (1 until task.retry.maxAntallFeil).map(task.retry.backoff)

        assertThat(ventetider.take(8)).containsExactly(
            10.seconds,
            20.seconds,
            40.seconds,
            80.seconds,
            160.seconds,
            320.seconds,
            640.seconds,
            15.minutes,
        )
        assertThat(ventetider.drop(7)).allMatch { it == 15.minutes }
    }

    @Test
    fun `retry fortsetter i omtrent ett døgn uten at planlagt ventetid overstiger 24 timer`() {
        val samletVentetid =
            (1 until task.retry.maxAntallFeil)
                .map(task.retry.backoff)
                .fold(Duration.ZERO) { samletVentetid, ventetid -> samletVentetid + ventetid }

        assertThat(samletVentetid).isEqualTo(23.hours + 51.minutes + 10.seconds)
        assertThat(samletVentetid <= 24.hours).isTrue()
        assertThat(samletVentetid + 15.minutes > 24.hours).isTrue()
    }

    @Test
    fun `funksjonell feil feiler uten å ta med kvitteringsmeldingen`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(IverksettingTaskData(behandlingId))
        val kvitteringsmelding = "Kvitteringsdetalj med sensitiv informasjon"
        every { oppdragIverksettingService.hentStatus(behandlingId) } returns
            OppdragStatusSvar("KVITTERT_FUNKSJONELL_FEIL", kvitteringsmelding)

        assertThatThrownBy { task.utfor(kontekst) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("KVITTERT_FUNKSJONELL_FEIL")
            .hasMessageNotContaining(kvitteringsmelding)
        verifiserIngenJournalføringstask(kontekst)
    }

    @Test
    fun `feil ved statushenting oppretter ikke journalføringstask`() {
        val behandlingId = UUID.randomUUID()
        every { oppdragIverksettingService.hentStatus(behandlingId) } throws IllegalStateException("Statushenting feilet")

        val kontekst = kontekst(IverksettingTaskData(behandlingId))

        assertThatThrownBy { task.utfor(kontekst) }
            .hasMessage("Statushenting feilet")
        verifiserIngenJournalføringstask(kontekst)
    }

    @Test
    fun `journalføring starter først når køstatus blir KVITTERT_OK`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(IverksettingTaskData(behandlingId))
        every { oppdragIverksettingService.hentStatus(behandlingId) } returnsMany
            listOf(
                OppdragStatusSvar(OppdragStatus.LAGT_PÅ_KØ, null),
                OppdragStatusSvar(OppdragStatus.KVITTERT_OK, null),
            )

        assertThatThrownBy { task.utfor(kontekst) }.isInstanceOf(IllegalStateException::class.java)
        verifiserIngenJournalføringstask(kontekst)

        task.utfor(kontekst)

        verifiserJournalføringstaskOpprettet(kontekst, behandlingId)
    }

    private fun verifiserJournalføringstaskOpprettet(
        kontekst: TaskKontekst<IverksettingTaskData>,
        behandlingId: UUID,
    ) {
        verify(exactly = 1) {
            kontekst.opprettNesteTask(JournalførVedtaksbrevTask.TYPE, IverksettingTaskData(behandlingId), any(), any())
        }
    }

    private fun verifiserIngenJournalføringstask(kontekst: TaskKontekst<IverksettingTaskData>) {
        verify(exactly = 0) { kontekst.opprettNesteTask(JournalførVedtaksbrevTask.TYPE, any(), any(), any()) }
    }

    private fun kontekst(payload: IverksettingTaskData) =
        mockk<TaskKontekst<IverksettingTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns payload
            every { this@mockk.task.type } returns HentOppdragStatusTask.TYPE.navn
        }
}
