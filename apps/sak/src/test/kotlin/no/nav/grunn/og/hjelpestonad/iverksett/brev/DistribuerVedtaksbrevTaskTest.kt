package no.nav.grunn.og.hjelpestonad.iverksett.brev

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.spring.TaskService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Distribusjonstype
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.assertj.core.api.Assertions.assertThatThrownBy
import java.util.UUID
import kotlin.test.Test

class DistribuerVedtaksbrevTaskTest {
    private val journalpostForBehandlingService = mockk<JournalpostForBehandlingService>()
    private val dokdistClient = mockk<DokdistClient>(relaxUnitFun = true)
    private val taskService = mockk<TaskService>(relaxed = true)
    private val unleashService = mockk<UnleashService>()
    private val distribuerVedtaksbrevTask =
        DistribuerVedtaksbrevTask(
            journalpostForBehandlingService = journalpostForBehandlingService,
            dokdistClient = dokdistClient,
            taskService = taskService,
            unleashService = unleashService,
        )

    @Test
    fun `distribuerer alle journalposter og oppretter ferdigstillingstask når toggle er på`() {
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
        verifiserFerdigstillingstaskOpprettet(behandlingId)
    }

    @Test
    fun `oppretter ferdigstillingstask uten å distribuere når toggle er av`() {
        val behandlingId = UUID.randomUUID()
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns false

        distribuerVedtaksbrevTask.utfor(kontekst(behandlingId))

        verify(exactly = 0) { journalpostForBehandlingService.hentJournalpostIder(any()) }
        verify(exactly = 0) { dokdistClient.distribuerDokument(any()) }
        verifiserFerdigstillingstaskOpprettet(behandlingId)
    }

    @Test
    fun `oppretter ikke ferdigstillingstask når distribusjon feiler`() {
        val behandlingId = UUID.randomUUID()
        val journalpostId = "123456"
        val distribusjonsfeil = IllegalStateException("Distribusjon feilet")
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns true
        every { journalpostForBehandlingService.hentJournalpostIder(behandlingId) } returns listOf(journalpostId)
        every { dokdistClient.distribuerDokument(any()) } throws distribusjonsfeil

        assertThatThrownBy { distribuerVedtaksbrevTask.utfor(kontekst(behandlingId)) }
            .isSameAs(distribusjonsfeil)

        verify(exactly = 0) { taskService.opprett(FerdigstillBehandlingTask.TYPE, any(), any(), any()) }
    }

    private fun verifiserFerdigstillingstaskOpprettet(behandlingId: UUID) {
        verify(exactly = 1) {
            taskService.opprett(
                FerdigstillBehandlingTask.TYPE,
                FerdigstillBehandlingTask.FerdigstillBehandlingTaskData(behandlingId),
            )
        }
    }

    private fun kontekst(behandlingId: UUID) =
        mockk<TaskKontekst<DistribuerVedtaksbrevTask.DistribuerVedtaksbrevTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns DistribuerVedtaksbrevTask.DistribuerVedtaksbrevTaskData(behandlingId)
        }
}
