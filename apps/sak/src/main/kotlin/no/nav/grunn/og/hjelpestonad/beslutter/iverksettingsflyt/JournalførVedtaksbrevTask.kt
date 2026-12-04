package no.nav.grunn.og.hjelpestonad.beslutter.iverksettingsflyt

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.iverksett.brev.DokarkivClient
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalføringService
import no.nav.grunn.og.hjelpestonad.iverksett.brev.JournalpostForBehandlingService
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class JournalførVedtaksbrevTask(
    private val dokarkivClient: DokarkivClient,
    private val journalføringService: JournalføringService,
    private val journalpostForBehandlingService: JournalpostForBehandlingService,
    private val unleashService: UnleashService,
) : TaskStep<IverksettingTaskData> {
    private val logger = LoggerFactory.getLogger(this::class.java)

    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<IverksettingTaskData>) {
        val behandlingId = kontekst.payload.behandlingId

        if (unleashService.erAktivert(FeatureToggle.JOURNALFØR)) {
            val journalføringRequester = journalføringService.lagJournalføringRequester(behandlingId)

            journalføringRequester.forEach { request ->
                val response = dokarkivClient.arkiverDokument(request, true)
                journalpostForBehandlingService.lagreJournalpostId(behandlingId, response.journalpostId)
                logger.info("Journalført vedtaksbrev for behandlingId={}: journalpostId={}", behandlingId, response.journalpostId)
            }
        }
        logger.info("Journalføring av vedtaksbrev er ferdig for behandlingId={}", behandlingId)
        kontekst.opprettNesteIverksettingstask(Iverksettingssteg.JournalførVedtaksbrev)
    }

    companion object {
        val TYPE = lagTaskType<IverksettingTaskData>("journalførVedtaksbrev")
    }
}
