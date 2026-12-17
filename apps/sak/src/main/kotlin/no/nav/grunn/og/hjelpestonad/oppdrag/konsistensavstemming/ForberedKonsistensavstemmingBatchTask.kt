package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class ForberedKonsistensavstemmingBatchTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val konsistensavstemmingStatusService: KonsistensavstemmingStatusService,
) : TaskStep<ForberedKonsistensavstemmingBatchTaskData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<ForberedKonsistensavstemmingBatchTaskData>) {
        val batch = kontekst.payload
        val batchstatus = konsistensavstemmingStatusService.hentOgLåsBatchstatusForKlargjøring(batch)
        if (batchstatus != KonsistensavstemmingBatchStatus.OPPRETTET) return
        val konsistensavstemmingRequest = konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch)
        check(konsistensavstemmingRequest.utbetalingsoppdrag.isNotEmpty()) {
            "Konsistensavstemmingsbatch kan ikke være uten data"
        }
        konsistensavstemmingStatusService.setKonsistensavstemmingBatchTilKlargjort(batch, konsistensavstemmingRequest)
        kontekst.opprettNesteTask(TYPE.nesteKonsistensavstemmingTask(), SendKonsistensavstemmingBatchTaskData(batch))
    }

    companion object {
        val TYPE = lagTaskType<ForberedKonsistensavstemmingBatchTaskData>("forberedKonsistensavstemmingBatch")
    }
}

data class ForberedKonsistensavstemmingBatchTaskData(
    val transaksjonId: UUID,
    val batchnummer: Int,
)
