package no.nav.grunn.og.hjelpestonad.migrering

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.task.lagTaskType
import org.springframework.stereotype.Service

@Service
class MigreringTask : TaskStep<MigrerTaskData> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<MigrerTaskData>) {
        // Selve migreringen bygges i en senere fase.
    }

    companion object {
        val TYPE = lagTaskType<MigrerTaskData>("migreringTask")
    }
}

data class MigrerTaskData(
    val personident: String,
)
