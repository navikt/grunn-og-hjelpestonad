package no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.FerdigstillBehandlingTask
import no.nav.grunn.og.hjelpestonad.iverksett.brev.DokdistClient
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalpostForBehandlingService
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Distribusjonstype
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Fagsystem
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.assertj.core.api.Assertions.assertThatThrownBy
import java.util.UUID
import kotlin.test.Test

class DistribuerVedtaksbrevTaskTest {
    private val journalpostForBehandlingService = mockk<JournalpostForBehandlingService>()
    private val dokdistClient = mockk<DokdistClient>(relaxUnitFun = true)
    private val unleashService = mockk<UnleashService>()
    private val distribuerVedtaksbrevTask =
        DistribuerVedtaksbrevTask(
            journalpostForBehandlingService = journalpostForBehandlingService,
            dokdistClient = dokdistClient,
            unleashService = unleashService,
        )

    @Test
    fun `distribuerer alle journalposter og oppretter ferdigstillingstask når toggle er på`() {
        val behandlingId = UUID.randomUUID()
        val journalpostIderSomSkalDistribueres = listOf("123456", "123457")
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns true
        every { journalpostForBehandlingService.hentJournalpostIder(behandlingId) } returns journalpostIderSomSkalDistribueres

        val kontekst = kontekst(behandlingId)
        distribuerVedtaksbrevTask.utfor(kontekst)

        journalpostIderSomSkalDistribueres.forEach { journalpostId ->
            verify(exactly = 1) {
                dokdistClient.distribuerDokument(
                    match {
                        it.journalpostId == journalpostId &&
                            it.distribusjonstype == Distribusjonstype.VEDTAK &&
                            it.bestillendeFagsystem == Fagsystem.GRUNN_OG_HJELP &&
                            it.dokumentProdApp == "GRUNN_OG_HJELP" &&
                            // Dokdist krever at dokumentProdApp er 20 tegn eller mindre.
                            it.dokumentProdApp.length <= 20
                    },
                )
            }
        }
        verify(exactly = 2) { dokdistClient.distribuerDokument(any()) }
        verifiserFerdigstillingstaskOpprettet(kontekst, behandlingId)
    }

    @Test
    fun `oppretter ferdigstillingstask uten å distribuere når toggle er av`() {
        val behandlingId = UUID.randomUUID()
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns false
        val kontekst = kontekst(behandlingId)

        distribuerVedtaksbrevTask.utfor(kontekst)

        verify(exactly = 0) { journalpostForBehandlingService.hentJournalpostIder(any()) }
        verify(exactly = 0) { dokdistClient.distribuerDokument(any()) }
        verifiserFerdigstillingstaskOpprettet(kontekst, behandlingId)
    }

    @Test
    fun `oppretter ikke ferdigstillingstask når distribusjon feiler`() {
        val behandlingId = UUID.randomUUID()
        val journalpostId = "123456"
        val distribusjonsfeil = IllegalStateException("Distribusjon feilet")
        every { unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV) } returns true
        every { journalpostForBehandlingService.hentJournalpostIder(behandlingId) } returns listOf(journalpostId)
        every { dokdistClient.distribuerDokument(any()) } throws distribusjonsfeil
        val kontekst = kontekst(behandlingId)

        assertThatThrownBy { distribuerVedtaksbrevTask.utfor(kontekst) }
            .isSameAs(distribusjonsfeil)

        verify(exactly = 0) { kontekst.opprettNesteTask(FerdigstillBehandlingTask.TYPE, any(), any(), any()) }
    }

    private fun verifiserFerdigstillingstaskOpprettet(
        kontekst: TaskKontekst<IverksettingTaskData>,
        behandlingId: UUID,
    ) {
        verify(exactly = 1) {
            kontekst.opprettNesteTask(FerdigstillBehandlingTask.TYPE, IverksettingTaskData(behandlingId), any(), any())
        }
    }

    private fun kontekst(behandlingId: UUID) =
        mockk<TaskKontekst<IverksettingTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns IverksettingTaskData(behandlingId)
            every { this@mockk.task.type } returns DistribuerVedtaksbrevTask.TYPE.navn
        }
}
