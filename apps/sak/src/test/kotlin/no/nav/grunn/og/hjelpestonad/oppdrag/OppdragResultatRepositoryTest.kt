package no.nav.grunn.og.hjelpestonad.oppdrag

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskProdusent
import efterlatte.prosessering.TaskRepository
import efterlatte.prosessering.spring.TaskService
import io.mockk.mockk
import io.mockk.verify
import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingRepository
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.FagsakPerson
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Personident
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.KonsistensavstemmingBatchData
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.KonsistensavstemmingService
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.KonsistensavstemmingStatus
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.KonsistensavstemmingStatusRepository
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.LagKonsistensavstemmingsplanTask
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.LagKonsistensavstemmingsplanTaskData
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.SendKonsistensavstemmingBatchTask
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.StartKonsistensavstemmingTask
import no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming.StartKonsistensavstemmingTaskData
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.AndelTilkjentYtelse
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelse
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelseRepository
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.data.repository.findByIdOrNull
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.util.UUID

internal class OppdragResultatRepositoryTest : SpringContextTest() {
    @Autowired
    private lateinit var oppdragResultatRepository: OppdragResultatRepository

    @Autowired
    private lateinit var behandlingRepository: BehandlingRepository

    @Autowired
    private lateinit var fagsakRepository: FagsakRepository

    @Autowired
    private lateinit var fagsakPersonRepository: FagsakPersonRepository

    @Autowired
    private lateinit var utbetalingsoppdragService: UtbetalingsoppdragService

    @Autowired
    private lateinit var tilkjentYtelseRepository: TilkjentYtelseRepository

    @Autowired
    private lateinit var fagsakService: FagsakService

    @Autowired
    private lateinit var jdbcTemplate: JdbcTemplate

    @Autowired
    private lateinit var taskService: TaskService

    @Autowired
    private lateinit var taskRepository: TaskRepository

    @Autowired
    private lateinit var konsistensavstemmingStatusRepository: KonsistensavstemmingStatusRepository

    private fun hentNåværendeDatabasetidspunkt(): LocalDateTime = jdbcTemplate.queryForObject("SELECT LOCALTIMESTAMP", LocalDateTime::class.java)!!

    @Test
    fun `omkjøring av opprettet plan beholder status og oppretter ikke en ny starttask`() {
        val fagsak = opprettFagsak()
        val behandling = opprettBehandling(fagsak)
        lagreTilkjentYtelse(behandling, andelTilkjentYtelse(behandling, 1000, "2025-01-01", "2025-06-30"))
        iverksettOgKvitter(behandling)
        val avstemmingstidspunkt = LocalDateTime.of(2025, 3, 1, 22, 0)
        jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", avstemmingstidspunkt, behandling.id)
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, fagsakService, konsistensavstemmingStatusRepository)
        val lagKonsistensavstemmingsplanTask = LagKonsistensavstemmingsplanTask(konsistensavstemmingService, taskService)
        val lagKonsistensavstemmingsplanTaskData = LagKonsistensavstemmingsplanTaskData(UUID.randomUUID(), avstemmingstidspunkt)
        val taskProdusent = mockk<TaskProdusent>(relaxed = true)

        taskRepository.iEgenTransaksjon { transaksjon ->
            lagKonsistensavstemmingsplanTask.utfor(TaskKontekst(mockk(), lagKonsistensavstemmingsplanTaskData, transaksjon, taskProdusent))
        }
        taskRepository.iEgenTransaksjon {
            konsistensavstemmingStatusRepository.oppdaterAvstemming(lagKonsistensavstemmingsplanTaskData.transaksjonId, KonsistensavstemmingStatus.STARTET)
        }
        taskRepository.iEgenTransaksjon { transaksjon ->
            lagKonsistensavstemmingsplanTask.utfor(TaskKontekst(mockk(), lagKonsistensavstemmingsplanTaskData, transaksjon, taskProdusent))
            assertThat(konsistensavstemmingStatusRepository.hentOgLåsAvstemming(lagKonsistensavstemmingsplanTaskData.transaksjonId)).isEqualTo(KonsistensavstemmingStatus.STARTET)
        }

        verify(exactly = 1) { taskProdusent.opprett(any(), StartKonsistensavstemmingTask.TYPE, any(), any(), any()) }
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM konsistensavstemming_batch WHERE transaksjon_id = ?", Int::class.java, lagKonsistensavstemmingsplanTaskData.transaksjonId)).isEqualTo(1)
    }

    @Test
    fun `avstemmingsgrunnlaget bruker siste andeler med opprinnelig kilde og avkortet periode`() {
        val fagsak = opprettFagsak()
        val førstegangsbehandling = opprettBehandling(fagsak)
        lagreTilkjentYtelse(førstegangsbehandling, andelTilkjentYtelse(førstegangsbehandling, 1000, "2025-01-01", "2025-06-30"))
        iverksettOgKvitter(førstegangsbehandling)
        val revurdering = opprettBehandling(fagsak)
        lagreTilkjentYtelse(revurdering, andelTilkjentYtelse(revurdering, 1000, "2025-01-01", "2025-03-31"))
        iverksettOgKvitter(revurdering)
        val uendretBehandling = opprettBehandling(fagsak)
        lagreTilkjentYtelse(uendretBehandling, andelTilkjentYtelse(uendretBehandling, 1000, "2025-01-01", "2025-03-31"))
        utbetalingsoppdragService.lagOgLagreUtbetalingsoppdrag(uendretBehandling.id, "Z999999")
        listOf(førstegangsbehandling, revurdering, uendretBehandling).forEachIndexed { indeks, behandling ->
            jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", LocalDateTime.of(2025, 2, 1, 0, indeks), behandling.id)
        }
        val konsistensavstemmingService =
            KonsistensavstemmingService(
                oppdragResultatRepository,
                fagsakService,
                konsistensavstemmingStatusRepository,
            )

        val transaksjonId = UUID.randomUUID()
        konsistensavstemmingService.opprettAvstemmingsplan(transaksjonId, LocalDateTime.of(2025, 3, 1, 22, 0))
        val startTaskId = taskService.opprettIEgenTransaksjon(StartKonsistensavstemmingTask.TYPE, StartKonsistensavstemmingTaskData(transaksjonId), Instant.now().plusSeconds(3600)).verdi
        val batch = KonsistensavstemmingBatchData(transaksjonId, batchnummer = 1)
        val konsistensavstemmingSendingData = konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch)

        val avstemmingsperiode =
            konsistensavstemmingSendingData.konsistensavstemmingRequest.utbetalingsoppdrag
                .single()
                .utbetalingsperiode
                .single()
        assertThat(avstemmingsperiode.behandlingId).isEqualTo(revurdering.eksternId)
        assertThat(avstemmingsperiode.vedtakdatoTom).isEqualTo(LocalDate.parse("2025-03-31"))
        assertThat(avstemmingsperiode.opphør).isNull()
        assertThat(konsistensavstemmingSendingData.konsistensavstemmingRequest.avstemmingstidspunkt).isEqualTo(LocalDate.parse("2025-03-01").atTime(22, 0))
        assertThat(SendKonsistensavstemmingBatchTask.TYPE.deserialiser(SendKonsistensavstemmingBatchTask.TYPE.serialiser(konsistensavstemmingSendingData))).isEqualTo(konsistensavstemmingSendingData)

        val nyttOpphør = opprettBehandling(fagsak)
        lagreTilkjentYtelse(nyttOpphør)
        iverksettOgKvitter(nyttOpphør)
        val nyFagsak = opprettFagsak("02020299998")
        val nyBehandling = opprettBehandling(nyFagsak)
        oppdragResultatRepository.insert(oppdragResultat(nyBehandling, oppdrag(nyBehandling), setOf(andel(nyBehandling))))

        assertThat(taskRepository.finn(startTaskId)!!.payload).isEqualTo("""{"transaksjonId":"$transaksjonId"}""")
        assertThat(konsistensavstemmingStatusRepository.hentBatchnumre(transaksjonId)).containsExactly(1)
        assertThat(konsistensavstemmingStatusRepository.hentBehandlingIder(batch)).containsExactly(uendretBehandling.id)
        assertThat(konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch)).isEqualTo(konsistensavstemmingSendingData)
    }

    @Test
    fun `forsinket avstemming bruker avtalt tidspunkt og ignorerer senere opphør og uavklarte oppdrag`() {
        val avstemmingstidspunkt = LocalDateTime.of(2025, 3, 1, 22, 0)
        val fagsak = opprettFagsak()
        val innvilgetBehandling = opprettBehandling(fagsak)
        lagreTilkjentYtelse(innvilgetBehandling, andelTilkjentYtelse(innvilgetBehandling, 1000, "2025-01-01", "2025-06-30"))
        iverksettOgKvitter(innvilgetBehandling)
        jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", avstemmingstidspunkt, innvilgetBehandling.id)

        val opphørtBehandling = opprettBehandling(fagsak)
        lagreTilkjentYtelse(opphørtBehandling)
        iverksettOgKvitter(opphørtBehandling)
        jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", avstemmingstidspunkt.plusDays(1), opphørtBehandling.id)

        val senereFagsak = opprettFagsak("02020299998")
        val senereBehandling = opprettBehandling(senereFagsak)
        oppdragResultatRepository.insert(oppdragResultat(senereBehandling, oppdrag(senereBehandling), setOf(andel(senereBehandling))))
        jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", avstemmingstidspunkt.plusDays(1), senereBehandling.id)
        val konsistensavstemmingService =
            KonsistensavstemmingService(
                oppdragResultatRepository,
                fagsakService,
                konsistensavstemmingStatusRepository,
            )

        val transaksjonId = UUID.randomUUID()
        konsistensavstemmingService.opprettAvstemmingsplan(transaksjonId, avstemmingstidspunkt)
        val batch = KonsistensavstemmingBatchData(transaksjonId, batchnummer = 1)
        val konsistensavstemmingSendingData = konsistensavstemmingService.lagAvstemmingsgrunnlagForBatch(batch)

        assertThat(konsistensavstemmingStatusRepository.hentBehandlingIder(batch)).containsExactly(innvilgetBehandling.id)
        assertThat(konsistensavstemmingSendingData.konsistensavstemmingRequest.avstemmingstidspunkt).isEqualTo(avstemmingstidspunkt)
        assertThat(
            konsistensavstemmingSendingData.konsistensavstemmingRequest.utbetalingsoppdrag
                .single()
                .utbetalingsperiode
                .single()
                .vedtakdatoTom,
        ).isEqualTo(LocalDate.of(2025, 6, 30))
    }

    @Test
    fun `uavklart siste oppdrag stopper klargjøringen av avstemmingen`() {
        val fagsak = opprettFagsak()
        val behandling = opprettBehandling(fagsak)
        oppdragResultatRepository.insert(oppdragResultat(behandling, oppdrag(behandling), setOf(andel(behandling))))
        val konsistensavstemmingService = KonsistensavstemmingService(oppdragResultatRepository, fagsakService, konsistensavstemmingStatusRepository)

        assertThatThrownBy {
            konsistensavstemmingService.opprettAvstemmingsplan(
                transaksjonId = UUID.randomUUID(),
                avstemmingstidspunkt = hentNåværendeDatabasetidspunkt(),
            )
        }.isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("siste oppdrag på alle fagsaker er avklart")
    }

    @Test
    fun `avstemming utelater fullt opphør uten å velge eldre oppdrag og oppdager uavklart opphør`() {
        val fagsak = opprettFagsak()
        val førsteBehandling = opprettBehandling(fagsak)
        val sisteBehandling = opprettBehandling(fagsak)
        oppdragResultatRepository.insert(oppdragResultat(førsteBehandling, oppdrag(førsteBehandling), setOf(andel(førsteBehandling))).copy(status = OppdragStatus.KVITTERT_OK))
        oppdragResultatRepository.insert(oppdragResultat(sisteBehandling, oppdrag(sisteBehandling), emptySet()))
        jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", LocalDateTime.of(2025, 1, 1, 0, 0), førsteBehandling.id)
        val annenFagsak = opprettFagsak("02020299998")
        val annenBehandling = opprettBehandling(annenFagsak)
        val annetOppdragResultat = oppdragResultatRepository.insert(oppdragResultat(annenBehandling, oppdrag(annenBehandling), setOf(andel(annenBehandling))))

        val oppdragOpprettetTilOgMed = hentNåværendeDatabasetidspunkt()
        assertThat(oppdragResultatRepository.finnSisteOppdragTilAvstemming(oppdragOpprettetTilOgMed, LocalDate.of(2025, 3, 1)).map { it.behandlingId })
            .containsExactly(annetOppdragResultat.behandlingId)
        oppdragResultatRepository.oppdaterStatus(annenBehandling.id, OppdragStatus.KVITTERT_OK, kvitteringsmelding = null)
        assertThat(oppdragResultatRepository.harUavklarteOppdragTilAvstemming(oppdragOpprettetTilOgMed, OppdragStatus.FERDIG)).isTrue()
    }

    @Test
    fun `avstemming velger åpne og fremtidige andeler og andeler som utløper på avstemmingsdatoen`() {
        val avstemmingsdato = LocalDate.of(2026, 12, 1)
        val andelerPerFagsak =
            listOf(
                avstemmingsdato.minusDays(1) to 1000,
                avstemmingsdato to 1000,
                avstemmingsdato.plusMonths(2) to 1000,
                null to 1000,
                null to 0,
            )
        val behandlinger =
            andelerPerFagsak.mapIndexed { indeks, andelData ->
                val fagsak = opprettFagsak("0101019999$indeks")
                val behandling = opprettBehandling(fagsak)
                val utbetalingsandel =
                    andel(behandling).copy(
                        fom = if (indeks == 2) avstemmingsdato.plusMonths(1) else avstemmingsdato.minusMonths(1),
                        tom = andelData.first,
                        beløp = andelData.second,
                    )
                oppdragResultatRepository.insert(oppdragResultat(behandling, oppdrag(behandling), setOf(utbetalingsandel)).copy(status = OppdragStatus.KVITTERT_OK))
                behandling
            }

        val oppdragReferanser =
            oppdragResultatRepository.finnSisteOppdragTilAvstemming(
                oppdragOpprettetTilOgMed = hentNåværendeDatabasetidspunkt(),
                avstemmingsdato = avstemmingsdato,
            )

        assertThat(oppdragReferanser.map { it.behandlingId }).containsExactlyInAnyOrder(
            behandlinger[1].id,
            behandlinger[2].id,
            behandlinger[3].id,
        )
    }

    @Test
    fun `avstemming henter hele utvalget med siste oppdrag før fast tidspunkt`() {
        val avstemmingstidspunkt = LocalDateTime.of(2026, 12, 1, 22, 0)
        val forventedeOppdrag =
            List(3) { indeks ->
                val fagsak = opprettFagsak("0101019999$indeks")
                val behandling = opprettBehandling(fagsak)
                oppdragResultatRepository.insert(oppdragResultat(behandling, oppdrag(behandling), setOf(andel(behandling).copy(tom = avstemmingstidspunkt.toLocalDate()))).copy(status = OppdragStatus.KVITTERT_OK))
                jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", avstemmingstidspunkt.minusDays(1), behandling.id)
                AvstemmingsoppdragReferanse(fagsak.id, behandling.id)
            }
        val nyBehandling = opprettBehandling(fagsakRepository.findByIdOrNull(forventedeOppdrag.first().fagsakId)!!)
        oppdragResultatRepository.insert(oppdragResultat(nyBehandling, oppdrag(nyBehandling), emptySet()))
        jdbcTemplate.update("UPDATE oppdrag_resultat SET opprettet_tid = ? WHERE behandling_id = ?", avstemmingstidspunkt.plusSeconds(1), nyBehandling.id)

        val oppdragReferanser = oppdragResultatRepository.finnSisteOppdragTilAvstemming(avstemmingstidspunkt, avstemmingstidspunkt.toLocalDate())

        assertThat(oppdragReferanser).containsExactlyInAnyOrderElementsOf(forventedeOppdrag)
        assertThat(oppdragResultatRepository.harUavklarteOppdragTilAvstemming(avstemmingstidspunkt, OppdragStatus.FERDIG)).isFalse()
        assertThat(oppdragResultatRepository.harUavklarteOppdragTilAvstemming(avstemmingstidspunkt.plusSeconds(2), OppdragStatus.FERDIG)).isTrue()
    }

    @Test
    fun `lagrer og leser oppdraget som JSONB uten tap`() {
        val fagsak = opprettFagsak()
        val behandling = opprettBehandling(fagsak)
        val utbetalingsoppdrag = oppdrag(behandling)
        val resultat = oppdragResultatRepository.insert(oppdragResultat(behandling, utbetalingsoppdrag, setOf(andel(behandling))))

        val lest = oppdragResultatRepository.findByIdOrNull(behandling.id)!!
        assertThat(lest.utbetalingsoppdrag).isEqualTo(utbetalingsoppdrag)
        assertThat(lest.status).isEqualTo(OppdragStatus.OPPRETTET)
        assertThat(lest.andeler).containsExactlyElementsOf(resultat.andeler)
        assertThat(oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, unntattBehandlingId = UUID.randomUUID())).containsExactly(lest.andeler.single())
    }

    @Test
    fun `lagrer og leser åpne perioder i JSONB og kjedegrunnlag`() {
        val fagsak = opprettFagsak()
        val behandling = opprettBehandling(fagsak)
        val utbetalingsoppdrag =
            oppdrag(behandling).let { utbetalingsoppdrag ->
                utbetalingsoppdrag.copy(utbetalingsperiode = utbetalingsoppdrag.utbetalingsperiode.map { it.copy(vedtakdatoTom = null) })
            }
        val utbetalingsandel = andel(behandling).copy(tom = null)
        oppdragResultatRepository.insert(oppdragResultat(behandling, utbetalingsoppdrag, setOf(utbetalingsandel)))

        val lagretOppdrag = oppdragResultatRepository.findByIdOrNull(behandling.id)!!
        assertThat(lagretOppdrag.utbetalingsoppdrag).isEqualTo(utbetalingsoppdrag)
        assertThat(lagretOppdrag.andeler.single()).isEqualTo(utbetalingsandel)
        assertThat(oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, UUID.randomUUID()).single().tom).isNull()
        assertThat(oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, UUID.randomUUID()).single().tom).isNull()
    }

    @Test
    fun `forrige andeler er andelene til siste behandling med oppdrag, også når den opphørte alt`() {
        val fagsak = opprettFagsak()
        val første = opprettBehandling(fagsak)
        val andre = opprettBehandling(fagsak)
        val tredje = opprettBehandling(fagsak)
        oppdragResultatRepository.insert(oppdragResultat(første, oppdrag(første), setOf(andel(første))))
        oppdragResultatRepository.insert(oppdragResultat(andre, oppdrag(andre), emptySet()))

        assertThat(oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, unntattBehandlingId = tredje.id)).isEmpty()
        assertThat(oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, unntattBehandlingId = andre.id).map { it.periodeId }).containsExactly(0L)
    }

    @Test
    fun `siste andel per kjede er den første lagrede med høyeste periodeId`() {
        val fagsak = opprettFagsak()
        val første = opprettBehandling(fagsak)
        val andre = opprettBehandling(fagsak)
        oppdragResultatRepository.insert(oppdragResultat(første, oppdrag(første), setOf(andel(første))))
        oppdragResultatRepository.insert(oppdragResultat(andre, oppdrag(andre), setOf(andel(andre).copy(tom = LocalDate.parse("2025-03-31")))))

        val siste = oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, unntattBehandlingId = UUID.randomUUID()).single()

        assertThat(siste.tom).isEqualTo(LocalDate.parse("2025-06-30"))
    }

    @Test
    fun `siste andel per kjede finner forrige når siste behandling opphørte alle andelene`() {
        val fagsak = opprettFagsak()
        val første = opprettBehandling(fagsak)
        val andre = opprettBehandling(fagsak)
        oppdragResultatRepository.insert(oppdragResultat(første, oppdrag(første), setOf(andel(første))))
        oppdragResultatRepository.insert(oppdragResultat(andre, oppdrag(andre), emptySet()))

        assertThat(oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, UUID.randomUUID()).single().tom)
            .isEqualTo(LocalDate.parse("2025-06-30"))
    }

    @Test
    fun `siste andel per kjede velger høyeste periodeId`() {
        val fagsak = opprettFagsak()
        val behandling = opprettBehandling(fagsak)
        val andelTre = andel(behandling).copy(periodeId = 3)
        val andelFem = andel(behandling).copy(periodeId = 5)
        val andelFire = andel(behandling).copy(periodeId = 4)
        oppdragResultatRepository.insert(oppdragResultat(behandling, oppdrag(behandling), setOf(andelTre, andelFem, andelFire)))

        assertThat(oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, UUID.randomUUID()).single().periodeId).isEqualTo(5L)
    }

    @Test
    fun `siste andel per kjede holder unntatt behandling utenfor`() {
        val fagsak = opprettFagsak()
        val første = opprettBehandling(fagsak)
        val andre = opprettBehandling(fagsak)
        oppdragResultatRepository.insert(oppdragResultat(første, oppdrag(første), setOf(andel(første).copy(periodeId = 1))))
        oppdragResultatRepository.insert(oppdragResultat(andre, oppdrag(andre), setOf(andel(andre).copy(periodeId = 2))))

        assertThat(oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, andre.id).single().periodeId).isEqualTo(1L)
    }

    @Test
    fun `status på siste oppdrag er null når fagsaken ikke har oppdrag`() {
        val fagsak = opprettFagsak()

        assertThat(oppdragResultatRepository.finnStatusPåSisteOppdrag(fagsak.id, UUID.randomUUID())).isNull()
    }

    @Test
    fun `status på siste oppdrag følger sist lagrede oppdrag og unntar behandling`() {
        val fagsak = opprettFagsak()
        val første = opprettBehandling(fagsak)
        val andre = opprettBehandling(fagsak)
        oppdragResultatRepository.insert(oppdragResultat(første, oppdrag(første), emptySet()).copy(status = OppdragStatus.KVITTERT_OK))
        oppdragResultatRepository.insert(oppdragResultat(andre, oppdrag(andre), emptySet()).copy(status = OppdragStatus.LAGT_PÅ_KØ))

        assertThat(oppdragResultatRepository.finnStatusPåSisteOppdrag(fagsak.id, UUID.randomUUID())).isEqualTo(OppdragStatus.LAGT_PÅ_KØ)
        assertThat(oppdragResultatRepository.finnStatusPåSisteOppdrag(fagsak.id, andre.id)).isEqualTo(OppdragStatus.KVITTERT_OK)
    }

    @Test
    fun `oppdaterer status og kvitteringsmelding uten å endre andelene`() {
        val fagsak = opprettFagsak()
        val behandling = opprettBehandling(fagsak)
        val lagret = oppdragResultatRepository.insert(oppdragResultat(behandling, oppdrag(behandling), setOf(andel(behandling))))

        oppdragResultatRepository.oppdaterStatus(behandling.id, OppdragStatus.KVITTERT_OK, "Mottatt")

        val oppdatert = oppdragResultatRepository.findByIdOrNull(behandling.id)!!
        assertThat(oppdatert.status).isEqualTo(OppdragStatus.KVITTERT_OK)
        assertThat(oppdatert.kvitteringsmelding).isEqualTo("Mottatt")
        assertThat(oppdatert.andeler).containsExactlyElementsOf(lagret.andeler)
    }

    @Test
    fun `iverksetting kjeder revurderingen mot førstegangsbehandlingen og lager ikke nytt oppdrag ved nytt forsøk`() {
        val fagsak = opprettFagsak()
        val førstegang = opprettBehandling(fagsak)
        lagreTilkjentYtelse(førstegang, andelTilkjentYtelse(førstegang, 1000, "2025-01-01", "2025-06-30"))
        val førsteOppdrag = iverksettOgKvitter(førstegang)

        val revurdering = opprettBehandling(fagsak)
        lagreTilkjentYtelse(revurdering, andelTilkjentYtelse(revurdering, 1000, "2025-01-01", "2025-03-31"))
        val revurderingOppdrag = utbetalingsoppdragService.lagOgLagreUtbetalingsoppdrag(revurdering.id, "Z999999")!!.oppdragResultat
        val nyttForsøk = utbetalingsoppdragService.lagOgLagreUtbetalingsoppdrag(revurdering.id, "Z999999")!!

        assertThat(førsteOppdrag.utbetalingsoppdrag.utbetalingsperiode.map { it.periodeId }).containsExactly(0L)
        val opphør = revurderingOppdrag.utbetalingsoppdrag.utbetalingsperiode.single()
        assertThat(opphør.periodeId).isEqualTo(0L)
        assertThat(opphør.opphør?.opphørDatoFom).isEqualTo(LocalDate.parse("2025-04-01"))
        assertThat(nyttForsøk.oppdragResultat.utbetalingsoppdrag).isEqualTo(revurderingOppdrag.utbetalingsoppdrag)
        assertThat(oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, unntattBehandlingId = UUID.randomUUID()).map { it.tom })
            .containsExactly(LocalDate.parse("2025-03-31"))
    }

    @Test
    fun `kjede over tre behandlinger - endring, fullt opphør og ny andel`() {
        val fagsak = opprettFagsak()
        val førstegang = opprettBehandling(fagsak)
        lagreTilkjentYtelse(
            førstegang,
            andelTilkjentYtelse(førstegang, 1000, "2025-01-01", "2025-03-31"),
            andelTilkjentYtelse(førstegang, 2000, "2025-04-01", "2025-06-30"),
        )
        iverksettOgKvitter(førstegang)

        val opphør = opprettBehandling(fagsak)
        lagreTilkjentYtelse(opphør)
        val opphørsperiode = iverksettOgKvitter(opphør).utbetalingsoppdrag.utbetalingsperiode.single()

        val gjenopptak = opprettBehandling(fagsak)
        lagreTilkjentYtelse(gjenopptak, andelTilkjentYtelse(gjenopptak, 1500, "2025-07-01", "2025-12-31"))
        val nyPeriode = iverksettOgKvitter(gjenopptak).utbetalingsoppdrag.utbetalingsperiode.single()

        assertThat(opphørsperiode.periodeId).isEqualTo(1L)
        assertThat(opphørsperiode.opphør?.opphørDatoFom).isEqualTo(LocalDate.parse("2025-01-01"))
        assertThat(nyPeriode.opphør).isNull()
        assertThat(nyPeriode.periodeId).isEqualTo(2L)
        assertThat(nyPeriode.forrigePeriodeId).isEqualTo(1L)
        assertThat(oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, unntattBehandlingId = UUID.randomUUID()).map { it.periodeId })
            .containsExactly(2L)
    }

    @Test
    fun `nytt oppdrag stopper når forrige oppdrag på fagsaken ikke er kvittert OK`() {
        listOf(OppdragStatus.OPPRETTET, OppdragStatus.LAGT_PÅ_KØ, "KVITTERT_FUNKSJONELL_FEIL").forEachIndexed { indeks, status ->
            val fagsak = opprettFagsak(personident = "0101019999$indeks")
            val førstegang = opprettBehandling(fagsak)
            lagreTilkjentYtelse(førstegang, andelTilkjentYtelse(førstegang, 1000, "2025-01-01", "2025-06-30"))
            utbetalingsoppdragService.lagOgLagreUtbetalingsoppdrag(førstegang.id, "Z999999")
            oppdragResultatRepository.oppdaterStatus(førstegang.id, status, kvitteringsmelding = null)

            val revurdering = opprettBehandling(fagsak)
            lagreTilkjentYtelse(revurdering, andelTilkjentYtelse(revurdering, 1000, "2025-01-01", "2025-03-31"))

            assertThatThrownBy { utbetalingsoppdragService.lagOgLagreUtbetalingsoppdrag(revurdering.id, "Z999999") }
                .isInstanceOfSatisfying(Feil::class.java) { assertThat(it.httpStatus).isEqualTo(HttpStatus.CONFLICT) }
            assertThat(oppdragResultatRepository.findByIdOrNull(revurdering.id)).isNull()
        }
    }

    private fun iverksettOgKvitter(behandling: Behandling): OppdragResultat {
        val oppdrag = utbetalingsoppdragService.lagOgLagreUtbetalingsoppdrag(behandling.id, "Z999999")!!.oppdragResultat
        oppdragResultatRepository.oppdaterStatus(behandling.id, OppdragStatus.KVITTERT_OK, kvitteringsmelding = null)
        return oppdrag
    }

    private fun lagreTilkjentYtelse(
        behandling: Behandling,
        vararg andeler: AndelTilkjentYtelse,
    ) {
        tilkjentYtelseRepository.insert(
            TilkjentYtelse(
                behandlingId = behandling.id,
                startmåned = YearMonth.from(andeler.minOfOrNull { it.fom } ?: LocalDate.parse("2025-01-01")),
                andelerTilkjentYtelse = andeler.toSet(),
            ),
        )
    }

    private fun andelTilkjentYtelse(
        behandling: Behandling,
        beløp: Int,
        fom: String,
        tom: String,
    ) = AndelTilkjentYtelse(beløp = beløp.toBigDecimal(), fom = LocalDate.parse(fom), tom = LocalDate.parse(tom), kildeBehandlingId = behandling.id)

    private fun oppdragResultat(
        behandling: Behandling,
        utbetalingsoppdrag: Utbetalingsoppdrag,
        andeler: Set<Utbetalingsandel>,
    ) = OppdragResultat(
        behandlingId = behandling.id,
        fagsakId = behandling.fagsakId,
        utbetalingsoppdrag = utbetalingsoppdrag,
        status = OppdragStatus.OPPRETTET,
        andeler = andeler,
    )

    private fun oppdrag(behandling: Behandling): Utbetalingsoppdrag =
        lagUtbetalingsoppdrag(
            Oppdragsgrunnlag(
                behandlingId = behandling.id,
                eksternBehandlingId = behandling.eksternId,
                eksternFagsakId = 1L,
                personIdent = PERSONIDENT,
                saksbehandlerId = "Z999999",
                vedtaksdato = LocalDate.parse("2025-07-01"),
                andelerTilkjentYtelse =
                    listOf(
                        AndelTilkjentYtelse(
                            beløp = 1000.toBigDecimal(),
                            fom = LocalDate.parse("2025-01-01"),
                            tom = LocalDate.parse("2025-06-30"),
                            kildeBehandlingId = behandling.id,
                        ),
                    ),
            ),
        ).utbetalingsoppdrag

    private fun andel(behandling: Behandling) =
        Utbetalingsandel(
            fom = LocalDate.parse("2025-01-01"),
            tom = LocalDate.parse("2025-06-30"),
            beløp = 1000,
            ytelsestype = GrunnOgHjelpYtelsestype.GRUNNSTØNAD,
            periodeId = 0,
            forrigePeriodeId = null,
            kildeBehandlingId = behandling.id,
        )

    private fun opprettFagsak(personident: String = PERSONIDENT): Fagsak {
        val fagsakPerson = fagsakPersonRepository.insert(FagsakPerson(identer = setOf(Personident(personident))))
        return fagsakRepository.insert(Fagsak(fagsakPersonId = fagsakPerson.id, stønadstype = StønadType.GRUNNSTØNAD))
    }

    private fun opprettBehandling(fagsak: Fagsak): Behandling = behandlingRepository.insert(Behandling(fagsakId = fagsak.id, status = BehandlingStatus.UTREDES, resultat = BehandlingResultat.IKKE_SATT))

    companion object {
        private const val PERSONIDENT = "01010199997"
    }
}
