package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagUuidTaskType
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class LagKonsistensavstemmingsplanTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
) : TaskStep<UUID> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<UUID>) {
        val konsistensavstemmingsplan = konsistensavstemmingService.opprettAvstemmingsplan(kontekst.payload)
        kontekst.opprettNesteTask(StartKonsistensavstemmingTask.TYPE, konsistensavstemmingsplan)
    }

    companion object {
        val TYPE = lagUuidTaskType("forberedKonsistensavstemming")
    }
}
