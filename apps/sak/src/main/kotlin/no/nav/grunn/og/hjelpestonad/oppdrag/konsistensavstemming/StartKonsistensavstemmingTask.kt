package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpFagsystem
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import java.util.UUID
import kotlin.time.Duration

@Service
class StartKonsistensavstemmingTask(
    private val oppdragClient: OppdragClient,
    private val konsistensavstemmingStatusService: KonsistensavstemmingStatusService,
) : TaskStep<StartKonsistensavstemmingTaskData> {
    override val type = TYPE
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<StartKonsistensavstemmingTaskData>) {
        val transaksjonId = kontekst.payload.transaksjonId
        val avstemmingsstatus = konsistensavstemmingStatusService.hentOgLåsAvstemmingsstatus(transaksjonId)
        if (avstemmingsstatus != KonsistensavstemmingStatus.OPPRETTET) return
        val avstemmingstidspunkt = konsistensavstemmingStatusService.hentAvstemmingstidspunkt(transaksjonId)
        val batchnumre = konsistensavstemmingStatusService.hentBatchnumre(transaksjonId)
        oppdragClient.konsistensavstem(
            KonsistensavstemmingRequest(GrunnOgHjelpFagsystem.IT28.kode, emptyList(), avstemmingstidspunkt),
            sendStartmelding = true,
            sendAvsluttmelding = false,
            transaksjonId = transaksjonId,
        )
        konsistensavstemmingStatusService.markerStartet(transaksjonId)
        batchnumre.forEach { batchnummer ->
            kontekst.opprettNesteTask(
                TYPE.nesteKonsistensavstemmingTask(),
                ForberedKonsistensavstemmingBatchTaskData(transaksjonId, batchnummer),
            )
        }
    }

    companion object {
        val TYPE = lagTaskType<StartKonsistensavstemmingTaskData>("startKonsistensavstemming")
    }
}

data class StartKonsistensavstemmingTaskData(
    val transaksjonId: UUID,
)
