package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service

@Service
class ForberedKonsistensavstemmingBatchTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val konsistensavstemmingStatusService: KonsistensavstemmingStatusService,
) : TaskStep<KonsistensavstemmingBatchTaskData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<KonsistensavstemmingBatchTaskData>) {
        val batch = kontekst.payload
        val batchstatus = konsistensavstemmingStatusService.hentOgLåsBatchstatusForKlargjøring(batch)
        if (batchstatus != KonsistensavstemmingBatchStatus.OPPRETTET) return
        val konsistensavstemmingRequest = konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch)
        check(konsistensavstemmingRequest.utbetalingsoppdrag.isNotEmpty()) {
            "Konsistensavstemmingsbatch kan ikke være uten data"
        }
        konsistensavstemmingStatusService.setKonsistensavstemmingBatchTilKlargjort(batch, konsistensavstemmingRequest)
        kontekst.opprettNesteTask(TYPE.nesteKonsistensavstemmingTask(), batch)
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingBatchTaskData>("forberedKonsistensavstemmingBatch")
    }
}
