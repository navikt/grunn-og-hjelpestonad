package no.nav.grunn.og.hjelpestonad.oppdrag

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.AndelTilkjentYtelse
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelse
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelseService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.util.Optional

class UtbetalingsoppdragServiceTest {
    private val behandlingService = mockk<BehandlingService>()
    private val fagsakRepository = mockk<FagsakRepository>()
    private val fagsakService = mockk<FagsakService>()
    private val tilkjentYtelseService = mockk<TilkjentYtelseService>()
    private val oppdragResultatRepository = mockk<OppdragResultatRepository>()

    private val fagsak = Fagsak(fagsakPersonId = java.util.UUID.randomUUID(), eksternId = 2L, stønadstype = StønadType.GRUNNSTØNAD)
    private val behandling =
        Behandling(
            eksternId = 1L,
            fagsakId = fagsak.id,
            status = BehandlingStatus.UTREDES,
            resultat = BehandlingResultat.IKKE_SATT,
        )
    private val clock = Clock.fixed(LocalDate.of(2026, 11, 15).atStartOfDay(ZoneId.of("Europe/Oslo")).toInstant(), ZoneId.of("Europe/Oslo"))

    @BeforeEach
    fun setup() {
        every { behandlingService.hentBehandlingEllerKast(behandling.id) } returns behandling
        every { fagsakRepository.findById(fagsak.id) } returns Optional.of(fagsak)
        every { fagsakService.hentAktivIdent(fagsak.id) } returns "12345678910"
        every { oppdragResultatRepository.findById(behandling.id) } returns Optional.empty()
        every { oppdragResultatRepository.finnStatusPåSisteOppdrag(fagsak.id, behandling.id) } returns null
        every { oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, behandling.id) } returns emptyList()
        every { oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, behandling.id) } returns emptyList()
    }

    private fun service() =
        UtbetalingsoppdragService(
            behandlingService = behandlingService,
            fagsakRepository = fagsakRepository,
            fagsakService = fagsakService,
            tilkjentYtelseService = tilkjentYtelseService,
            oppdragResultatRepository = oppdragResultatRepository,
            clock = clock,
        )

    @Test
    fun `tom beregning uten tidligere utbetaling gir null i simulering`() {
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns
            TilkjentYtelse(behandlingId = behandling.id, startmåned = YearMonth.of(2026, 11), andelerTilkjentYtelse = emptySet())

        assertThat(service().lagUtbetalingsoppdragForSimulering(behandling.id, "Z123456")).isNull()
    }

    @Test
    fun `manglende tilkjent ytelse uten tidligere kjede gir null i simulering`() {
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns null

        assertThat(service().lagUtbetalingsoppdragForSimulering(behandling.id, "Z123456")).isNull()
    }

    @Test
    fun `lager oppdrag med andelene fra tilkjent ytelse når de finnes`() {
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns
            TilkjentYtelse(
                behandlingId = behandling.id,
                startmåned = YearMonth.of(2026, 1),
                andelerTilkjentYtelse =
                    setOf(
                        AndelTilkjentYtelse(
                            beløp = 2500.toBigDecimal(),
                            fom = LocalDate.of(2026, 1, 1),
                            tom = LocalDate.of(2026, 3, 31),
                            kildeBehandlingId = behandling.id,
                        ),
                    ),
            )

        val utbetalingsoppdrag = requireNotNull(service().lagUtbetalingsoppdragForSimulering(behandling.id, "Z123456"))

        assertThat(
            utbetalingsoppdrag.utbetalingsperiode
                .single()
                .sats,
        ).isEqualByComparingTo("2500")
    }

    @Test
    fun `OppdragId bruker fagsystem, aktiv ident og ekstern behandlings-ID`() {
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns
            TilkjentYtelse(
                behandlingId = behandling.id,
                startmåned = YearMonth.of(2026, 1),
                andelerTilkjentYtelse =
                    setOf(
                        AndelTilkjentYtelse(
                            beløp = 2500.toBigDecimal(),
                            fom = LocalDate.of(2026, 1, 1),
                            tom = LocalDate.of(2026, 3, 31),
                            kildeBehandlingId = behandling.id,
                        ),
                    ),
            )
        val service = service()

        val oppdragId = service.lagOppdragId(behandling.id)
        val utbetalingsoppdrag = requireNotNull(service.lagUtbetalingsoppdragForSimulering(behandling.id, "Z123456"))

        assertThat(oppdragId).isEqualTo(OppdragId(fagsystem = "IT28", personIdent = "12345678910", behandlingsId = "1"))
        assertThat(oppdragId.fagsystem).isEqualTo(utbetalingsoppdrag.fagSystem)
        assertThat(oppdragId.personIdent).isEqualTo(utbetalingsoppdrag.aktoer)
        assertThat(oppdragId.behandlingsId).isEqualTo(
            utbetalingsoppdrag.utbetalingsperiode
                .first()
                .behandlingId
                .toString(),
        )
    }

    @Test
    fun `tilkjent ytelse uten andeler opphører kjeden når fagsaken har en`() {
        val sisteAndel =
            Utbetalingsandel(
                fom = LocalDate.of(2026, 1, 1),
                tom = LocalDate.of(2026, 6, 30),
                beløp = 1000,
                ytelsestype = GrunnOgHjelpYtelsestype.GRUNNSTØNAD,
                periodeId = 0,
                forrigePeriodeId = null,
                kildeBehandlingId = forrigeBehandlingId,
            )
        every { oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, behandling.id) } returns listOf(sisteAndel)
        every { oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, behandling.id) } returns listOf(sisteAndel)
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns tilkjentYtelseUtenAndeler()

        val utbetalingsoppdrag = requireNotNull(service().lagUtbetalingsoppdragForSimulering(behandling.id, "Z123456"))

        assertThat(
            utbetalingsoppdrag.utbetalingsperiode
                .single()
                .opphør
                ?.opphørDatoFom,
        ).isEqualTo(LocalDate.of(2026, 1, 1))
    }

    @Test
    fun `simulering uten endring mot forrige behandling gir null`() {
        val forrige =
            Utbetalingsandel(
                fom = LocalDate.of(2026, 1, 1),
                tom = LocalDate.of(2026, 3, 31),
                beløp = 2500,
                ytelsestype = GrunnOgHjelpYtelsestype.GRUNNSTØNAD,
                periodeId = 0,
                forrigePeriodeId = null,
                kildeBehandlingId = forrigeBehandlingId,
            )
        every { oppdragResultatRepository.finnAndelerFraForrigeBehandling(fagsak.id, behandling.id) } returns listOf(forrige)
        every { oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, behandling.id) } returns listOf(forrige)
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns
            TilkjentYtelse(
                behandlingId = behandling.id,
                startmåned = YearMonth.of(2026, 1),
                andelerTilkjentYtelse =
                    setOf(
                        AndelTilkjentYtelse(
                            beløp = 2500.toBigDecimal(),
                            fom = LocalDate.of(2026, 1, 1),
                            tom = LocalDate.of(2026, 3, 31),
                            kildeBehandlingId = forrigeBehandlingId,
                        ),
                    ),
            )

        assertThat(service().lagUtbetalingsoppdragForSimulering(behandling.id, "Z123456")).isNull()
    }

    @Test
    fun `lagOgLagreUtbetalingsoppdrag kaster IllegalStateException når behandlingen mangler både andeler og kjede`() {
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns null

        assertThatThrownBy { service().lagOgLagreUtbetalingsoppdrag(behandling.id, "Z123456") }
            .isInstanceOf(IllegalStateException::class.java)
        verify(exactly = 0) { oppdragResultatRepository.insert(any()) }
    }

    @Test
    fun `lagUtbetalingsoppdragForSimulering kaster IllegalStateException når tilkjent ytelse mangler og fagsaken har en kjede`() {
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns null
        every { oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, behandling.id) } returns listOf(kjedeFraForrigeBehandling())

        assertThatThrownBy { service().lagUtbetalingsoppdragForSimulering(behandling.id, "Z123456") }
            .isInstanceOf(IllegalStateException::class.java)
        verify(exactly = 0) { oppdragResultatRepository.insert(any()) }
    }

    @Test
    fun `lagOgLagreUtbetalingsoppdrag kaster IllegalStateException når tilkjent ytelse mangler og fagsaken har en kjede`() {
        every { tilkjentYtelseService.hentTilkjentYtelse(behandling.id) } returns null
        every { oppdragResultatRepository.finnSisteAndelPerKjede(fagsak.id, behandling.id) } returns listOf(kjedeFraForrigeBehandling())

        assertThatThrownBy { service().lagOgLagreUtbetalingsoppdrag(behandling.id, "Z123456") }
            .isInstanceOf(IllegalStateException::class.java)
        verify(exactly = 0) { oppdragResultatRepository.insert(any()) }
    }

    private val forrigeBehandlingId = java.util.UUID.randomUUID()

    private fun tilkjentYtelseUtenAndeler() = TilkjentYtelse(behandlingId = behandling.id, startmåned = YearMonth.of(2026, 1), andelerTilkjentYtelse = emptySet())

    private fun kjedeFraForrigeBehandling() =
        Utbetalingsandel(
            fom = LocalDate.of(2026, 1, 1),
            tom = LocalDate.of(2026, 6, 30),
            beløp = 1000,
            ytelsestype = GrunnOgHjelpYtelsestype.GRUNNSTØNAD,
            periodeId = 0,
            forrigePeriodeId = null,
            kildeBehandlingId = forrigeBehandlingId,
        )
}
