package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.TaskId
import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.TaskType
import io.mockk.Called
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsperiode
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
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
        val avstemmingstidspunkt = avstemmingsdato.atTime(22, 0)
        val behandlingIder = List(501) { UUID.randomUUID() }
        every { oppdragResultatRepository.harUavklarteOppdragTilAvstemming(avstemmingstidspunkt, OppdragStatus.FERDIG) } returns false
        every { oppdragResultatRepository.finnBehandlingerMedLøpendeOppdragOpprettetFørAvstemming(avstemmingstidspunkt) } returns behandlingIder
        val konsistensavstemmingStatusRepository = mockk<KonsistensavstemmingStatusRepository>(relaxed = true)
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, mockk<FagsakService>(), konsistensavstemmingStatusRepository)
        val produsent = mockk<TaskProdusent>(relaxed = true)
        val transaksjonId = UUID.randomUUID()

        LagKonsistensavstemmingsplanTask(konsistensavstemmingService).utfor(TaskKontekst(mockk(), LagKonsistensavstemmingsplanTaskData(transaksjonId, avstemmingsdato.atTime(22, 0)), mockk(), produsent))

        verify(exactly = 1) {
            konsistensavstemmingStatusRepository.opprett(
                match {
                    it.transaksjonId == transaksjonId &&
                        it.avstemmingstidspunkt == avstemmingstidspunkt &&
                        it.behandlingIderPerBatch[1] == behandlingIder.take(500) &&
                        it.behandlingIderPerBatch[2] == listOf(behandlingIder.last()) &&
                        it.behandlingIderPerBatch.size == 2
                },
            )
            produsent.opprett(any(), StartKonsistensavstemmingTask.TYPE, StartKonsistensavstemmingTaskData(transaksjonId), any(), any())
        }
    }

    @Test
    fun `uavklart oppdrag oppretter ingen starttask eller melding`() {
        val oppdragResultatRepository = mockk<OppdragResultatRepository>()
        every { oppdragResultatRepository.harUavklarteOppdragTilAvstemming(any(), OppdragStatus.FERDIG) } returns true
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, mockk<FagsakService>(), mockk<KonsistensavstemmingStatusRepository>(relaxed = true))
        val produsent = mockk<TaskProdusent>(relaxed = true)

        assertThatThrownBy {
            LagKonsistensavstemmingsplanTask(konsistensavstemmingService).utfor(TaskKontekst(mockk(), LagKonsistensavstemmingsplanTaskData(UUID.randomUUID(), avstemmingsdato.atTime(22, 0)), mockk(), produsent))
        }.isInstanceOf(IllegalStateException::class.java)

        verify { produsent wasNot Called }
        verify(exactly = 0) { oppdragResultatRepository.finnBehandlingerMedLøpendeOppdragOpprettetFørAvstemming(any()) }
    }

    @Test
    fun `bruker avkortet andel og bevarer opprinnelig vedtak og henvisning ved ingen endring`() {
        val sisteOppdragResultat =
            kildeOppdragResultat.copy(
                behandlingId = UUID.randomUUID(),
                status = OppdragStatus.INGEN_ENDRING,
                utbetalingsoppdrag = utbetalingsoppdrag.copy(utbetalingsperiode = emptyList()),
            )

        val avstemmingsoppdrag = lagKonsistensavstemmingsoppdrag(sisteOppdragResultat, mapOf(kildeBehandlingId to kildeOppdragResultat), "02020299998", avstemmingsdato)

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

        val avstemmingsoppdrag = lagKonsistensavstemmingsoppdrag(sisteOppdragResultat, mapOf(kildeBehandlingId to kildeOppdragResultat), "01010199997", avstemmingsdato)

        assertThat(avstemmingsoppdrag.utbetalingsperiode).containsExactly(kildeperiode.copy(vedtakdatoFom = fremtidigAndel.fom, vedtakdatoTom = fremtidigAndel.tom))
    }

    @Test
    fun `fullt opphør avvises hvis oppdraget er valgt til avstemming`() {
        assertThatThrownBy {
            lagKonsistensavstemmingsoppdrag(kildeOppdragResultat.copy(andeler = emptySet()), emptyMap(), "01010199997", avstemmingsdato)
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Planlagt oppdrag mangler andeler til konsistensavstemming for behandling=$kildeBehandlingId")
    }

    @Test
    fun `batchen feiler hvis ett planlagt oppdrag ikke har andeler til avstemming`() {
        val oppdragMedUtløptAndel =
            kildeOppdragResultat.copy(
                behandlingId = UUID.randomUUID(),
                fagsakId = UUID.randomUUID(),
                andeler = setOf(utbetalingsandel.copy(tom = avstemmingsdato.minusDays(1))),
            )
        val behandlingIder = listOf(kildeBehandlingId, oppdragMedUtløptAndel.behandlingId)
        val batch = ForberedKonsistensavstemmingBatchTaskData(UUID.randomUUID(), batchnummer = 1)
        val oppdragResultatRepository = mockk<OppdragResultatRepository>()
        every { oppdragResultatRepository.findAllById(behandlingIder) } returns listOf(kildeOppdragResultat, oppdragMedUtløptAndel)
        every { oppdragResultatRepository.findAllById(setOf(kildeBehandlingId)) } returns listOf(kildeOppdragResultat)
        val konsistensavstemmingStatusRepository = mockk<KonsistensavstemmingStatusRepository>()
        every { konsistensavstemmingStatusRepository.hentAvstemmingstidspunkt(batch.transaksjonId) } returns avstemmingsdato.atStartOfDay()
        every { konsistensavstemmingStatusRepository.hentBehandlingIder(batch) } returns behandlingIder
        val fagsakService = mockk<FagsakService>()
        every { fagsakService.hentAktivIdent(any()) } returns "01010199997"
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, fagsakService, konsistensavstemmingStatusRepository)

        assertThatThrownBy { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Planlagt oppdrag mangler andeler til konsistensavstemming for behandling=${oppdragMedUtløptAndel.behandlingId}")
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
        val behandlingIderPerBatchnummer = mapOf(1 to List(500) { UUID.randomUUID() }, 2 to listOf(UUID.randomUUID()))
        val konsistensavstemmingsplan = Konsistensavstemmingsplan(UUID.randomUUID(), avstemmingsdato.atTime(22, 0), behandlingIderPerBatchnummer)
        val førsteBatch = ForberedKonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1)
        val andreBatch = ForberedKonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 2)
        val førsteForespørsel = KonsistensavstemmingRequest("IT28", List(500) { utbetalingsoppdrag.copy(saksnummer = it.toString()) }, konsistensavstemmingsplan.avstemmingstidspunkt)
        val andreForespørsel = førsteForespørsel.copy(utbetalingsoppdrag = listOf(utbetalingsoppdrag.copy(saksnummer = "500")))
        every { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(førsteBatch) } returns førsteForespørsel
        every { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(andreBatch) } returns andreForespørsel

        val konsistensavstemmingStatusService = mockk<KonsistensavstemmingStatusService>(relaxed = true)
        every { konsistensavstemmingStatusService.hentAvstemmingstidspunkt(konsistensavstemmingsplan.transaksjonId) } returns konsistensavstemmingsplan.avstemmingstidspunkt
        every { konsistensavstemmingStatusService.hentBatchnumre(konsistensavstemmingsplan.transaksjonId) } returns listOf(1, 2)
        every { konsistensavstemmingStatusService.hentOgLåsAvstemmingsstatus(any()) } returnsMany
            listOf(KonsistensavstemmingStatus.OPPRETTET, KonsistensavstemmingStatus.STARTET)
        every { konsistensavstemmingStatusService.hentOgLåsBatchstatusForKlargjøring(any()) } returns KonsistensavstemmingBatchStatus.OPPRETTET
        every { konsistensavstemmingStatusService.hentOgLåsBatchstatusForSending(any()) } returns KonsistensavstemmingBatchStatus.KLARGJORT
        every { konsistensavstemmingStatusService.hentAvstemmingsgrunnlag(førsteBatch) } returns førsteForespørsel
        every { konsistensavstemmingStatusService.hentAvstemmingsgrunnlag(andreBatch) } returns andreForespørsel
        every { konsistensavstemmingStatusService.fullførBatch(førsteBatch) } returns false
        every { konsistensavstemmingStatusService.fullførBatch(andreBatch) } returns true

        val opprettedeBatcher = mutableListOf<ForberedKonsistensavstemmingBatchTaskData>()
        val opprettedeSendinger = mutableListOf<SendKonsistensavstemmingBatchTaskData>()
        val avslutningsdata = slot<KonsistensavstemmingAvsluttData>()
        val produsent = mockk<TaskProdusent>()
        every { produsent.opprett(any(), ForberedKonsistensavstemmingBatchTask.TYPE, capture(opprettedeBatcher), any(), any()) } returns TaskId(1)
        every { produsent.opprett(any(), SendKonsistensavstemmingBatchTask.TYPE, capture(opprettedeSendinger), any(), any()) } returns TaskId(2)
        every { produsent.opprett(any(), AvsluttKonsistensavstemmingTask.TYPE, capture(avslutningsdata), any(), any()) } returns TaskId(3)

        val startTask = StartKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService)
        val forberedBatchTask = ForberedKonsistensavstemmingBatchTask(konsistensavstemmingService, konsistensavstemmingStatusService)
        val sendBatchTask = SendKonsistensavstemmingBatchTask(oppdragClient, konsistensavstemmingStatusService)
        val konsistensavstemmingPlanleggingService = mockk<KonsistensavstemmingPlanleggingService>(relaxed = true)
        val avsluttTask = AvsluttKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService, konsistensavstemmingPlanleggingService)

        startTask.utfor(TaskKontekst(mockk(), StartKonsistensavstemmingTaskData(konsistensavstemmingsplan.transaksjonId), mockk(), produsent))

        assertThat(opprettedeBatcher).containsExactly(førsteBatch, andreBatch)
        verify(exactly = 1) {
            oppdragClient.konsistensavstem(førsteForespørsel.copy(utbetalingsoppdrag = emptyList()), true, false, konsistensavstemmingsplan.transaksjonId)
            konsistensavstemmingStatusService.markerStartet(konsistensavstemmingsplan.transaksjonId)
        }
        assertThat(opprettedeSendinger).isEmpty()
        assertThat(avslutningsdata.isCaptured).isFalse()

        forberedBatchTask.utfor(TaskKontekst(mockk(), opprettedeBatcher[0], mockk(), produsent))

        assertThat(opprettedeSendinger).containsExactly(SendKonsistensavstemmingBatchTaskData(førsteBatch))
        verify(exactly = 1) { konsistensavstemmingStatusService.setKonsistensavstemmingBatchTilKlargjort(førsteBatch, førsteForespørsel) }
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, false, any()) }

        sendBatchTask.utfor(TaskKontekst(mockk(), opprettedeSendinger[0], mockk(), produsent))

        verify(exactly = 1) {
            oppdragClient.konsistensavstem(førsteForespørsel, false, false, konsistensavstemmingsplan.transaksjonId)
            konsistensavstemmingStatusService.fullførBatch(førsteBatch)
        }
        assertThat(avslutningsdata.isCaptured).isFalse()

        forberedBatchTask.utfor(TaskKontekst(mockk(), opprettedeBatcher[1], mockk(), produsent))

        assertThat(opprettedeSendinger).containsExactly(
            SendKonsistensavstemmingBatchTaskData(førsteBatch),
            SendKonsistensavstemmingBatchTaskData(andreBatch),
        )
        verify(exactly = 1) { konsistensavstemmingStatusService.setKonsistensavstemmingBatchTilKlargjort(andreBatch, andreForespørsel) }

        sendBatchTask.utfor(TaskKontekst(mockk(), opprettedeSendinger[1], mockk(), produsent))

        verify(exactly = 1) {
            oppdragClient.konsistensavstem(andreForespørsel, false, false, konsistensavstemmingsplan.transaksjonId)
            konsistensavstemmingStatusService.fullførBatch(andreBatch)
            produsent.opprett(any(), AvsluttKonsistensavstemmingTask.TYPE, any(), any(), any())
        }
        assertThat(avslutningsdata.captured).isEqualTo(KonsistensavstemmingAvsluttData(konsistensavstemmingsplan.transaksjonId))
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, any()) }

        avsluttTask.utfor(TaskKontekst(mockk(), avslutningsdata.captured, mockk(), produsent))

        verify(exactly = 1) {
            konsistensavstemmingStatusService.kontrollerAtAlleBatcherErFullført(konsistensavstemmingsplan.transaksjonId)
            konsistensavstemmingStatusService.markerAvstemmingFullført(konsistensavstemmingsplan.transaksjonId)
            konsistensavstemmingPlanleggingService.opprettNesteKjøring(avstemmingsdato)
        }

        verifyOrder {
            oppdragClient.konsistensavstem(førsteForespørsel.copy(utbetalingsoppdrag = emptyList()), true, false, konsistensavstemmingsplan.transaksjonId)
            oppdragClient.konsistensavstem(førsteForespørsel, false, false, konsistensavstemmingsplan.transaksjonId)
            oppdragClient.konsistensavstem(andreForespørsel, false, false, konsistensavstemmingsplan.transaksjonId)
            oppdragClient.konsistensavstem(førsteForespørsel.copy(utbetalingsoppdrag = emptyList()), false, true, konsistensavstemmingsplan.transaksjonId)
        }
        verify(exactly = 4) { oppdragClient.konsistensavstem(any(), any(), any(), any()) }
    }

    @Test
    fun `tom plan avvises uten lagret status eller starttask`() {
        val oppdragResultatRepository = mockk<OppdragResultatRepository>()
        val avstemmingstidspunkt = avstemmingsdato.atTime(22, 0)
        every { oppdragResultatRepository.harUavklarteOppdragTilAvstemming(avstemmingstidspunkt, OppdragStatus.FERDIG) } returns false
        every { oppdragResultatRepository.finnBehandlingerMedLøpendeOppdragOpprettetFørAvstemming(avstemmingstidspunkt) } returns emptyList()
        val konsistensavstemmingStatusRepository = mockk<KonsistensavstemmingStatusRepository>()
        every { konsistensavstemmingStatusRepository.erAvstemmingOpprettet(any()) } returns false
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, mockk<FagsakService>(), konsistensavstemmingStatusRepository)
        val produsent = mockk<TaskProdusent>()

        assertThatThrownBy {
            LagKonsistensavstemmingsplanTask(konsistensavstemmingService).utfor(TaskKontekst(mockk(), LagKonsistensavstemmingsplanTaskData(UUID.randomUUID(), avstemmingsdato.atTime(22, 0)), mockk(), produsent))
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Konsistensavstemmingsplan kan ikke være tom")

        verify(exactly = 0) { konsistensavstemmingStatusRepository.opprett(any()) }
        verify { produsent wasNot Called }
    }

    @Test
    fun `sendefeil stopper uten sluttmelding eller automatisk nytt forsøk`() {
        val oppdragClient = mockk<OppdragClient>(relaxed = true)
        every { oppdragClient.konsistensavstem(any(), false, false, any()) } throws IllegalStateException("Ukjent leveringsstatus")
        val forberedKonsistensavstemmingBatchTaskData = ForberedKonsistensavstemmingBatchTaskData(UUID.randomUUID(), batchnummer = 1)
        val konsistensavstemmingRequest = KonsistensavstemmingRequest("IT28", listOf(utbetalingsoppdrag), avstemmingsdato.atTime(22, 0))
        val produsent = mockk<TaskProdusent>(relaxed = true)
        val kontekst = TaskKontekst(mockk(), SendKonsistensavstemmingBatchTaskData(forberedKonsistensavstemmingBatchTaskData), mockk(), produsent)
        val konsistensavstemmingStatusService = mockk<KonsistensavstemmingStatusService>(relaxed = true)
        every { konsistensavstemmingStatusService.hentOgLåsBatchstatusForSending(any()) } returns KonsistensavstemmingBatchStatus.KLARGJORT
        every { konsistensavstemmingStatusService.hentAvstemmingsgrunnlag(forberedKonsistensavstemmingBatchTaskData) } returns konsistensavstemmingRequest
        val sendKonsistensavstemmingBatchTask = SendKonsistensavstemmingBatchTask(oppdragClient, konsistensavstemmingStatusService)

        assertThatThrownBy { sendKonsistensavstemmingBatchTask.utfor(kontekst) }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Ukjent leveringsstatus")

        verify(exactly = 1) { oppdragClient.konsistensavstem(konsistensavstemmingRequest, false, false, forberedKonsistensavstemmingBatchTaskData.transaksjonId) }
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, any()) }
        verify { produsent wasNot Called }
        verify(exactly = 0) { konsistensavstemmingStatusService.fullførBatch(any()) }
        assertThat(sendKonsistensavstemmingBatchTask.retry.maxAntallFeil).isEqualTo(1)
    }

    @Test
    fun `feilet startmelding oppretter ingen batchtask`() {
        val oppdragClient = mockk<OppdragClient>()
        every { oppdragClient.konsistensavstem(any(), true, false, any()) } throws IllegalStateException("Ukjent leveringsstatus")
        val produsent = mockk<TaskProdusent>(relaxed = true)
        val konsistensavstemmingStatusService = mockk<KonsistensavstemmingStatusService>(relaxed = true)
        every { konsistensavstemmingStatusService.hentOgLåsAvstemmingsstatus(any()) } returns KonsistensavstemmingStatus.OPPRETTET
        val startTask = StartKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService)
        val startTaskData = StartKonsistensavstemmingTaskData(UUID.randomUUID())
        every { konsistensavstemmingStatusService.hentAvstemmingstidspunkt(startTaskData.transaksjonId) } returns avstemmingsdato.atTime(22, 0)
        every { konsistensavstemmingStatusService.hentBatchnumre(startTaskData.transaksjonId) } returns listOf(1)

        assertThatThrownBy { startTask.utfor(TaskKontekst(mockk(), startTaskData, mockk(), produsent)) }.isInstanceOf(IllegalStateException::class.java)

        verify { produsent wasNot Called }
        assertThat(startTask.retry.maxAntallFeil).isEqualTo(1)
        assertThat(AvsluttKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService, mockk(relaxed = true)).retry.maxAntallFeil).isEqualTo(1)
        verify(exactly = 0) { konsistensavstemmingStatusService.markerStartet(any()) }
    }

    @Test
    fun `batcher uten data stopper uten datasending eller sluttmelding`() {
        val konsistensavstemmingsplan = Konsistensavstemmingsplan(UUID.randomUUID(), avstemmingsdato.atTime(22, 0), mapOf(1 to listOf(kildeBehandlingId), 2 to listOf(UUID.randomUUID())))
        val førsteBatch = ForberedKonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 1)
        val nesteBatch = ForberedKonsistensavstemmingBatchTaskData(konsistensavstemmingsplan.transaksjonId, batchnummer = 2)
        val konsistensavstemmingService = mockk<KonsistensavstemmingService>()
        val tomForespørsel = KonsistensavstemmingRequest("IT28", emptyList(), konsistensavstemmingsplan.avstemmingstidspunkt)
        every { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(førsteBatch) } returns tomForespørsel
        every { konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(nesteBatch) } returns tomForespørsel
        val oppdragClient = mockk<OppdragClient>(relaxed = true)

        assertThatThrownBy {
            kjørTaskkjede(konsistensavstemmingsplan, konsistensavstemmingService, oppdragClient)
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessage("Konsistensavstemmingsbatch kan ikke være uten data")

        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, false, any()) }
        verify(exactly = 0) { oppdragClient.konsistensavstem(any(), false, true, førsteBatch.transaksjonId) }
    }

    @Test
    fun `åpen utbetalingsandel tas med i avstemmingen`() {
        val avstemmingsoppdrag = lagKonsistensavstemmingsoppdrag(kildeOppdragResultat.copy(andeler = setOf(utbetalingsandel.copy(tom = null))), mapOf(kildeBehandlingId to kildeOppdragResultat), "01010199997", avstemmingsdato)

        assertThat(avstemmingsoppdrag.utbetalingsperiode.single().vedtakdatoTom).isNull()
    }

    @Test
    fun `tasker følger rekkefølgen i konsistensavstemmingsflyten`() {
        assertThat(konsistensavstemmingsflyt().map { it.navn }).containsExactly(
            LagKonsistensavstemmingsplanTask.TYPE.navn,
            StartKonsistensavstemmingTask.TYPE.navn,
            ForberedKonsistensavstemmingBatchTask.TYPE.navn,
            SendKonsistensavstemmingBatchTask.TYPE.navn,
            AvsluttKonsistensavstemmingTask.TYPE.navn,
        )
        assertThat(LagKonsistensavstemmingsplanTask.TYPE.nesteKonsistensavstemmingTask<Any>()).isSameAs(StartKonsistensavstemmingTask.TYPE)
        assertThat(SendKonsistensavstemmingBatchTask.TYPE.nesteKonsistensavstemmingTask<Any>()).isSameAs(AvsluttKonsistensavstemmingTask.TYPE)
        assertThatThrownBy { AvsluttKonsistensavstemmingTask.TYPE.nesteKonsistensavstemmingTask<Any>() }.isInstanceOf(NoSuchElementException::class.java)
    }

    private fun kjørTaskkjede(
        konsistensavstemmingsplan: Konsistensavstemmingsplan,
        konsistensavstemmingService: KonsistensavstemmingService,
        oppdragClient: OppdragClient,
    ) {
        val taskkø = ArrayDeque<Pair<TaskType<*>, String>>()
        val konsistensavstemmingStatusService = mockk<KonsistensavstemmingStatusService>(relaxed = true)
        every { konsistensavstemmingStatusService.hentAvstemmingstidspunkt(konsistensavstemmingsplan.transaksjonId) } returns konsistensavstemmingsplan.avstemmingstidspunkt
        every { konsistensavstemmingStatusService.hentBatchnumre(konsistensavstemmingsplan.transaksjonId) } returns konsistensavstemmingsplan.behandlingIderPerBatch.keys.toList()
        every { konsistensavstemmingStatusService.hentOgLåsAvstemmingsstatus(any()) } returns KonsistensavstemmingStatus.OPPRETTET
        every { konsistensavstemmingStatusService.hentOgLåsBatchstatusForKlargjøring(any()) } returns KonsistensavstemmingBatchStatus.OPPRETTET
        every { konsistensavstemmingStatusService.hentOgLåsBatchstatusForSending(any()) } returns KonsistensavstemmingBatchStatus.KLARGJORT
        val fullførteBatcher = mutableSetOf<Int>()
        every { konsistensavstemmingStatusService.fullførBatch(any()) } answers {
            fullførteBatcher.add(firstArg<ForberedKonsistensavstemmingBatchTaskData>().batchnummer)
            fullførteBatcher.size == konsistensavstemmingsplan.behandlingIderPerBatch.size
        }
        val produsent = mockk<TaskProdusent>(relaxed = true)
        every { produsent.opprett<Any>(any(), any(), any(), any(), any()) } answers {
            val taskType = secondArg<TaskType<Any>>()
            taskkø.add(taskType to taskType.serialiser(thirdArg()))
            TaskId(1)
        }
        taskkø.add(StartKonsistensavstemmingTask.TYPE to StartKonsistensavstemmingTask.TYPE.serialiser(StartKonsistensavstemmingTaskData(konsistensavstemmingsplan.transaksjonId)))
        while (taskkø.isNotEmpty()) {
            val nesteTask = taskkø.removeFirst()
            val taskType = nesteTask.first
            val payload = nesteTask.second
            when (taskType) {
                StartKonsistensavstemmingTask.TYPE -> StartKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService).utfor(TaskKontekst(mockk(), StartKonsistensavstemmingTask.TYPE.deserialiser(payload), mockk(), produsent))
                ForberedKonsistensavstemmingBatchTask.TYPE -> ForberedKonsistensavstemmingBatchTask(konsistensavstemmingService, konsistensavstemmingStatusService).utfor(TaskKontekst(mockk(), ForberedKonsistensavstemmingBatchTask.TYPE.deserialiser(payload), mockk(), produsent))
                SendKonsistensavstemmingBatchTask.TYPE -> SendKonsistensavstemmingBatchTask(oppdragClient, konsistensavstemmingStatusService).utfor(TaskKontekst(mockk(), SendKonsistensavstemmingBatchTask.TYPE.deserialiser(payload), mockk(), produsent))
                AvsluttKonsistensavstemmingTask.TYPE -> AvsluttKonsistensavstemmingTask(oppdragClient, konsistensavstemmingStatusService, mockk(relaxed = true)).utfor(TaskKontekst(mockk(), AvsluttKonsistensavstemmingTask.TYPE.deserialiser(payload), mockk(), produsent))
                else -> error("Uventet tasktype")
            }
        }
    }
}
