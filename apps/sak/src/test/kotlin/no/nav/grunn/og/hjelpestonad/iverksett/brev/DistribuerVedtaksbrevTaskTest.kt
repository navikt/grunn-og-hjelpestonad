package no.nav.grunn.og.hjelpestonad.iverksett.brev

import efterlatte.prosessering.TaskKontekst
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Distribusjonstype
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.assertj.core.api.Assertions.assertThatThrownBy
import java.util.UUID
import kotlin.test.Test

class DistribuerVedtaksbrevTaskTest {
    private val journalpostForBehandlingService = mockk<JournalpostForBehandlingService>()
    private val dokdistClient = mockk<DokdistClient>(relaxUnitFun = true)
    private val behandlingService = mockk<BehandlingService>(relaxed = true)
    private val unleashService = mockk<UnleashService>()
    private val distribuerVedtaksbrevTask =
        DistribuerVedtaksbrevTask(
            journalpostForBehandlingService = journalpostForBehandlingService,
            dokdistClient = dokdistClient,
            behandlingService = behandlingService,
            unleashService = unleashService,
        )

    @Test
    fun `distribuerer alle journalposter og ferdigstiller behandlingen når toggle er på`() {
        val behandlingId = UUID.randomUUID()
        val journalpostIderSomSkalDistribueres = listOf("123456", "123457")
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns true
        every { journalpostForBehandlingService.hentJournalpostIder(behandlingId) } returns journalpostIderSomSkalDistribueres

        distribuerVedtaksbrevTask.utfor(kontekst(behandlingId))

        journalpostIderSomSkalDistribueres.forEach { journalpostId ->
            verify(exactly = 1) {
                dokdistClient.distribuerDokument(
                    match {
                        it.journalpostId == journalpostId && it.distribusjonstype == Distribusjonstype.VEDTAK
                    },
                )
            }
        }
        verify(exactly = 2) { dokdistClient.distribuerDokument(any()) }
        verify(exactly = 1) {
            behandlingService.oppdaterBehandlingStatus(behandlingId, BehandlingStatus.FERDIGSTILT)
        }
    }

    @Test
    fun `ferdigstiller behandlingen uten å distribuere når toggle er av`() {
        val behandlingId = UUID.randomUUID()
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns false

        distribuerVedtaksbrevTask.utfor(kontekst(behandlingId))

        verify(exactly = 0) { journalpostForBehandlingService.hentJournalpostIder(any()) }
        verify(exactly = 0) { dokdistClient.distribuerDokument(any()) }
        verify(exactly = 1) {
            behandlingService.oppdaterBehandlingStatus(behandlingId, BehandlingStatus.FERDIGSTILT)
        }
    }

    @Test
    fun `ferdigstiller ikke behandlingen når distribusjon feiler`() {
        val behandlingId = UUID.randomUUID()
        val journalpostId = "123456"
        val distribusjonsFeil = IllegalStateException("Distribusjon feilet")
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns true
        every { journalpostForBehandlingService.hentJournalpostIder(behandlingId) } returns listOf(journalpostId)
        every { dokdistClient.distribuerDokument(any()) } throws distribusjonsFeil

        assertThatThrownBy { distribuerVedtaksbrevTask.utfor(kontekst(behandlingId)) }
            .isSameAs(distribusjonsFeil)

        verify(exactly = 0) {
            behandlingService.oppdaterBehandlingStatus(any(), any())
        }
    }

    private fun kontekst(behandlingId: UUID) =
        mockk<TaskKontekst<DistribuerVedtaksbrevTask.DistribuerVedtaksbrevTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns DistribuerVedtaksbrevTask.DistribuerVedtaksbrevTaskData(behandlingId)
        }
}
