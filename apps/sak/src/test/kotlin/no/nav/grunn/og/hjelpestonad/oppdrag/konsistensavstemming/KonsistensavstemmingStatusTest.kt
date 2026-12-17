package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.TaskRepository
import efterlatte.prosessering.TaskType
import efterlatte.prosessering.Transaksjon
import efterlatte.prosessering.spring.TaskService
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.config.TaskStegFeiletException
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KonsistensavstemmingStatusTest : SpringContextTest() {
    @Autowired private lateinit var konsistensavstemmingStatusRepository: KonsistensavstemmingStatusRepository

    @Autowired private lateinit var konsistensavstemmingStatusService: KonsistensavstemmingStatusService

    @Autowired private lateinit var taskRepository: TaskRepository

    @Autowired private lateinit var taskProdusent: TaskProdusent

    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired private lateinit var konsistensavstemmingPlanleggingRepository: KonsistensavstemmingPlanleggingRepository

    @Autowired private lateinit var taskService: TaskService

    private val oppdragClient =
        mockk<OppdragClient>().also {
            every { it.konsistensavstem(any(), any(), any(), any()) } just runs
        }

    @Test
    fun `avslutning fullfører avstemmingen og oppretter neste kjøring én gang`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 1)
        opprettOgStart(konsistensavstemmingsplan)
        sendBatch(KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1))
        val avsluttKonsistensavstemmingTask = avsluttTaskMedReellPlanlegging()

        repeat(2) {
            taskRepository.iEgenTransaksjon { transaksjon ->
                avsluttKonsistensavstemmingTask.utfor(kontekst(transaksjon, KonsistensavstemmingAvsluttData(konsistensavstemmingsplan.transaksjonId)))
            }
        }

        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsAvstemming(konsistensavstemmingsplan.transaksjonId)).isEqualTo(KonsistensavstemmingStatus.FULLFØRT)
            assertThat(konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato()).isEqualTo(LocalDate.of(2027, 1, 7))
        }
        assertThat(antallTasker(LagKonsistensavstemmingsplanTask.TYPE.navn)).isEqualTo(1)
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, true, konsistensavstemmingsplan.transaksjonId) }
    }

    @Test
    fun `avslutningsstatus og neste kjøring rulles tilbake samlet ved feil før commit`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 1)
        opprettOgStart(konsistensavstemmingsplan)
        sendBatch(KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1))
        val avsluttKonsistensavstemmingTask = avsluttTaskMedReellPlanlegging()

        assertThatThrownBy {
            taskRepository.iEgenTransaksjon { transaksjon ->
                avsluttKonsistensavstemmingTask.utfor(kontekst(transaksjon, KonsistensavstemmingAvsluttData(konsistensavstemmingsplan.transaksjonId)))
                assertThat(antallTasker(LagKonsistensavstemmingsplanTask.TYPE.navn)).isEqualTo(1)
                error("Feil før commit")
            }
        }.isInstanceOf(TaskStegFeiletException::class.java)

        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsAvstemming(konsistensavstemmingsplan.transaksjonId)).isEqualTo(KonsistensavstemmingStatus.STARTET)
        }
        assertThat(antallTasker(LagKonsistensavstemmingsplanTask.TYPE.navn)).isZero()
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, true, konsistensavstemmingsplan.transaksjonId) }
    }

    @Test
    fun `avslutning uten neste dato feiler før sluttmeldingen sendes`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 1).copy(avstemmingstidspunkt = LocalDateTime.of(2027, 1, 7, 22, 0))
        opprettOgStart(konsistensavstemmingsplan)
        sendBatch(KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1))
        val avsluttKonsistensavstemmingTask = avsluttTaskMedReellPlanlegging()

        assertThatThrownBy {
            taskRepository.iEgenTransaksjon { transaksjon ->
                avsluttKonsistensavstemmingTask.utfor(kontekst(transaksjon, KonsistensavstemmingAvsluttData(konsistensavstemmingsplan.transaksjonId)))
            }
        }.isInstanceOf(TaskStegFeiletException::class.java)

        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsAvstemming(konsistensavstemmingsplan.transaksjonId)).isEqualTo(KonsistensavstemmingStatus.STARTET)
        }
        assertThat(antallTasker(LagKonsistensavstemmingsplanTask.TYPE.navn)).isZero()
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, any()) }
    }

    private fun avsluttTaskMedReellPlanlegging() =
        AvsluttKonsistensavstemmingTask(
            oppdragClient = oppdragClient,
            konsistensavstemmingStatusService = konsistensavstemmingStatusService,
            konsistensavstemmingPlanleggingService =
                KonsistensavstemmingPlanleggingService(
                    konsistensavstemmingPlanleggingRepository = konsistensavstemmingPlanleggingRepository,
                    taskService = taskService,
                    avstemmingsdatoer = listOf(LocalDate.of(2027, 1, 7)),
                ),
        )

    @Test
    fun `selvstendige batcher kan fullføres i ulik rekkefølge og bare siste oppretter avslutning`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 2)
        val førsteBatch = KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1)
        val andreBatch = KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 2)
        val avsluttData = KonsistensavstemmingAvsluttData(konsistensavstemmingsplan.transaksjonId)
        opprettOgStart(konsistensavstemmingsplan)

        assertThat(antallTasker(ForberedKonsistensavstemmingBatchTask.TYPE.navn)).isEqualTo(2)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        assertThatThrownBy { avslutt(avsluttData) }.isInstanceOf(TaskStegFeiletException::class.java)
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, any()) }

        sendBatch(andreBatch)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        sendBatch(førsteBatch)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        avslutt(avsluttData)

        // Omkjøring av allerede fullførte steg sender ikke nye meldinger eller oppretter nye tasker.
        start(konsistensavstemmingsplan)
        sendBatch(andreBatch)
        avslutt(avsluttData)
        assertThat(antallTasker(ForberedKonsistensavstemmingBatchTask.TYPE.navn)).isEqualTo(2)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), true, false, konsistensavstemmingsplan.transaksjonId) }
        verify(exactly = 2) { oppdragClient.konsistensavstem(any(), false, false, konsistensavstemmingsplan.transaksjonId) }
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, true, konsistensavstemmingsplan.transaksjonId) }
    }

    @Test
    fun `stor batch lagres utenfor taskpayloaden og sendes med samme grunnlag ved omkjøring`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 1)
        val batch = KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1)
        opprettOgStart(konsistensavstemmingsplan)
        val utbetalingsoppdrag =
            List(KonsistensavstemmingService.BATCHSTØRRELSE) {
                Utbetalingsoppdrag(
                    kodeEndring = Utbetalingsoppdrag.KodeEndring.NY,
                    fagSystem = "IT28",
                    saksnummer = UUID.randomUUID().toString(),
                    aktoer = "01010199997",
                    saksbehandlerId = "Z999999",
                    avstemmingTidspunkt = konsistensavstemmingsplan.avstemmingstidspunkt,
                    utbetalingsperiode = emptyList(),
                )
            }
        val konsistensavstemmingRequest = tomForespørsel(batch).copy(utbetalingsoppdrag = utbetalingsoppdrag)
        val konsistensavstemmingService = mockk<KonsistensavstemmingService>()
        every { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch) } returns konsistensavstemmingRequest
        val forberedTask = ForberedKonsistensavstemmingBatchTask(konsistensavstemmingService, konsistensavstemmingStatusService)
        taskRepository.iEgenTransaksjon { transaksjon -> forberedTask.utfor(kontekst(transaksjon, batch)) }

        val taskType = SendKonsistensavstemmingBatchTask.TYPE
        val payload = jdbcTemplate.queryForObject("SELECT payload FROM prosessering_task WHERE type = ?", String::class.java, taskType.navn)!!
        assertThat(payload).doesNotContain("konsistensavstemmingRequest")
        val sendTaskData = taskType.deserialiser(payload)
        assertThat(sendTaskData).isEqualTo(batch)
        val sendTask = SendKonsistensavstemmingBatchTask(oppdragClient, konsistensavstemmingStatusService)
        every { oppdragClient.konsistensavstem(any(), false, false, any()) } throws IllegalStateException("Ukjent leveringsstatus")

        assertThatThrownBy {
            taskRepository.iEgenTransaksjon { transaksjon -> sendTask.utfor(kontekst(transaksjon, sendTaskData)) }
        }.isInstanceOf(TaskStegFeiletException::class.java)

        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsBatch(batch)).isEqualTo(KonsistensavstemmingBatchStatus.KLARGJORT)
            assertThat(konsistensavstemmingStatusRepository.erAlleBatcherFullført(konsistensavstemmingsplan.transaksjonId)).isFalse()
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()

        every { oppdragClient.konsistensavstem(any(), false, false, any()) } just runs
        taskRepository.iEgenTransaksjon { transaksjon -> sendTask.utfor(kontekst(transaksjon, sendTaskData)) }

        verify(exactly = 2) { oppdragClient.konsistensavstem(konsistensavstemmingRequest, false, false, batch.transaksjonId) }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsBatch(batch)).isEqualTo(KonsistensavstemmingBatchStatus.FULLFØRT)
            assertThatThrownBy { konsistensavstemmingStatusRepository.hentAvstemmingsgrunnlag(batch) }
                .isInstanceOf(IllegalStateException::class.java)
        }
    }

    @Test
    fun `batchstatus og avslutningstask rulles tilbake sammen selv etter vellykket eksternt kall`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 1)
        val batch = KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1)
        opprettOgStart(konsistensavstemmingsplan)
        taskRepository.iEgenTransaksjon { konsistensavstemmingStatusService.setKonsistensavstemmingBatchTilKlargjort(batch, tomForespørsel(batch)) }

        assertThatThrownBy {
            taskRepository.iEgenTransaksjon { transaksjon ->
                SendKonsistensavstemmingBatchTask(oppdragClient, konsistensavstemmingStatusService).utfor(kontekst(transaksjon, batch))
                error("Feil før commit")
            }
        }.isInstanceOf(TaskStegFeiletException::class.java)

        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsBatch(batch)).isEqualTo(KonsistensavstemmingBatchStatus.KLARGJORT)
            assertThat(konsistensavstemmingStatusRepository.hentAvstemmingsgrunnlag(batch)).isEqualTo(tomForespørsel(batch))
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, false, batch.transaksjonId) }
    }

    @Test
    fun `tom plan avvises før avstemmingen opprettes og startes`() {
        assertThatThrownBy {
            opprettOgStart(konsistensavstemmingsplan(antallBatcher = 0))
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Konsistensavstemmingsplan kan ikke være tom")

        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM konsistensavstemming", Int::class.java)).isZero()
        assertThat(antallTasker(ForberedKonsistensavstemmingBatchTask.TYPE.navn)).isZero()
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), any(), any(), any()) }
    }

    @Test
    fun `batch uten data stopper uten fullføring eller avslutning`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 1)
        val batch = KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1)
        opprettOgStart(konsistensavstemmingsplan)
        val konsistensavstemmingService = mockk<KonsistensavstemmingService>()
        every { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch) } returns tomForespørsel(batch)
        val forberedTask = ForberedKonsistensavstemmingBatchTask(konsistensavstemmingService, konsistensavstemmingStatusService)
        repeat(2) {
            assertThatThrownBy {
                taskRepository.iEgenTransaksjon { transaksjon ->
                    forberedTask.utfor(kontekst(transaksjon, batch))
                }
            }.isInstanceOf(TaskStegFeiletException::class.java)
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        assertThat(antallTasker(SendKonsistensavstemmingBatchTask.TYPE.navn)).isZero()
        verify(exactly = 2) { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch) }
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, batch.transaksjonId) }
        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsBatch(batch)).isEqualTo(KonsistensavstemmingBatchStatus.OPPRETTET)
        }
    }

    @Test
    fun `samtidig fullføring av siste batcher oppretter én avslutning`() {
        val konsistensavstemmingsplan = konsistensavstemmingsplan(antallBatcher = 2)
        opprettOgStart(konsistensavstemmingsplan)
        val startSending = CountDownLatch(1)
        Executors.newFixedThreadPool(2).use { executor ->
            val sendinger =
                konsistensavstemmingsplan.behandlingIderPerBatch.keys.map { batchnummer ->
                    executor.submit {
                        check(startSending.await(10, TimeUnit.SECONDS))
                        sendBatch(KonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer))
                    }
                }
            startSending.countDown()
            sendinger.forEach { it.get(10, TimeUnit.SECONDS) }
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        taskRepository.iEgenTransaksjon {
            assertThat(konsistensavstemmingStatusRepository.erAlleBatcherFullført(konsistensavstemmingsplan.transaksjonId)).isTrue()
        }
    }

    private fun konsistensavstemmingsplan(antallBatcher: Int) =
        Konsistensavstemmingsplan(
            transaksjonId = UUID.randomUUID(),
            avstemmingstidspunkt = LocalDateTime.of(2026, 12, 1, 22, 0),
            behandlingIderPerBatch = (1..antallBatcher).associateWith { listOf(UUID.randomUUID()) },
        )

    private fun opprettOgStart(konsistensavstemmingsplan: Konsistensavstemmingsplan) {
        taskRepository.iEgenTransaksjon { konsistensavstemmingStatusRepository.opprett(konsistensavstemmingsplan) }
        start(konsistensavstemmingsplan)
    }

    private fun start(konsistensavstemmingsplan: Konsistensavstemmingsplan) =
        taskRepository.iEgenTransaksjon { transaksjon ->
            StartKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService)
                .utfor(kontekst(transaksjon, StartKonsistensavstemmingTaskData(konsistensavstemmingsplan.transaksjonId)))
        }

    private fun sendBatch(batch: KonsistensavstemmingBatchTaskData) {
        taskRepository.iEgenTransaksjon {
            val batchstatus = konsistensavstemmingStatusService.hentOgLåsBatchstatusForKlargjøring(batch)
            if (batchstatus == KonsistensavstemmingBatchStatus.OPPRETTET) konsistensavstemmingStatusService.setKonsistensavstemmingBatchTilKlargjort(batch, tomForespørsel(batch))
        }
        taskRepository.iEgenTransaksjon { transaksjon ->
            SendKonsistensavstemmingBatchTask(oppdragClient, konsistensavstemmingStatusService).utfor(kontekst(transaksjon, batch))
        }
    }

    private fun avslutt(avsluttData: KonsistensavstemmingAvsluttData) =
        taskRepository.iEgenTransaksjon { transaksjon ->
            AvsluttKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService, mockk(relaxed = true)).utfor(kontekst(transaksjon, avsluttData))
        }

    private fun tomForespørsel(batch: KonsistensavstemmingBatchTaskData) = KonsistensavstemmingRequest("IT28", emptyList(), konsistensavstemmingStatusRepository.hentAvstemmingstidspunkt(batch.transaksjonId))

    private fun <P : Any> kontekst(
        transaksjon: Transaksjon,
        payload: P,
    ): TaskKontekst<P> {
        val utsattTaskProdusent =
            object : TaskProdusent by taskProdusent {
                override fun <Q : Any> opprett(
                    transaksjon: Transaksjon,
                    type: TaskType<Q>,
                    payload: Q,
                    triggerTid: Instant?,
                    metadata: Map<String, String>,
                ): TaskId = taskProdusent.opprett(transaksjon, type, payload, Instant.now().plusSeconds(3600), metadata)
            }
        return TaskKontekst(mockk(), payload, transaksjon, utsattTaskProdusent)
    }

    private fun antallTasker(type: String) = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM prosessering_task WHERE type = ?", Int::class.java, type)
}
