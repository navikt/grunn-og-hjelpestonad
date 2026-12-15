package no.nav.grunn.og.hjelpestonad.migrering

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service

@Service
class MigrerPersonTask : TaskStep<MigrerPersonTaskData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<MigrerPersonTaskData>) {
        // Selve migreringen bygges i en senere fase.
    }

    companion object {
        val TYPE = lagTaskType<MigrerPersonTaskData>("MigrerPersonTask")
    }
}

data class MigrerPersonTaskData(
    val personident: String,
)
