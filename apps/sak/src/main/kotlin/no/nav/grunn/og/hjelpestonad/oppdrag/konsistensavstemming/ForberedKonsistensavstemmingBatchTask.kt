package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service

@Service
class ForberedKonsistensavstemmingBatchTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val statusService: KonsistensavstemmingStatusService,
) : TaskStep<KonsistensavstemmingBatchData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingBatchData>) {
        if (statusService.erBatchKlargjort(kontekst.payload)) return
        val konsistensavstemmingTaskData = konsistensavstemmingService.lagTaskData(kontekst.payload)
        if (konsistensavstemmingTaskData.konsistensavstemmingRequest.utbetalingsoppdrag.isNotEmpty()) {
            statusService.markerBatchKlargjort(kontekst.payload)
            kontekst.opprettNesteTask(KonsistensavstemmingTask.TYPE, konsistensavstemmingTaskData)
            return
        }
        if (statusService.fullførBatch(kontekst.payload)) {
            kontekst.opprettNesteTask(AvsluttKonsistensavstemmingTask.TYPE, kontekst.payload.avsluttData())
        }
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingBatchData>("forberedKonsistensavstemmingBatch")
    }
}
