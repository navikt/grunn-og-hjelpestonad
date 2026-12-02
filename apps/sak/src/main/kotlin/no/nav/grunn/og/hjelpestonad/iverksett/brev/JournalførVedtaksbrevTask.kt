package no.nav.grunn.og.hjelpestonad.iverksett.brev

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import no.nav.grunn.og.hjelpestonad.unleash.FeatureToggle
import no.nav.grunn.og.hjelpestonad.unleash.UnleashService
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class JournalførVedtaksbrevTask(
    private val dokarkivClient: DokarkivClient,
    private val journalføringService: JournalføringService,
    private val journalpostForBehandlingService: JournalpostForBehandlingService,
    private val taskService: TaskService,
    private val unleashService: UnleashService,
) : TaskStep<JournalførVedtaksbrevTask.JournalførVedtaksbrevTaskData> {
    private val logger = LoggerFactory.getLogger(this::class.java)

    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<JournalførVedtaksbrevTaskData>) {
        val behandlingId = kontekst.payload.behandlingId

        if (unleashService.erAktivert(FeatureToggle.JOURNALFØR)) {
            val journalføringRequester = journalføringService.lagJournalføringRequester(behandlingId)

            journalføringRequester.forEach { request ->
                val response = dokarkivClient.arkiverDokument(request, true)
                journalpostForBehandlingService.lagreJournalpostId(behandlingId, response.journalpostId)
                logger.info("Journalført vedtaksbrev for behandlingId={}: journalpostId={}", behandlingId, response.journalpostId)
            }
        }
        logger.info("Task - journalfør er ferdig. Oppretter neste task")
        opprettNesteTask(behandlingId)
    }

    private fun opprettNesteTask(behandlingId: UUID) {
        // lag journalfør Task
        taskService.opprett(
            DistribuerVedtaksbrevTask.TYPE,
            DistribuerVedtaksbrevTask.DistribuerVedtaksbrevTaskData(behandlingId),
        )
    }

    companion object {
        val TYPE = lagTaskType<JournalførVedtaksbrevTaskData>("journalførVedtaksbrev")
    }

    data class JournalførVedtaksbrevTaskData(
        val behandlingId: UUID,
    )
}
