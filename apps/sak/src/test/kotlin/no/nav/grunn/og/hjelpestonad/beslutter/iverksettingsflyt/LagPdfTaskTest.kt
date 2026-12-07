package no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.brev.Brev
import no.nav.grunn.og.hjelpestonad.brev.BrevService
import no.nav.grunn.og.hjelpestonad.brev.FamilieDokumentClient
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.assertj.core.api.Assertions.assertThatThrownBy
import java.util.UUID
import kotlin.test.Test

class LagPdfTaskTest {
    private val brevService = mockk<BrevService>(relaxed = true)
    private val familieDokumentClient = mockk<FamilieDokumentClient>()
    private val unleashService = mockk<UnleashService>()
    private val lagPdfTask =
        LagPdfTask(
            brevService = brevService,
            familieDokumentClient = familieDokumentClient,
            unleashService = unleashService,
        )

    @Test
    fun `lager pdf og oppretter neste task i iverksettingsflyten når toggle er på`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        val brev = mockk<Brev>()
        val html = "<html>vedtak</html>"
        val pdfBytes = byteArrayOf(1, 2, 3)
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns true
        every { brevService.hentBrev(behandlingId) } returns brev
        every { brevService.lagHtml(brev) } returns html
        every { familieDokumentClient.genererPdfFraHtml(html) } returns pdfBytes

        lagPdfTask.utfor(kontekst)

        verify(exactly = 1) { familieDokumentClient.genererPdfFraHtml(html) }
        verify(exactly = 1) { brevService.oppdatereBrevPdf(behandlingId, pdfBytes) }
        verifiserIverksettOppdragTaskOpprettet(kontekst, behandlingId)
    }

    @Test
    fun `hopper over pdf men oppretter neste task i iverksettingsflyten når toggle er av`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns false

        lagPdfTask.utfor(kontekst)

        verify(exactly = 0) { brevService.hentBrev(any()) }
        verify(exactly = 0) { familieDokumentClient.genererPdfFraHtml(any()) }
        verify(exactly = 0) { brevService.oppdatereBrevPdf(any(), any()) }
        verifiserIverksettOppdragTaskOpprettet(kontekst, behandlingId)
    }

    @Test
    fun `oppretter ikke neste task når brev mangler`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns true
        every { brevService.hentBrev(behandlingId) } returns null

        assertThatThrownBy { lagPdfTask.utfor(kontekst) }
            .isInstanceOf(IllegalStateException::class.java)

        verifiserIngenNesteTask(kontekst)
    }

    @Test
    fun `oppretter ikke neste task når pdf-generering feiler`() {
        val behandlingId = UUID.randomUUID()
        val kontekst = kontekst(behandlingId)
        val brev = mockk<Brev>()
        val html = "<html>vedtak</html>"
        val pdfFeil = IllegalStateException("PDF-generering feilet")
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns true
        every { brevService.hentBrev(behandlingId) } returns brev
        every { brevService.lagHtml(brev) } returns html
        every { familieDokumentClient.genererPdfFraHtml(html) } throws pdfFeil

        assertThatThrownBy { lagPdfTask.utfor(kontekst) }
            .isSameAs(pdfFeil)

        verify(exactly = 0) { brevService.oppdatereBrevPdf(any(), any()) }
        verifiserIngenNesteTask(kontekst)
    }

    private fun kontekst(behandlingId: UUID) =
        mockk<TaskKontekst<IverksettingTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns IverksettingTaskData(behandlingId)
            every { this@mockk.task.type } returns LagPdfTask.TYPE.navn
        }

    private fun verifiserIverksettOppdragTaskOpprettet(
        kontekst: TaskKontekst<IverksettingTaskData>,
        behandlingId: UUID,
    ) {
        verify(exactly = 1) {
            kontekst.opprettNesteTask(IverksettOppdragTask.TYPE, IverksettingTaskData(behandlingId), any(), any())
        }
    }

    private fun verifiserIngenNesteTask(kontekst: TaskKontekst<IverksettingTaskData>) {
        verify(exactly = 0) { kontekst.opprettNesteTask<Any>(any(), any(), any(), any()) }
    }
}
