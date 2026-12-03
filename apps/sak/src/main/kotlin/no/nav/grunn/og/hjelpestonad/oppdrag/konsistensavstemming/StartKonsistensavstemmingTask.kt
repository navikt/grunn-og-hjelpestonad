package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.RetryPolicy
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import kotlin.time.Duration

@Service
class StartKonsistensavstemmingTask(
    private val oppdragClient: OppdragClient,
    private val konsistensavstemmingStatusService: KonsistensavstemmingStatusService,
) : TaskStep<Konsistensavstemmingsplan> {
    override val type = TYPE
    override val retry = RetryPolicy(maxAntallFeil = 1, backoff = { Duration.ZERO })

    override fun utfor(kontekst: TaskKontekst<Konsistensavstemmingsplan>) {
        val konsistensavstemmingsplan = kontekst.payload
        val avstemmingsstatus = konsistensavstemmingStatusService.hentOgLåsAvstemmingsstatus(konsistensavstemmingsplan.transaksjonId)
        if (avstemmingsstatus != KonsistensavstemmingStatus.OPPRETTET) return
        oppdragClient.konsistensavstem(
            konsistensavstemmingsplan.tomForespørsel(),
            sendStartmelding = true,
            sendAvsluttmelding = false,
            transaksjonId = konsistensavstemmingsplan.transaksjonId,
        )
        konsistensavstemmingStatusService.markerStartet(konsistensavstemmingsplan.transaksjonId)
        konsistensavstemmingsplan.behandlingIderPerBatch.forEach { behandlingIderForBatch ->
            kontekst.opprettNesteTask(
                ForberedKonsistensavstemmingBatchTask.TYPE,
                KonsistensavstemmingBatchData(konsistensavstemmingsplan.transaksjonId, konsistensavstemmingsplan.avstemmingstidspunkt, behandlingIderForBatch.key, behandlingIderForBatch.value),
            )
        }
        if (konsistensavstemmingsplan.behandlingIderPerBatch.isEmpty()) {
            kontekst.opprettNesteTask(AvsluttKonsistensavstemmingTask.TYPE, konsistensavstemmingsplan.tilAvsluttData())
        }
    }

    companion object {
        val TYPE = lagTaskType<Konsistensavstemmingsplan>("startKonsistensavstemming")
    }
}
