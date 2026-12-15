package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import java.time.Clock
import java.time.Instant
import java.time.ZoneId

@Service
class LagKonsistensavstemmingsplanTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val clock: Clock = Clock.system(ZoneId.of("Europe/Oslo")),
) : TaskStep<LagKonsistensavstemmingsplanTaskData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<LagKonsistensavstemmingsplanTaskData>) {
        val konsistensavstemmingPlanTaskData = kontekst.payload
        val tidligsteOppstart = konsistensavstemmingPlanTaskData.avstemmingstidspunkt.atZone(ZoneId.of("Europe/Oslo")).toInstant()
        check(!Instant.now(clock).isBefore(tidligsteOppstart)) { "Konsistensavstemming kan ikke starte før avtalt avstemmingstidspunkt" }
        if (konsistensavstemmingService.erAvstemmingsplanOpprettet(konsistensavstemmingPlanTaskData.transaksjonId)) return
        val konsistensavstemmingsplan =
            konsistensavstemmingService.opprettAvstemmingsplan(
                transaksjonId = konsistensavstemmingPlanTaskData.transaksjonId,
                avstemmingstidspunkt = konsistensavstemmingPlanTaskData.avstemmingstidspunkt,
            )
        kontekst.opprettNesteTask(TYPE.nesteKonsistensavstemmingTask(), konsistensavstemmingsplan)
    }

    companion object {
        val TYPE = lagTaskType<LagKonsistensavstemmingsplanTaskData>("forberedKonsistensavstemming")
    }
}
