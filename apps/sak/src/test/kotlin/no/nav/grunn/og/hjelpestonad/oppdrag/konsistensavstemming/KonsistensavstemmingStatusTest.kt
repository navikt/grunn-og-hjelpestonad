package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.TaskRepository
import efterlatte.prosessering.TaskType
import efterlatte.prosessering.Transaksjon
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.config.TaskStegFeiletException
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.time.LocalDateTime
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class KonsistensavstemmingStatusTest : SpringContextTest() {
    @Autowired private lateinit var statusRepository: KonsistensavstemmingStatusRepository

    @Autowired private lateinit var statusService: KonsistensavstemmingStatusService

    @Autowired private lateinit var taskRepository: TaskRepository

    @Autowired private lateinit var taskProdusent: TaskProdusent

    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private val oppdragClient =
        mockk<OppdragClient>().also {
            every { it.konsistensavstem(any(), any(), any(), any()) } just runs
        }

    @Test
    fun `selvstendige batcher kan fullføres i ulik rekkefølge og bare siste oppretter avslutning`() {
        val startdata = startdata(antallBatcher = 2)
        val førsteBatch = startdata.lagBatch(batchnummer = 1)!!
        val andreBatch = startdata.lagBatch(batchnummer = 2)!!
        opprettOgStart(startdata)

        assertThat(antallTasker(ForberedKonsistensavstemmingBatchTask.TYPE.navn)).isEqualTo(2)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        assertThatThrownBy { avslutt(startdata.avsluttData()) }.isInstanceOf(TaskStegFeiletException::class.java)
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, any()) }

        sendBatch(andreBatch)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        sendBatch(førsteBatch)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        avslutt(startdata.avsluttData())

        // Omkjøring av allerede fullførte steg sender ikke nye meldinger eller oppretter nye tasker.
        start(startdata)
        sendBatch(andreBatch)
        avslutt(startdata.avsluttData())
        assertThat(antallTasker(ForberedKonsistensavstemmingBatchTask.TYPE.navn)).isEqualTo(2)
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), true, false, startdata.transaksjonId) }
        verify(exactly = 2) { oppdragClient.konsistensavstem(any(), false, false, startdata.transaksjonId) }
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, true, startdata.transaksjonId) }
    }

    @Test
    fun `sendefeil beholder ufullført batch og oppretter ingen avslutning`() {
        val startdata = startdata(antallBatcher = 1)
        val batch = startdata.lagBatch(batchnummer = 1)!!
        opprettOgStart(startdata)
        every { oppdragClient.konsistensavstem(any(), false, false, any()) } throws IllegalStateException("Ukjent leveringsstatus")

        assertThatThrownBy { sendBatch(batch) }.isInstanceOf(TaskStegFeiletException::class.java)

        taskRepository.iEgenTransaksjon {
            assertThat(statusRepository.hentOgLåsBatch(batch)).isEqualTo(KonsistensavstemmingBatchStatus.KLARGJORT)
            assertThat(statusRepository.erAlleBatcherFullført(startdata.transaksjonId)).isFalse()
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
    }

    @Test
    fun `batchstatus og avslutningstask rulles tilbake sammen selv etter vellykket eksternt kall`() {
        val startdata = startdata(antallBatcher = 1)
        val batch = startdata.lagBatch(batchnummer = 1)!!
        opprettOgStart(startdata)
        taskRepository.iEgenTransaksjon { statusService.markerBatchKlargjort(batch) }

        assertThatThrownBy {
            taskRepository.iEgenTransaksjon { transaksjon ->
                KonsistensavstemmingTask(oppdragClient, statusService).utfor(kontekst(transaksjon, taskData(batch)))
                error("Feil før commit")
            }
        }.isInstanceOf(TaskStegFeiletException::class.java)

        taskRepository.iEgenTransaksjon {
            assertThat(statusRepository.hentOgLåsBatch(batch)).isEqualTo(KonsistensavstemmingBatchStatus.KLARGJORT)
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isZero()
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, false, batch.transaksjonId) }
    }

    @Test
    fun `tom avstemming oppretter avslutning etter start`() {
        val startdata = startdata(antallBatcher = 0)
        opprettOgStart(startdata)
        assertThat(antallTasker(ForberedKonsistensavstemmingBatchTask.TYPE.navn)).isZero()
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        avslutt(startdata.avsluttData())
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, true, startdata.transaksjonId) }
    }

    @Test
    fun `batch uten løpende oppdrag fullføres og avsluttes uten datasending`() {
        val startdata = startdata(antallBatcher = 1)
        val batch = startdata.lagBatch(batchnummer = 1)!!
        opprettOgStart(startdata)
        val konsistensavstemmingService = mockk<KonsistensavstemmingService>()
        every { konsistensavstemmingService.lagTaskData(batch) } returns taskData(batch)
        val forberedTask = ForberedKonsistensavstemmingBatchTask(konsistensavstemmingService, statusService)
        repeat(2) {
            taskRepository.iEgenTransaksjon { transaksjon ->
                forberedTask.utfor(kontekst(transaksjon, batch))
            }
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        assertThat(antallTasker(KonsistensavstemmingTask.TYPE.navn)).isZero()
        verify(exactly = 1) { konsistensavstemmingService.lagTaskData(batch) }
        taskRepository.iEgenTransaksjon {
            assertThat(statusRepository.hentOgLåsBatch(batch)).isEqualTo(KonsistensavstemmingBatchStatus.FULLFØRT)
        }
    }

    @Test
    fun `samtidig fullføring av siste batcher oppretter én avslutning`() {
        val startdata = startdata(antallBatcher = 2)
        opprettOgStart(startdata)
        val startSending = CountDownLatch(1)
        Executors.newFixedThreadPool(2).use { executor ->
            val sendinger =
                startdata.behandlingIderPerBatch.keys.map { batchnummer ->
                    executor.submit {
                        check(startSending.await(10, TimeUnit.SECONDS))
                        sendBatch(startdata.lagBatch(batchnummer)!!)
                    }
                }
            startSending.countDown()
            sendinger.forEach { it.get(10, TimeUnit.SECONDS) }
        }
        assertThat(antallTasker(AvsluttKonsistensavstemmingTask.TYPE.navn)).isEqualTo(1)
        taskRepository.iEgenTransaksjon {
            assertThat(statusRepository.erAlleBatcherFullført(startdata.transaksjonId)).isTrue()
        }
    }

    private fun startdata(antallBatcher: Int) =
        KonsistensavstemmingStartdata(
            transaksjonId = UUID.randomUUID(),
            avstemmingstidspunkt = LocalDateTime.of(2026, 12, 1, 22, 0),
            behandlingIderPerBatch = (1..antallBatcher).associateWith { listOf(UUID.randomUUID()) },
        )

    private fun opprettOgStart(startdata: KonsistensavstemmingStartdata) {
        taskRepository.iEgenTransaksjon { statusRepository.opprett(startdata) }
        start(startdata)
    }

    private fun start(startdata: KonsistensavstemmingStartdata) =
        taskRepository.iEgenTransaksjon { transaksjon ->
            StartKonsistensavstemmingTask(oppdragClient, statusService).utfor(kontekst(transaksjon, startdata))
        }

    private fun sendBatch(batch: KonsistensavstemmingBatchData) {
        taskRepository.iEgenTransaksjon {
            if (!statusService.erBatchKlargjort(batch)) statusService.markerBatchKlargjort(batch)
        }
        taskRepository.iEgenTransaksjon { transaksjon ->
            KonsistensavstemmingTask(oppdragClient, statusService).utfor(kontekst(transaksjon, taskData(batch)))
        }
    }

    private fun avslutt(avsluttData: KonsistensavstemmingAvsluttData) =
        taskRepository.iEgenTransaksjon { transaksjon ->
            AvsluttKonsistensavstemmingTask(oppdragClient, statusService).utfor(kontekst(transaksjon, avsluttData))
        }

    private fun taskData(batch: KonsistensavstemmingBatchData) =
        KonsistensavstemmingTaskData(
            KonsistensavstemmingRequest("IT28", emptyList(), batch.avstemmingstidspunkt),
            batch,
        )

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
