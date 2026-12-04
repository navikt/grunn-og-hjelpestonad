package no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.brev.BrevService
import no.nav.grunn.og.hjelpestonad.brev.FamilieDokumentClient
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class LagPdfTask(
    private val brevService: BrevService,
    private val familieDokumentClient: FamilieDokumentClient,
    private val unleashService: UnleashService,
) : TaskStep<IverksettingTaskData> {
    override val type = TYPE
    private val logger = LoggerFactory.getLogger(javaClass)

    override fun utfor(kontekst: TaskKontekst<IverksettingTaskData>) {
        val behandlingId = kontekst.payload.behandlingId

        if (unleashService.erAktivert(FeatureToggle.LAG_PDF)) {
            val pdf = lagPdf(behandlingId)
            brevService.oppdatereBrevPdf(behandlingId, pdf)
        }
        logger.info("Gjennomført LagPdfTask: behandlingId={}", behandlingId)

        kontekst.opprettNesteIverksettingstask(Iverksettingssteg.LagPdf)
    }

    private fun lagPdf(behandlingId: UUID): ByteArray {
        val brev = brevService.hentBrev(behandlingId) ?: error("Fant ikke brev for behandlingId=$behandlingId")
        val html = brevService.lagHtml(brev)
        return familieDokumentClient.genererPdfFraHtml(html)
    }

    companion object {
        val TYPE = lagTaskType<IverksettingTaskData>(navn = "LagPdfTask")
    }
}
