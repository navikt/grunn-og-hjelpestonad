package no.nav.grunn.og.hjelpestonad.config

import efterlatte.prosessering.Sporing
import efterlatte.prosessering.Status
import efterlatte.prosessering.TaskRepository
import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.prosessering.ProsesseringRepository
import no.nav.grunn.og.hjelpestonad.task.lagUuidTaskType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.TestComponent
import org.springframework.boot.test.web.server.LocalServerPort
import org.springframework.context.annotation.Import
import org.springframework.context.annotation.Profile
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import javax.sql.DataSource

@Import(SpringTransaksjonTaskRepositoryTest.KorrelasjonstestController::class)
class SpringTransaksjonTaskRepositoryTest : SpringContextTest() {
    @TestComponent
    @RestController
    @Profile("integrasjonstest")
    class KorrelasjonstestController(
        private val taskRepository: TaskRepository,
        private val taskService: TaskService,
    ) {
        @PostMapping("/internal/korrelasjonstest")
        fun opprettTask(): Long =
            taskRepository
                .iEgenTransaksjon {
                    taskService.opprett(
                        type = lagUuidTaskType("korrelasjonstest"),
                        payload = UUID.randomUUID(),
                        triggerTid = Instant.now().plus(1, ChronoUnit.DAYS),
                    )
                }.verdi
    }

    @Autowired
    private lateinit var taskRepository: TaskRepository

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @LocalServerPort
    private var lokalServerport: Int = 0

    @Autowired
    private lateinit var prosesseringRepository: ProsesseringRepository

    @Autowired
    private lateinit var dataSource: DataSource

    @Autowired
    private lateinit var transactionManager: PlatformTransactionManager

    @Test
    fun `bruker adapteren og ikke bibliotekets standardrepository`() {
        assertThat(taskRepository).isInstanceOf(SpringTransaksjonTaskRepository::class.java)
    }

    @Test
    fun `task opprettet fra HTTP lagrer korrelasjons-ID i metadata`() {
        val taskId =
            requireNotNull(
                testRestClientBuilder()
                    .baseUrl("http://localhost:$lokalServerport")
                    .build()
                    .post()
                    .uri("/internal/korrelasjonstest")
                    .retrieve()
                    .body(Long::class.java),
            )

        val lagretTask = requireNotNull(taskRepository.finn(taskId))
        assertThat(lagretTask.metadata["traceId"]).isNotBlank()
    }

    @Test
    fun `skriving via Spring og fullføring med historikk committes sammen`() {
        val taskId = opprettTaskSomIkkePlukkes()

        taskRepository.iEgenTransaksjon { transaksjon ->
            skrivViaSpring(taskId)
            taskRepository.markerFullført(transaksjon, taskId, node = "testnode")
        }

        assertThat(taskRepository.finn(taskId)?.status).isEqualTo(Status.FULLFØRT)
        val hendelseslogg = prosesseringRepository.hentLogg(taskId)
        assertThat(hendelseslogg.map { it.melding }).containsExactly("test", "KJØRER -> FULLFØRT")
        assertThat(hendelseslogg.last().endretAv).isEqualTo("system")
        assertThat(hendelseslogg.last().node).isEqualTo("testnode")
    }

    @Test
    fun `feil i steget ruller tilbake skriving via Spring og fullføring med historikk`() {
        val taskId = opprettTaskSomIkkePlukkes()

        assertThatThrownBy {
            taskRepository.iEgenTransaksjon { transaksjon ->
                skrivViaSpring(taskId)
                taskRepository.markerFullført(transaksjon, taskId, node = "testnode")
                error("hemmelig-detalj")
            }
        }.isInstanceOf(TaskStegFeiletException::class.java)

        assertThat(taskRepository.finn(taskId)?.status).isEqualTo(Status.KLAR)
        assertThat(prosesseringRepository.hentLogg(taskId)).isEmpty()
    }

    @Test
    fun `strukturert feilhistorikk er skjermet og bevares etter vellykket nytt forsøk`() {
        val taskId = opprettTaskSomIkkePlukkes()
        val opprinneligException =
            IllegalStateException("hemmelig-melding", IllegalArgumentException("hemmelig-årsak")).apply {
                addSuppressed(IllegalStateException("hemmelig-suppressed"))
            }
        val taskStegFeiletException =
            assertThrows<TaskStegFeiletException> {
                taskRepository.iEgenTransaksjon<Unit> { throw opprinneligException }
            }

        taskRepository.markFeilet(
            id = taskId,
            nyStatus = Status.KLAR,
            stoppaarsak = null,
            nesteTriggerTid = Instant.now().plus(1, ChronoUnit.DAYS),
            feilmelding = taskStegFeiletException.message,
            stacktrace = taskStegFeiletException.stackTraceToString(),
            node = "testnode",
            exceptionClass = taskStegFeiletException.javaClass.name,
        )
        taskRepository.iEgenTransaksjon { transaksjon ->
            taskRepository.markerFullført(transaksjon, taskId, node = "testnode")
        }

        val hendelseslogg = prosesseringRepository.hentLogg(taskId)
        assertThat(hendelseslogg).hasSize(2)
        assertThat(hendelseslogg.map { it.node }).containsOnly("testnode")
        assertThat(hendelseslogg.map { it.endretAv }).containsOnly("system")
        val feilhistorikk = jacksonObjectMapper().readTree(hendelseslogg.first().melding)
        assertThat(feilhistorikk["tilStatus"].asText()).isEqualTo("KLAR")
        assertThat(feilhistorikk["antallFeil"].asInt()).isEqualTo(1)
        assertThat(feilhistorikk["feilmelding"].asText()).isEqualTo(taskStegFeiletException.message)
        assertThat(feilhistorikk["exceptionClass"].asText()).isEqualTo(TaskStegFeiletException::class.java.name)
        assertThat(feilhistorikk["stackTrace"].asText())
            .contains(TaskStegFeiletException::class.java.name, "IllegalStateException")
            .doesNotContain("hemmelig-melding", "hemmelig-årsak", "hemmelig-suppressed")
        assertThat(hendelseslogg.last().melding).isEqualTo("KJØRER -> FULLFØRT")
        assertThat(taskRepository.finn(taskId)?.status).isEqualTo(Status.FULLFØRT)
    }

    @Test
    fun `exception som kastes videre har verken cause, suppressed eller meldinger fra årsakskjeden`() {
        val opprinneligException =
            IllegalStateException("hemmelig-melding", IllegalArgumentException("hemmelig-årsak")).apply {
                addSuppressed(IllegalStateException("hemmelig-suppressed"))
            }

        val taskStegFeiletException =
            assertThrows<TaskStegFeiletException> {
                taskRepository.iEgenTransaksjon<Unit> { throw opprinneligException }
            }

        assertThat(taskStegFeiletException).hasNoCause()
        assertThat(taskStegFeiletException.suppressed).isEmpty()
        assertThat(taskStegFeiletException.stackTraceToString())
            .doesNotContain("hemmelig-melding", "hemmelig-årsak", "hemmelig-suppressed")
    }

    @Test
    fun `exception som kastes videre viser klassene i årsakskjeden og stacken der feilen oppsto`() {
        val opprinneligException = IllegalStateException("hemmelig-melding", IllegalArgumentException("hemmelig-årsak"))

        val taskStegFeiletException =
            assertThrows<TaskStegFeiletException> {
                taskRepository.iEgenTransaksjon<Unit> { throw opprinneligException }
            }

        assertThat(taskStegFeiletException.message)
            .isEqualTo("Task-steg feilet: IllegalStateException → IllegalArgumentException. Se team logs.")
        assertThat(taskStegFeiletException.stackTrace).isEqualTo(opprinneligException.stackTrace)
    }

    @Test
    fun `exception som kastes videre lenker til team logs for trace-ID-en motoren har satt`() {
        val traceId = "c3a78dd65cf52cfa23da3153b151debc"
        val teamLogsLenkebygger = TeamLogsLenkebygger(appnavn = "grunn-og-hjelpestonad", gcpProsjekt = "grunn-og-hjelp-dev-bda6")
        val taskRepositoryMedTeamLogsLenke =
            SpringTransaksjonTaskRepository(
                delegate = taskRepository,
                dataSource = dataSource,
                transactionTemplate = TransactionTemplate(transactionManager),
                teamLogsLenkebygger = teamLogsLenkebygger,
            )

        val taskStegFeiletException =
            assertThrows<TaskStegFeiletException> {
                Sporing.kjorMedTraceId(traceId) {
                    taskRepositoryMedTeamLogsLenke.iEgenTransaksjon<Unit> { error("hemmelig-melding") }
                }
            }

        assertThat(taskStegFeiletException.message).isEqualTo(
            "Task-steg feilet: IllegalStateException. Se team logs:\n${teamLogsLenkebygger.lagLenkeMedTraceId(traceId)}",
        )
    }

    /** Trigger-tid i morgen, så motoren ikke plukker tasken mens testen kjører. */
    private fun opprettTaskSomIkkePlukkes(): Long =
        taskRepository.insertIEgenTransaksjon(
            type = "adapter-test",
            payload = UUID.randomUUID().toString(),
            triggerTid = Instant.now().plus(1, ChronoUnit.DAYS),
        )

    /** JdbcTemplate henter tilkoblingen Spring har bundet til tråden, slik repositoryene i stegene gjør. */
    private fun skrivViaSpring(taskId: Long) {
        jdbcTemplate.update(
            "INSERT INTO prosessering_task_hendelse (task_id, type, melding, endret_av, node) VALUES (?, 'KOMMENTAR', 'test', 'test', 'test')",
            taskId,
        )
    }
}
