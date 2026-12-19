package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.LocalDateTime

@Service
class LagKonsistensavstemmingsplanTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val clock: Clock = Clock.systemDefaultZone(),
) : TaskStep<LagKonsistensavstemmingsplanTaskData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<LagKonsistensavstemmingsplanTaskData>) {
        val konsistensavstemmingPlanTaskData = kontekst.payload
        check(!LocalDateTime.now(clock).isBefore(konsistensavstemmingPlanTaskData.avstemmingstidspunkt)) {
            "Konsistensavstemming kan ikke starte før avtalt avstemmingstidspunkt"
        }
        if (konsistensavstemmingService.erAvstemmingsplanOpprettet(konsistensavstemmingPlanTaskData.transaksjonId)) return
        konsistensavstemmingService.opprettAvstemmingsplan(
            transaksjonId = konsistensavstemmingPlanTaskData.transaksjonId,
            avstemmingstidspunkt = konsistensavstemmingPlanTaskData.avstemmingstidspunkt,
        )
        kontekst.opprettNesteTask(TYPE.nesteKonsistensavstemmingTask(), StartKonsistensavstemmingTaskData(konsistensavstemmingPlanTaskData.transaksjonId))
    }

    companion object {
        val TYPE = lagTaskType<LagKonsistensavstemmingsplanTaskData>("forberedKonsistensavstemming")
    }
}
