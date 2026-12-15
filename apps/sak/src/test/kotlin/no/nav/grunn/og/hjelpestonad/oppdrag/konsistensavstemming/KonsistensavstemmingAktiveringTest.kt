package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.Status
import efterlatte.prosessering.TaskKontekst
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
import java.time.ZoneId
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KonsistensavstemmingAktiveringTest : SpringContextTest() {
    private val avstemmingsdatoer = listOf(LocalDate.of(2027, 1, 7), LocalDate.of(2027, 2, 2))

    @Autowired private lateinit var konsistensavstemmingPlanleggingRepository: KonsistensavstemmingPlanleggingRepository

    @Autowired private lateinit var konsistensavstemmingService: KonsistensavstemmingService

    @Autowired private lateinit var lagKonsistensavstemmingsplanTask: LagKonsistensavstemmingsplanTask

    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired private lateinit var transactionManager: PlatformTransactionManager

    @Autowired private lateinit var prosesseringRepository: ProsesseringRepository

    @Test
    fun `aktivering oppretter bare første task uten duplikater ved gjentatt aktivering`() {
        repeat(2) { aktiverDatoene() }

        assertThat(hentTriggerTider()).containsExactly(konsistensavstemmingTriggerTid(avstemmingsdatoer.first()))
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
    fun `samtidige aktiveringer oppretter bare én task for første dato`() {
        val startAktivering = CountDownLatch(1)
        Executors.newFixedThreadPool(2).use { executor ->
            val aktiveringer =
                (1..2).map {
                    executor.submit {
                        check(startAktivering.await(10, TimeUnit.SECONDS))
                        aktiverDatoene()
                    }
                }
            startAktivering.countDown()
            aktiveringer.forEach { it.get(10, TimeUnit.SECONDS) }
        }

        assertThat(hentTriggerTider()).hasSize(1)
    }

    @Test
    fun `manuell omkjøring endrer ikke tidspunktet som sperrer tidlig oppstart`() {
        aktiverDatoene()
        val taskId = jdbcTemplate.queryForObject("SELECT id FROM prosessering_task WHERE type = ?", Long::class.java, LagKonsistensavstemmingsplanTask.TYPE.navn)!!
        val opprettetTask = prosesseringRepository.hentTask(taskId)!!
        prosesseringRepository.endreStatus(taskId, opprettetTask.versjon, Status.KLAR)
        val manueltStartetTask = prosesseringRepository.hentTask(taskId)!!
        val planTaskData = LagKonsistensavstemmingsplanTask.TYPE.deserialiser(manueltStartetTask.payload!!)

        assertThat(manueltStartetTask.triggerTid).isBefore(opprettetTask.triggerTid)
        assertThatThrownBy {
            LagKonsistensavstemmingsplanTask(
                konsistensavstemmingService = konsistensavstemmingService,
                taskService = mockk(),
                clock = Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), ZoneId.of("Europe/Oslo")),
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

        assertThat(hentTriggerTider()).containsExactlyElementsOf(avstemmingsdatoer.map(::konsistensavstemmingTriggerTid))
    }

    private fun aktiverDatoene() {
        TransactionTemplate(transactionManager).executeWithoutResult {
            planleggingService().aktiver()
        }
    }

    private fun planleggingService() =
        KonsistensavstemmingPlanleggingService(
            konsistensavstemmingPlanleggingRepository = konsistensavstemmingPlanleggingRepository,
            lagKonsistensavstemmingsplanTask = lagKonsistensavstemmingsplanTask,
            clock = Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), ZoneId.of("Europe/Oslo")),
            avstemmingsdatoer = avstemmingsdatoer,
        )

    private fun hentTriggerTider(): List<Instant> =
        jdbcTemplate.query(
            "SELECT trigger_tid FROM prosessering_task WHERE type = ? ORDER BY trigger_tid",
            { rad, _ -> rad.getObject("trigger_tid", OffsetDateTime::class.java).toInstant() },
            LagKonsistensavstemmingsplanTask.TYPE.navn,
        )
}
