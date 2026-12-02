package no.nav.grunn.og.hjelpestonad.task

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.spring.TaskService
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.beslutter.TotrinnskontrollService
import no.nav.grunn.og.hjelpestonad.brev.Brev
import no.nav.grunn.og.hjelpestonad.brev.BrevService
import no.nav.grunn.og.hjelpestonad.brev.FamilieDokumentClient
import no.nav.grunn.og.hjelpestonad.oppdrag.IverksettOppdragTask
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import no.nav.grunn.og.hjelpestonad.vedtak.ResultatType
import no.nav.grunn.og.hjelpestonad.vedtak.Vedtak
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import org.assertj.core.api.Assertions.assertThatThrownBy
import java.util.UUID
import kotlin.test.Test

class LagPdfOgStartIverksettingTaskTest {
    private val brevService = mockk<BrevService>(relaxed = true)
    private val familieDokumentClient = mockk<FamilieDokumentClient>()
    private val taskService = mockk<TaskService>(relaxed = true)
    private val vedtakService = mockk<VedtakService>()
    private val totrinnskontrollService = mockk<TotrinnskontrollService>()
    private val unleashService = mockk<UnleashService>()
    private val lagPdfOgStartIverksettingTask =
        LagPdfOgStartIverksettingTask(
            brevService = brevService,
            familieDokumentClient = familieDokumentClient,
            taskService = taskService,
            vedtakService = vedtakService,
            totrinnskontrollService = totrinnskontrollService,
            unleashService = unleashService,
        )

    @Test
    fun `lager pdf og starter iverksetting når toggle er på`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        val brev = mockk<Brev>()
        val html = "<html>vedtak</html>"
        val pdfBytes = byteArrayOf(1, 2, 3)
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns true
        every { brevService.hentBrev(behandlingId) } returns brev
        every { brevService.lagHtml(brev) } returns html
        every { familieDokumentClient.genererPdfFraHtml(html) } returns pdfBytes
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId, ResultatType.INNVILGET)
        every { totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(behandlingId) } returns saksbehandlerId

        lagPdfOgStartIverksettingTask.utfor(kontekst(behandlingId))

        verify(exactly = 1) { familieDokumentClient.genererPdfFraHtml(html) }
        verify(exactly = 1) { brevService.oppdatereBrevPdf(behandlingId, pdfBytes) }
        verify(exactly = 1) {
            taskService.opprett(
                IverksettOppdragTask.TYPE,
                IverksettOppdragTask.IverksettOppdragTaskData(behandlingId, saksbehandlerId, endrerUtbetaling = true),
                any(),
                any(),
            )
        }
    }

    @Test
    fun `hopper over pdf men starter iverksetting når toggle er av`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns false
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId, ResultatType.INNVILGET)
        every { totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(behandlingId) } returns saksbehandlerId

        lagPdfOgStartIverksettingTask.utfor(kontekst(behandlingId))

        verify(exactly = 0) { brevService.hentBrev(any()) }
        verify(exactly = 0) { familieDokumentClient.genererPdfFraHtml(any()) }
        verify(exactly = 0) { brevService.oppdatereBrevPdf(any(), any()) }
        verify(exactly = 1) {
            taskService.opprett(
                IverksettOppdragTask.TYPE,
                IverksettOppdragTask.IverksettOppdragTaskData(behandlingId, saksbehandlerId, endrerUtbetaling = true),
                any(),
                any(),
            )
        }
    }

    @Test
    fun `avslag starter iverksetting uten endring i utbetaling`() {
        val behandlingId = UUID.randomUUID()
        val saksbehandlerId = "Z123456"
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns false
        every { vedtakService.hentVedtakEllerKast(behandlingId) } returns vedtak(behandlingId, ResultatType.AVSLÅTT)
        every { totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(behandlingId) } returns saksbehandlerId

        lagPdfOgStartIverksettingTask.utfor(kontekst(behandlingId))

        verify(exactly = 1) {
            taskService.opprett(
                IverksettOppdragTask.TYPE,
                IverksettOppdragTask.IverksettOppdragTaskData(behandlingId, saksbehandlerId, endrerUtbetaling = false),
                any(),
                any(),
            )
        }
    }

    @Test
    fun `starter ikke iverksetting når brev mangler`() {
        val behandlingId = UUID.randomUUID()
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns true
        every { brevService.hentBrev(behandlingId) } returns null

        assertThatThrownBy { lagPdfOgStartIverksettingTask.utfor(kontekst(behandlingId)) }
            .isInstanceOf(IllegalStateException::class.java)

        verifyIngenIverksettingTask()
    }

    @Test
    fun `starter ikke iverksetting når pdf-generering feiler`() {
        val behandlingId = UUID.randomUUID()
        val brev = mockk<Brev>()
        val html = "<html>vedtak</html>"
        val pdfFeil = IllegalStateException("PDF-generering feilet")
        every { unleashService.erAktivert(FeatureToggle.LAG_PDF) } returns true
        every { brevService.hentBrev(behandlingId) } returns brev
        every { brevService.lagHtml(brev) } returns html
        every { familieDokumentClient.genererPdfFraHtml(html) } throws pdfFeil

        assertThatThrownBy { lagPdfOgStartIverksettingTask.utfor(kontekst(behandlingId)) }
            .isSameAs(pdfFeil)

        verify(exactly = 0) { brevService.oppdatereBrevPdf(any(), any()) }
        verifyIngenIverksettingTask()
    }

    private fun kontekst(behandlingId: UUID) =
        mockk<TaskKontekst<LagPdfOgStartIverksettingTask.LagBrevPdfTaskData>>(relaxed = true) {
            every { this@mockk.payload } returns LagPdfOgStartIverksettingTask.LagBrevPdfTaskData(behandlingId)
        }

    private fun vedtak(
        behandlingId: UUID,
        resultatType: ResultatType,
    ) = Vedtak(
        behandlingId = behandlingId,
        resultatType = resultatType,
        saksbehandlerIdent = "Z123456",
        opprettetAv = "Z123456",
    )

    private fun verifyIngenIverksettingTask() {
        verify(exactly = 0) { taskService.opprett<Any>(any(), any(), any(), any()) }
    }
}
