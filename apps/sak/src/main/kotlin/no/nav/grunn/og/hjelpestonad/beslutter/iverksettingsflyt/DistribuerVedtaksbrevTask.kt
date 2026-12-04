package no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.iverksett.brev.DokdistClient
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalpostForBehandlingService
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.DistribuerJournalpostRequest
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Distribusjonstype
import no.nav.grunn.og.hjelpestonad.iverksett.brev.domene.Fagsystem
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class DistribuerVedtaksbrevTask(
    private val journalpostForBehandlingService: JournalpostForBehandlingService,
    private val dokdistClient: DokdistClient,
    private val unleashService: UnleashService,
) : TaskStep<IverksettingTaskData> {
    private val logger = LoggerFactory.getLogger(this::class.java)

    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<IverksettingTaskData>) {
        val behandlingId = kontekst.payload.behandlingId

        if (unleashService.erAktivert(FeatureToggle.DISTRIBUER_VEDTAKSBREV)) {
            distribuerVedtaksbrev(behandlingId)
            logger.info("Distribuering av vedtaksbrev for $behandlingId utført")
        } else {
            logger.info("Distribusjon skrudd av for behandling=$behandlingId")
        }

        kontekst.opprettNesteIverksettingstask(Iverksettingssteg.DistribuerVedtaksbrev)
    }

    fun distribuerVedtaksbrev(behandlingId: UUID) {
        val journalpostIDerSomSkalDistribueres = journalpostForBehandlingService.hentJournalpostIder(behandlingId)
        journalpostIDerSomSkalDistribueres.forEach { journalpostId ->
            val request =
                DistribuerJournalpostRequest(
                    journalpostId = journalpostId,
                    bestillendeFagsystem = Fagsystem.EY,
                    dokumentProdApp = "GRUNN_OG_HJELPESTONAD",
                    distribusjonstype = Distribusjonstype.VEDTAK,
                )
            dokdistClient.distribuerDokument(request)
        }
    }

    companion object {
        val TYPE = lagTaskType<IverksettingTaskData>("distribuerVedtaksbrev")
    }
}
