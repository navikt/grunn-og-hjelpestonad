package no.nav.grunn.og.hjelpestonad.task

import efterlatte.prosessering.Status
import efterlatte.prosessering.Task
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.Transaksjon
import io.mockk.mockk
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

class IdempotensUuidTest {
    @Test
    fun `samme task-type og task-id gir samme idempotensUuid ved nytt forsøk`() {
        val førsteForsøk = kontekst(taskType = "HåndterInst2HendelseTask", taskId = 7L, antallFeil = 0)
        val nyttForsøk = kontekst(taskType = "HåndterInst2HendelseTask", taskId = 7L, antallFeil = 1)

        assertThat(nyttForsøk.idempotensUuid()).isEqualTo(førsteForsøk.idempotensUuid())
    }

    @Test
    fun `ulik task-id gir ulik idempotensUuid`() {
        val kontekstMedTaskId7 = kontekst(taskType = "HåndterInst2HendelseTask", taskId = 7L)
        val kontekstMedTaskId8 = kontekst(taskType = "HåndterInst2HendelseTask", taskId = 8L)

        assertThat(kontekstMedTaskId8.idempotensUuid()).isNotEqualTo(kontekstMedTaskId7.idempotensUuid())
    }

    @Test
    fun `ulik task-type med samme task-id gir ulik idempotensUuid`() {
        val kontekstMedHåndterInst2HendelseTask = kontekst(taskType = "HåndterInst2HendelseTask", taskId = 7L)
        val kontekstMedAnnenTaskType = kontekst(taskType = "AnnenTask", taskId = 7L)

        assertThat(kontekstMedAnnenTaskType.idempotensUuid()).isNotEqualTo(kontekstMedHåndterInst2HendelseTask.idempotensUuid())
    }

    @Test
    fun `avledet idempotensUuid er stabil for gitt task-type og task-id`() {
        val idempotensUuid = kontekst(taskType = "HåndterInst2HendelseTask", taskId = 7L).idempotensUuid()

        assertThat(idempotensUuid).isEqualTo(UUID.fromString("9e4e846a-caea-3ba3-8bf0-013b0d1a53f1"))
    }

    private fun kontekst(
        taskType: String,
        taskId: Long,
        antallFeil: Int = 0,
    ): TaskKontekst<Unit> =
        TaskKontekst(
            task =
                Task(
                    id = taskId,
                    type = taskType,
                    status = Status.KJØRER,
                    payload = "",
                    triggerTid = Instant.now(),
                    opprettetTid = Instant.now(),
                    plukketTid = null,
                    antallFeil = antallFeil,
                    stoppaarsak = null,
                    versjon = 0,
                    sistEndretTid = Instant.now(),
                ),
            payload = Unit,
            transaksjon = mockk<Transaksjon>(),
            produsent = mockk<TaskProdusent>(),
        )
}
