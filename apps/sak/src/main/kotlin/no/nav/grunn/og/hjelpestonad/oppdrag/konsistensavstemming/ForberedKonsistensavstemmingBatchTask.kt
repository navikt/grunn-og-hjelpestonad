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
        val konsistensavstemmingSendingData = konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(kontekst.payload)
        check(konsistensavstemmingSendingData.konsistensavstemmingRequest.utbetalingsoppdrag.isNotEmpty()) {
            "Konsistensavstemmingsbatch kan ikke være uten data"
        }
        konsistensavstemmingStatusService.markerBatchKlargjort(kontekst.payload)
        kontekst.opprettNesteTask(TYPE.nesteKonsistensavstemmingTask(), konsistensavstemmingSendingData)
    }

    companion object {
        val TYPE = lagTaskType<KonsistensavstemmingBatchData>("forberedKonsistensavstemmingBatch")
    }
}
