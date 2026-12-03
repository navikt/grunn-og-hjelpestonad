package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.TaskType
import efterlatte.prosessering.spring.TaskService
import io.mockk.Called
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsperiode
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.oppdrag.AvstemmingsoppdragReferanse
import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpYtelsestype
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragClient
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultat
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultatRepository
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragStatus
import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

class KonsistensavstemmingTest {
    private val avstemmingsdato = LocalDate.of(2026, 12, 1)
    private val kildeBehandlingId = UUID.randomUUID()
    private val fagsakId = UUID.randomUUID()
    private val kildeperiode =
        Utbetalingsperiode(
            erEndringPåEksisterendePeriode = false,
            periodeId = 7,
            forrigePeriodeId = 6,
            datoForVedtak = avstemmingsdato.minusMonths(2),
            klassifisering = "GHGSORMG",
            vedtakdatoFom = avstemmingsdato.minusMonths(1),
            vedtakdatoTom = avstemmingsdato.plusYears(1),
            sats = 1235.toBigDecimal(),
            satsType = Utbetalingsperiode.SatsType.MND,
            utbetalesTil = "01010199997",
            behandlingId = 42,
        )
    private val utbetalingsoppdrag =
        Utbetalingsoppdrag(
            kodeEndring = Utbetalingsoppdrag.KodeEndring.NY,
            fagSystem = "IT28",
            saksnummer = "17",
            aktoer = "01010199997",
            saksbehandlerId = "Z999999",
            avstemmingTidspunkt = avstemmingsdato.atStartOfDay(),
            utbetalingsperiode = listOf(kildeperiode),
        )
    private val utbetalingsandel =
        Utbetalingsandel(
            fom = kildeperiode.vedtakdatoFom,
            tom = avstemmingsdato,
            beløp = 1235,
            ytelsestype = GrunnOgHjelpYtelsestype.GRUNNSTØNAD,
            periodeId = 7,
            forrigePeriodeId = 6,
            kildeBehandlingId = kildeBehandlingId,
        )
    private val kildeOppdragResultat =
        OppdragResultat(kildeBehandlingId, fagsakId, utbetalingsoppdrag, OppdragStatus.KVITTERT_OK, andeler = setOf(utbetalingsandel))

    @Test
    fun `klargjør hele ID-utvalget i batcher med høyst 500 oppdrag før start`() {
        val oppdragResultatRepository = mockk<OppdragResultatRepository>()
        val oppdragOpprettetTilOgMed = avstemmingsdato.atTime(22, 0)
        val oppdragReferanser = List(501) { AvstemmingsoppdragReferanse(UUID.randomUUID(), UUID.randomUUID()) }
        every { oppdragResultatRepository.hentAvstemmingstidspunktIDatabasen() } returns oppdragOpprettetTilOgMed
        every { oppdragResultatRepository.harUavklarteOppdragTilAvstemming(oppdragOpprettetTilOgMed, OppdragStatus.FERDIG) } returns false
        every { oppdragResultatRepository.finnSisteOppdragTilAvstemming(oppdragOpprettetTilOgMed) } returns oppdragReferanser
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, mockk<FagsakService>(), mockk<TaskService>(), mockk<KonsistensavstemmingStatusRepository>(relaxed = true))
        val produsent = mockk<TaskProdusent>(relaxed = true)
        val transaksjonId = UUID.randomUUID()

        ForberedKonsistensavstemmingTask(konsistensavstemmingService).utfor(TaskKontekst(mockk(), transaksjonId, mockk(), produsent))

        verify(exactly = 1) {
            produsent.opprett(
                any(),
                StartKonsistensavstemmingTask.TYPE,
                match {
                    it.transaksjonId == transaksjonId &&
                        it.behandlingIderPerBatch[1] == oppdragReferanser.take(500).map { oppdragReferanse -> oppdragReferanse.behandlingId } &&
                        it.behandlingIderPerBatch[2] == listOf(oppdragReferanser.last().behandlingId) &&
                        it.behandlingIderPerBatch.size == 2
                },
                any(),
                any(),
            )
        }
    }

    @Test
    fun `uavklart oppdrag oppretter ingen starttask eller melding`() {
        val oppdragResultatRepository = mockk<OppdragResultatRepository>()
        every { oppdragResultatRepository.hentAvstemmingstidspunktIDatabasen() } returns avstemmingsdato.atTime(22, 0)
        every { oppdragResultatRepository.harUavklarteOppdragTilAvstemming(any(), OppdragStatus.FERDIG) } returns true
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, mockk<FagsakService>(), mockk<TaskService>(), mockk<KonsistensavstemmingStatusRepository>())
        val produsent = mockk<TaskProdusent>(relaxed = true)

        assertThatThrownBy {
            ForberedKonsistensavstemmingTask(konsistensavstemmingService).utfor(TaskKontekst(mockk(), UUID.randomUUID(), mockk(), produsent))
        }.isInstanceOf(IllegalStateException::class.java)

        verify { produsent wasNot Called }
        verify(exactly = 0) { oppdragResultatRepository.finnSisteOppdragTilAvstemming(any()) }
    }

    @Test
    fun `bruker avkortet andel og bevarer opprinnelig vedtak og henvisning ved ingen endring`() {
        val sisteOppdragResultat =
            kildeOppdragResultat.copy(
                behandlingId = UUID.randomUUID(),
                status = OppdragStatus.INGEN_ENDRING,
                utbetalingsoppdrag = utbetalingsoppdrag.copy(utbetalingsperiode = emptyList()),
            )

        val avstemmingsoppdrag = lagKonsistensavstemmingsoppdrag(sisteOppdragResultat, mapOf(kildeBehandlingId to kildeOppdragResultat), "02020299998", avstemmingsdato)!!

        assertThat(avstemmingsoppdrag.aktoer).isEqualTo("02020299998")
        assertThat(avstemmingsoppdrag.utbetalingsperiode).containsExactly(
            kildeperiode.copy(vedtakdatoTom = avstemmingsdato, utbetalesTil = "02020299998"),
        )
    }

    @Test
    fun `tar med fremtidige perioder men utelater utløpte og nullbeløp`() {
        val fremtidigAndel = utbetalingsandel.copy(fom = avstemmingsdato.plusMonths(1), tom = avstemmingsdato.plusMonths(2))
        val sisteOppdragResultat =
            kildeOppdragResultat.copy(
                andeler = setOf(fremtidigAndel, utbetalingsandel.copy(tom = avstemmingsdato.minusDays(1)), utbetalingsandel.copy(beløp = 0)),
            )

        val avstemmingsoppdrag = lagKonsistensavstemmingsoppdrag(sisteOppdragResultat, mapOf(kildeBehandlingId to kildeOppdragResultat), "01010199997", avstemmingsdato)!!

        assertThat(avstemmingsoppdrag.utbetalingsperiode).containsExactly(kildeperiode.copy(vedtakdatoFom = fremtidigAndel.fom, vedtakdatoTom = fremtidigAndel.tom))
    }

    @Test
    fun `fullt opphør gir ikke avstemmingsoppdrag`() {
        assertThat(lagKonsistensavstemmingsoppdrag(kildeOppdragResultat.copy(andeler = emptySet()), emptyMap(), "01010199997", avstemmingsdato)).isNull()
    }

    @Test
    fun `uavklart oppdrag og manglende kilde er systemfeil`() {
        assertThatThrownBy {
            lagKonsistensavstemmingsoppdrag(kildeOppdragResultat.copy(status = OppdragStatus.LAGT_PÅ_KØ), emptyMap(), "01010199997", avstemmingsdato)
        }.isInstanceOf(IllegalStateException::class.java)
        assertThatThrownBy {
            lagKonsistensavstemmingsoppdrag(kildeOppdragResultat, emptyMap(), "01010199997", avstemmingsdato)
        }.isInstanceOf(IllegalStateException::class.java)
    }

    @Test
    fun `sender hver batch i egen task med samme tidspunkt og ID og avslutter etter siste batch`() {
        val oppdragClient = mockk<OppdragClient>()
        every { oppdragClient.konsistensavstem(any(), any(), any(), any()) } just runs
        val konsistensavstemmingService = mockk<KonsistensavstemmingService>()
        val startdata = KonsistensavstemmingStartdata(UUID.randomUUID(), avstemmingsdato.atTime(22, 0), mapOf(1 to List(500) { UUID.randomUUID() }, 2 to listOf(UUID.randomUUID())))
        val førsteBatch = startdata.lagBatch(batchnummer = 1)!!
        val andreBatch = startdata.lagBatch(batchnummer = 2)!!
        val førsteForespørsel = KonsistensavstemmingRequest("IT28", List(500) { utbetalingsoppdrag.copy(saksnummer = it.toString()) }, startdata.avstemmingstidspunkt)
        val andreForespørsel = førsteForespørsel.copy(utbetalingsoppdrag = listOf(utbetalingsoppdrag.copy(saksnummer = "500")))
        every { konsistensavstemmingService.lagTaskData(førsteBatch) } returns KonsistensavstemmingTaskData(førsteForespørsel, førsteBatch)
        every { konsistensavstemmingService.lagTaskData(andreBatch) } returns KonsistensavstemmingTaskData(andreForespørsel, andreBatch)

        kjørTaskkjede(startdata, konsistensavstemmingService, oppdragClient)

        verifyOrder {
            oppdragClient.konsistensavstem(førsteForespørsel.copy(utbetalingsoppdrag = emptyList()), true, false, startdata.transaksjonId)
            oppdragClient.konsistensavstem(førsteForespørsel, false, false, startdata.transaksjonId)
            oppdragClient.konsistensavstem(andreForespørsel, false, false, startdata.transaksjonId)
            oppdragClient.konsistensavstem(førsteForespørsel.copy(utbetalingsoppdrag = emptyList()), false, true, startdata.transaksjonId)
        }
        verify(exactly = 4) { oppdragClient.konsistensavstem(any(), any(), any(), any()) }
    }

    @Test
    fun `tom avstemming sender start og slutt`() {
        val oppdragClient = mockk<OppdragClient>(relaxed = true)
        val forespørsel = KonsistensavstemmingRequest("IT28", emptyList(), LocalDateTime.of(2026, 12, 1, 22, 0))
        val startdata = KonsistensavstemmingStartdata(UUID.randomUUID(), forespørsel.avstemmingstidspunkt, emptyMap())
        val konsistensavstemmingService = mockk<KonsistensavstemmingService>()

        kjørTaskkjede(startdata, konsistensavstemmingService, oppdragClient)

        verifyOrder {
            oppdragClient.konsistensavstem(forespørsel, true, false, startdata.transaksjonId)
            oppdragClient.konsistensavstem(forespørsel, false, true, startdata.transaksjonId)
        }
        verify(exactly = 2) { oppdragClient.konsistensavstem(any(), any(), any(), any()) }
    }

    @Test
    fun `sendefeil stopper uten sluttmelding eller automatisk nytt forsøk`() {
        val oppdragClient = mockk<OppdragClient>(relaxed = true)
        every { oppdragClient.konsistensavstem(any(), false, false, any()) } throws IllegalStateException("Ukjent leveringsstatus")
        val batchData = KonsistensavstemmingBatchData(UUID.randomUUID(), avstemmingsdato.atTime(22, 0), behandlingIder = listOf(kildeBehandlingId))
        val taskData = KonsistensavstemmingTaskData(KonsistensavstemmingRequest("IT28", listOf(utbetalingsoppdrag), batchData.avstemmingstidspunkt), batchData)
        val produsent = mockk<TaskProdusent>(relaxed = true)
        val kontekst = TaskKontekst(mockk(), taskData, mockk(), produsent)
        val statusService = mockk<KonsistensavstemmingStatusService>(relaxed = true)
        val konsistensavstemmingTask = KonsistensavstemmingTask(oppdragClient, statusService)

        assertThatThrownBy { konsistensavstemmingTask.utfor(kontekst) }.isInstanceOf(IllegalStateException::class.java)

        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, any()) }
        verify { produsent wasNot Called }
        verify(exactly = 0) { statusService.fullførBatch(any()) }
        assertThat(konsistensavstemmingTask.retry.maxAntallFeil).isEqualTo(1)
    }

    @Test
    fun `feilet startmelding oppretter ingen batchtask`() {
        val oppdragClient = mockk<OppdragClient>()
        every { oppdragClient.konsistensavstem(any(), true, false, any()) } throws IllegalStateException("Ukjent leveringsstatus")
        val produsent = mockk<TaskProdusent>(relaxed = true)
        val statusService = mockk<KonsistensavstemmingStatusService>(relaxed = true)
        val startTask = StartKonsistensavstemmingTask(oppdragClient, statusService)
        val startdata = KonsistensavstemmingStartdata(UUID.randomUUID(), avstemmingsdato.atTime(22, 0), mapOf(1 to listOf(kildeBehandlingId)))

        assertThatThrownBy { startTask.utfor(TaskKontekst(mockk(), startdata, mockk(), produsent)) }.isInstanceOf(IllegalStateException::class.java)

        verify { produsent wasNot Called }
        assertThat(startTask.retry.maxAntallFeil).isEqualTo(1)
        assertThat(AvsluttKonsistensavstemmingTask(oppdragClient, statusService).retry.maxAntallFeil).isEqualTo(1)
        verify(exactly = 0) { statusService.markerStartet(any()) }
    }

    @Test
    fun `batcher uten løpende oppdrag fullføres uten datasending`() {
        val startdata = KonsistensavstemmingStartdata(UUID.randomUUID(), avstemmingsdato.atTime(22, 0), mapOf(1 to listOf(kildeBehandlingId), 2 to listOf(UUID.randomUUID())))
        val batchData = startdata.lagBatch(batchnummer = 1)!!
        val nesteBatch = startdata.lagBatch(batchnummer = 2)!!
        val konsistensavstemmingService = mockk<KonsistensavstemmingService>()
        every { konsistensavstemmingService.lagTaskData(batchData) } returns KonsistensavstemmingTaskData(KonsistensavstemmingRequest("IT28", emptyList(), batchData.avstemmingstidspunkt), batchData)
        every { konsistensavstemmingService.lagTaskData(nesteBatch) } returns KonsistensavstemmingTaskData(KonsistensavstemmingRequest("IT28", emptyList(), batchData.avstemmingstidspunkt), nesteBatch)
        val oppdragClient = mockk<OppdragClient>(relaxed = true)

        kjørTaskkjede(startdata, konsistensavstemmingService, oppdragClient)

        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, false, any()) }
        verify(exactly = 1) { oppdragClient.konsistensavstem(any(), false, true, batchData.transaksjonId) }
    }

    @Test
    fun `åpen utbetalingsandel tas med i avstemmingen`() {
        val avstemmingsoppdrag = lagKonsistensavstemmingsoppdrag(kildeOppdragResultat.copy(andeler = setOf(utbetalingsandel.copy(tom = null))), mapOf(kildeBehandlingId to kildeOppdragResultat), "01010199997", avstemmingsdato)!!

        assertThat(avstemmingsoppdrag.utbetalingsperiode.single().vedtakdatoTom).isNull()
    }

    private fun kjørTaskkjede(
        startdata: KonsistensavstemmingStartdata,
        konsistensavstemmingService: KonsistensavstemmingService,
        oppdragClient: OppdragClient,
    ) {
        val taskkø = ArrayDeque<Pair<TaskType<*>, String>>()
        val statusService = mockk<KonsistensavstemmingStatusService>(relaxed = true)
        val fullførteBatcher = mutableSetOf<Int>()
        every { statusService.fullførBatch(any()) } answers {
            fullførteBatcher.add(firstArg<KonsistensavstemmingBatchData>().batchnummer)
            fullførteBatcher.size == startdata.behandlingIderPerBatch.size
        }
        val produsent = mockk<TaskProdusent>(relaxed = true)
        every { produsent.opprett<Any>(any(), any(), any(), any(), any()) } answers {
            val taskType = secondArg<TaskType<Any>>()
            taskkø.add(taskType to taskType.serialiser(thirdArg()))
            TaskId(1)
        }
        taskkø.add(StartKonsistensavstemmingTask.TYPE to StartKonsistensavstemmingTask.TYPE.serialiser(startdata))
        while (taskkø.isNotEmpty()) {
            val nesteTask = taskkø.removeFirst()
            val taskType = nesteTask.first
            val payload = nesteTask.second
            when (taskType) {
                StartKonsistensavstemmingTask.TYPE -> StartKonsistensavstemmingTask(oppdragClient, statusService).utfor(TaskKontekst(mockk(), StartKonsistensavstemmingTask.TYPE.deserialiser(payload), mockk(), produsent))
                ForberedKonsistensavstemmingBatchTask.TYPE -> ForberedKonsistensavstemmingBatchTask(konsistensavstemmingService, statusService).utfor(TaskKontekst(mockk(), ForberedKonsistensavstemmingBatchTask.TYPE.deserialiser(payload), mockk(), produsent))
                KonsistensavstemmingTask.TYPE -> KonsistensavstemmingTask(oppdragClient, statusService).utfor(TaskKontekst(mockk(), KonsistensavstemmingTask.TYPE.deserialiser(payload), mockk(), produsent))
                AvsluttKonsistensavstemmingTask.TYPE -> AvsluttKonsistensavstemmingTask(oppdragClient, statusService).utfor(TaskKontekst(mockk(), AvsluttKonsistensavstemmingTask.TYPE.deserialiser(payload), mockk(), produsent))
                else -> error("Uventet tasktype")
            }
        }
    }
}
