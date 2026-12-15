package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.UUID

@Service
class LagKonsistensavstemmingsplanTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val taskService: TaskService,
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

    @Transactional
    fun opprett(
        transaksjonId: UUID,
        triggerTid: Instant,
    ): TaskId =
        taskService.opprett(
            TYPE,
            LagKonsistensavstemmingsplanTaskData(transaksjonId, LocalDateTime.ofInstant(triggerTid, ZoneId.of("Europe/Oslo"))),
            triggerTid,
        )


    companion object {
        val TYPE = lagTaskType<LagKonsistensavstemmingsplanTaskData>("forberedKonsistensavstemming")
    }
}
