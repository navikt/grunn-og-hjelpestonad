package no.nav.grunn.og.hjelpestonad.task

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.beslutter.TotrinnskontrollService
import no.nav.grunn.og.hjelpestonad.brev.BrevService
import no.nav.grunn.og.hjelpestonad.brev.FamilieDokumentClient
import no.nav.grunn.og.hjelpestonad.oppdrag.IverksettOppdragTask
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import no.nav.grunn.og.hjelpestonad.vedtak.endrerUtbetaling
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.time.LocalDateTime
import java.util.UUID

@Service
class LagPdfOgStartIverksettingTask(
    val brevService: BrevService,
    private val familieDokumentClient: FamilieDokumentClient,
    private val taskService: TaskService,
    private val vedtakService: VedtakService,
    private val totrinnskontrollService: TotrinnskontrollService,
    private val unleashService: UnleashService,
) : TaskStep<LagPdfOgStartIverksettingTask.LagBrevPdfTaskData> {
    override val type = TYPE
    private val logger = LoggerFactory.getLogger(javaClass)

    override fun utfor(kontekst: TaskKontekst<LagBrevPdfTaskData>) {
        val behandlingId = kontekst.payload.behandlingId

        if (unleashService.erAktivert(FeatureToggle.LAG_PDF)) {
            val pdf = lagPdf(behandlingId)
            brevService.oppdatereBrevPdf(behandlingId, pdf)
        }
        logger.info("Gjennomført BrevTask: behandlingId={}", behandlingId)

        opprettNesteTask(behandlingId)
    }

    private fun lagPdf(behandlingId: UUID): ByteArray {
        val brev = brevService.hentBrev(behandlingId) ?: error("Fant ikke brev for behandlingId=$behandlingId")
        val html = brevService.lagHtml(brev)
        return familieDokumentClient.genererPdfFraHtml(html)
    }

    private fun opprettNesteTask(behandlingId: UUID) {
        val vedtak = vedtakService.hentVedtakEllerKast(behandlingId)

        taskService.opprett(
            IverksettOppdragTask.TYPE,
            IverksettOppdragTask.IverksettOppdragTaskData(
                behandlingId = behandlingId,
                saksbehandlerId = totrinnskontrollService.hentSaksbehandlerSomSendteTilBeslutter(behandlingId),
                endrerUtbetaling = vedtak.resultatType.endrerUtbetaling(),
            ),
        )
    }

    companion object {
        val TYPE = lagTaskType<LagBrevPdfTaskData>(navn = "LagPdfOgStartIverksettingTask")
    }

    data class LagBrevPdfTaskData(
        val behandlingId: UUID,
        val unik: LocalDateTime = LocalDateTime.now(),
    )
}
