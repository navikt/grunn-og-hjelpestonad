package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDateTime
import java.util.UUID

@Service
class LagKonsistensavstemmingsplanTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val taskService: TaskService,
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

    @Transactional
    fun opprett(
        transaksjonId: UUID,
        avstemmingstidspunkt: LocalDateTime,
    ): TaskId =
        taskService.opprett(
            type = TYPE,
            payload = LagKonsistensavstemmingsplanTaskData(transaksjonId, avstemmingstidspunkt),
            triggerTid = avstemmingstidspunkt.atZone(OSLO_TIDSSONE).toInstant(),
        )

    companion object {
        val TYPE = lagTaskType<LagKonsistensavstemmingsplanTaskData>("forberedKonsistensavstemming")
    }
}
