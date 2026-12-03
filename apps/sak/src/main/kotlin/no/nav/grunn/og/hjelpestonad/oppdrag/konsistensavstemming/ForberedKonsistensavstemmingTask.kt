package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagUuidTaskType
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class ForberedKonsistensavstemmingTask(
    private val konsistensavstemmingService: KonsistensavstemmingService,
) : TaskStep<UUID> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<UUID>) {
        kontekst.opprettNesteTask(StartKonsistensavstemmingTask.TYPE, konsistensavstemmingService.lagStartdata(kontekst.payload))
    }

    companion object {
        val TYPE = lagUuidTaskType("forberedKonsistensavstemming")
    }
}
