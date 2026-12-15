package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.Status
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.spring.TaskService
import io.mockk.mockk
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.prosessering.ProsesseringRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.util.UUID

class KonsistensavstemmingAktiveringTest : SpringContextTest() {
    private val avstemmingsdatoer = listOf(LocalDate.of(2027, 1, 7), LocalDate.of(2027, 7, 1))

    @Autowired private lateinit var konsistensavstemmingPlanleggingRepository: KonsistensavstemmingPlanleggingRepository

    @Autowired private lateinit var taskService: TaskService

    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    @Autowired private lateinit var prosesseringRepository: ProsesseringRepository

    @Test
    fun `aktivering oppretter bare første task uten duplikater ved gjentatt aktivering`() {
        repeat(2) { aktiverDatoene() }

        assertThat(hentTriggerTider()).containsExactly(Instant.parse("2027-01-07T21:00:00Z"))
    }

    @Test
    fun `tasker og aktivering rulles tilbake sammen og kan forsøkes på nytt`() {
        assertThatThrownBy {
            TransactionTemplate(transactionManager).executeWithoutResult {
                aktiverDatoene()
                assertThat(hentTriggerTider()).hasSize(1)
                error("Feil før commit")
            }
        }.isInstanceOf(IllegalStateException::class.java)

        assertThat(hentTriggerTider()).isEmpty()

        aktiverDatoene()

        assertThat(hentTriggerTider()).hasSize(1)
    }

    @Test
    fun `manuell omkjøring endrer ikke tidspunktet som sperrer tidlig oppstart`() {
        val avstemmingstidspunkt = LocalDate.now(OSLO_TIDSSONE).plusDays(1).atTime(22, 0)
        val taskId =
            taskService
                .opprettIEgenTransaksjon(
                    type = LagKonsistensavstemmingsplanTask.TYPE,
                    payload = LagKonsistensavstemmingsplanTaskData(UUID.randomUUID(), avstemmingstidspunkt),
                    triggerTid = avstemmingstidspunkt.atZone(OSLO_TIDSSONE).toInstant(),
                ).verdi
        val opprettetTask = prosesseringRepository.hentTask(taskId)!!
        prosesseringRepository.endreStatus(taskId, opprettetTask.versjon, Status.KLAR)
        val manueltStartetTask = prosesseringRepository.hentTask(taskId)!!
        val planTaskData = LagKonsistensavstemmingsplanTask.TYPE.deserialiser(manueltStartetTask.payload!!)

        assertThat(manueltStartetTask.triggerTid).isBefore(opprettetTask.triggerTid)
        assertThat(planTaskData.avstemmingstidspunkt).isEqualTo(avstemmingstidspunkt)
        val klokkeFørAvstemming = Clock.fixed(opprettetTask.triggerTid.minusSeconds(1), OSLO_TIDSSONE)
        assertThatThrownBy {
            LagKonsistensavstemmingsplanTask(
                konsistensavstemmingService = mockk(),
                clock = klokkeFørAvstemming,
            ).utfor(TaskKontekst(mockk(), planTaskData, mockk(), mockk()))
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Konsistensavstemming kan ikke starte før avtalt avstemmingstidspunkt")
    }

    @Test
    fun `fullføring oppretter neste dato én gang og rulles tilbake sammen med tasken`() {
        aktiverDatoene()
        assertThatThrownBy {
            TransactionTemplate(transactionManager).executeWithoutResult {
                planleggingService().opprettNesteKjøring(avstemmingsdatoer.first())
                assertThat(hentTriggerTider()).hasSize(2)
                error("Feil før commit")
            }
        }.isInstanceOf(IllegalStateException::class.java)
        assertThat(hentTriggerTider()).hasSize(1)

        repeat(2) {
            TransactionTemplate(transactionManager).executeWithoutResult {
                planleggingService().opprettNesteKjøring(avstemmingsdatoer.first())
            }
        }

        assertThat(hentTriggerTider()).containsExactly(Instant.parse("2027-01-07T21:00:00Z"), Instant.parse("2027-07-01T20:00:00Z"))
    }

    private fun aktiverDatoene() {
        TransactionTemplate(transactionManager).executeWithoutResult {
            planleggingService().aktiver()
        }
    }

    private fun planleggingService() =
        KonsistensavstemmingPlanleggingService(
            konsistensavstemmingPlanleggingRepository = konsistensavstemmingPlanleggingRepository,
            taskService = taskService,
            clock = Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), OSLO_TIDSSONE),
            avstemmingsdatoer = avstemmingsdatoer,
        )

    private fun hentTriggerTider(): List<Instant> =
        jdbcTemplate.query(
            "SELECT trigger_tid FROM prosessering_task WHERE type = ? ORDER BY trigger_tid",
            { rad, _ -> rad.getObject("trigger_tid", OffsetDateTime::class.java).toInstant() },
            LagKonsistensavstemmingsplanTask.TYPE.navn,
        )
}
