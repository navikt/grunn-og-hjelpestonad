package no.nav.grunn.og.hjelpestonad.migrering

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import efterlatte.prosessering.TaskType
import org.springframework.stereotype.Service

@Service
class MigrerPersonTask : TaskStep<String> {
    override val type = TYPE

    override fun utfor(kontekst: TaskKontekst<String>) {
        // Selve migreringen bygges i en senere fase.
    }

    companion object {
        val TYPE = TaskType<String>(navn = "MigrerPersonTask", serialiser = { it }, deserialiser = { it })
    }
}
