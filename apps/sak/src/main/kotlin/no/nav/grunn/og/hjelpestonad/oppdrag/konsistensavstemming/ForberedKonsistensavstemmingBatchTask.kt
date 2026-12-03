package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service

@Service
class ForberedKonsistensavstemmingBatchTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val konsistensavstemmingStatusService: KonsistensavstemmingStatusService,
) : TaskStep<KonsistensavstemmingBatchData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingBatchData>) {
        val batchstatus = konsistensavstemmingStatusService.hentOgLåsBatchstatusForKlargjøring(kontekst.payload)
        if (batchstatus != KonsistensavstemmingBatchStatus.OPPRETTET) return
        val konsistensavstemmingTaskData = konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(kontekst.payload)
        if (konsistensavstemmingTaskData.konsistensavstemmingRequest.utbetalingsoppdrag.isNotEmpty()) {
            konsistensavstemmingStatusService.markerBatchKlargjort(kontekst.payload)
            kontekst.opprettNesteTask(SendKonsistensavstemmingBatchTask.TYPE, konsistensavstemmingTaskData)
            return
        }
        val erAlleBatcherFullført = konsistensavstemmingStatusService.fullførBatch(kontekst.payload)
        if (erAlleBatcherFullført) {
            kontekst.opprettNesteTask(AvsluttKonsistensavstemmingTask.TYPE, kontekst.payload.tilAvsluttData())
        }
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingBatchData>("forberedKonsistensavstemmingBatch")
    }
}
