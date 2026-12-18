package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.SpringContextTest
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingSteg
import no.nav.grunn.og.hjelpestonad.behandling.årsak.Årsak
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandlingService
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringType
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringshistorikkService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import no.nav.grunn.og.hjelpestonad.felles.UgyldigInput
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt.IverksettOppdragTask
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelseService
import no.nav.grunn.og.hjelpestonad.vedtak.ResultatType
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.VilkårDiagnoseService
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Hjemmelbokstav
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Sats
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.VilkårMedlemskapService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.security.core.context.SecurityContextHolder
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import java.time.YearMonth
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

class ManuellMigreringServiceTest : SpringContextTest() {
    @Autowired private lateinit var migreringService: MigreringService

    @Autowired private lateinit var behandlingService: BehandlingService

    @Autowired private lateinit var fagsakService: FagsakService

    @Autowired private lateinit var fagsakPersonService: FagsakPersonService

    @Autowired private lateinit var årsakBehandlingService: ÅrsakBehandlingService

    @Autowired private lateinit var vilkårMedlemskapService: VilkårMedlemskapService

    @Autowired private lateinit var vilkårDiagnoseService: VilkårDiagnoseService

    @Autowired private lateinit var tilkjentYtelseService: TilkjentYtelseService

    @Autowired private lateinit var vedtakService: VedtakService

    @Autowired private lateinit var endringshistorikkService: EndringshistorikkService

    @Autowired private lateinit var jdbcTemplate: JdbcTemplate

    private val personident = "12345678901"
    private val migreringsmåned = YearMonth.now()

    @BeforeEach
    fun loggInnSomSaksbehandler() = loggInn()

    @AfterEach
    fun loggUt() = SecurityContextHolder.clearContext()

    @Test
    fun `fullt grunnlag med utbetaling neste måned lagrer vedtak og starter iverksetting`() {
        val manuellMigreringResponse = migreringService.opprettMigreringsbehandling(fulltGrunnlag())

        assertThat(manuellMigreringResponse.behandlingStatus).isEqualTo(BehandlingStatus.IVERKSETTER_VEDTAK)
        assertThat(manuellMigreringResponse.gjeldendeSteg).isEqualTo(BehandlingSteg.VEDTAK_OG_BREV)
        val migreringsbehandling = behandlingService.hentBehandlingEllerKast(manuellMigreringResponse.behandlingId)
        assertThat(migreringsbehandling.resultat).isEqualTo(BehandlingResultat.INNVILGET)

        val årsakBehandling = årsakBehandlingService.hentÅrsakBehandling(migreringsbehandling.id)
        assertThat(årsakBehandling?.årsak).isEqualTo(Årsak.MIGRERING)
        assertThat(årsakBehandling?.kravdato).isEqualTo(migreringsmåned.atDay(1))
        assertThat(vilkårDiagnoseService.hentPerioder(migreringsbehandling.id).single().fraOgMedDato).isEqualTo(migreringsmåned.atDay(1))

        val tilkjentYtelse = tilkjentYtelseService.hentTilkjentYtelse(migreringsbehandling.id)
        assertThat(tilkjentYtelse?.startmåned).isEqualTo(migreringsmåned.plusMonths(1))
        assertThat(vedtakService.hentVedtakEllerKast(migreringsbehandling.id).resultatType).isEqualTo(ResultatType.INNVILGET)
        assertThat(endringshistorikkService.hentEndringshistorikk(migreringsbehandling.id).map { endring -> endring.endringType })
            .contains(EndringType.BEHANDLING_OPPRETTET)
        assertThat(tasktyper()).containsExactly(IverksettOppdragTask.TYPE.navn)
    }

    @Test
    fun `bare personident oppretter behandling som venter på inngangsvilkårene`() {
        val manuellMigreringResponse = migreringService.opprettMigreringsbehandling(ManuellMigreringRequest(personident = personident))

        assertThat(manuellMigreringResponse.behandlingStatus).isEqualTo(BehandlingStatus.UTREDES)
        assertThat(manuellMigreringResponse.gjeldendeSteg).isEqualTo(BehandlingSteg.INNGANGSVILKÅR)
        assertThat(vilkårMedlemskapService.hentPerioder(manuellMigreringResponse.behandlingId)).hasSize(1)
        assertThat(vilkårDiagnoseService.hentPerioder(manuellMigreringResponse.behandlingId)).isEmpty()
        assertThat(tasktyper()).isEmpty()
    }

    @Test
    fun `diagnose uten sats og trygdetid fullfører inngangsvilkårene`() {
        val manuellMigreringResponse =
            migreringService.opprettMigreringsbehandling(ManuellMigreringRequest(personident = personident, diagnosekode = "K900"))

        assertThat(manuellMigreringResponse.behandlingStatus).isEqualTo(BehandlingStatus.UTREDES)
        assertThat(manuellMigreringResponse.gjeldendeSteg).isEqualTo(BehandlingSteg.SATS_OG_TRYGDETID)
        assertThat(tasktyper()).isEmpty()
    }

    @Test
    fun `fullt grunnlag uten utbetaling neste måned blir stående i UTREDES uten vedtak`() {
        val manuellMigreringResponse = migreringService.opprettMigreringsbehandling(fulltGrunnlag().copy(trygdetidIÅr = 0))

        assertThat(manuellMigreringResponse.behandlingStatus).isEqualTo(BehandlingStatus.UTREDES)
        assertThat(manuellMigreringResponse.gjeldendeSteg).isEqualTo(BehandlingSteg.VEDTAK_OG_BREV)
        assertThat(vedtakService.hentVedtak(manuellMigreringResponse.behandlingId)).isNull()
        assertThat(tasktyper()).isEmpty()
    }

    @Test
    fun `eksisterende fagsak uten behandlinger gjenbrukes`() {
        val fagsak = fagsakService.hentEllerOpprettFagsak(personident = personident, stønadstype = StønadType.GRUNNSTØNAD)

        val manuellMigreringResponse = migreringService.opprettMigreringsbehandling(ManuellMigreringRequest(personident = personident))

        assertThat(behandlingService.hentBehandlingEllerKast(manuellMigreringResponse.behandlingId).fagsakId).isEqualTo(fagsak.id)
    }

    @Test
    fun `åpen behandling på fagsaken stopper migreringen`() {
        migreringService.opprettMigreringsbehandling(ManuellMigreringRequest(personident = personident))

        assertThatThrownBy { migreringService.opprettMigreringsbehandling(ManuellMigreringRequest(personident = personident)) }
            .isInstanceOfSatisfying(Feil::class.java) { feil ->
                assertThat(feil.httpStatus).isEqualTo(HttpStatus.CONFLICT)
                assertThat(feil.melding).isEqualTo("Fagsaken har en åpen behandling. Lukk den før du migrerer.")
            }
        assertThat(antallRader("behandling")).isEqualTo(1)
    }

    @Test
    fun `fagsak som har hatt utbetaling stopper migreringen`() {
        val fagsak = fagsakService.hentEllerOpprettFagsak(personident = personident, stønadstype = StønadType.GRUNNSTØNAD)
        behandlingService.opprett(
            Behandling(fagsakId = fagsak.id, status = BehandlingStatus.FERDIGSTILT, resultat = BehandlingResultat.INNVILGET),
        )

        assertThatThrownBy { migreringService.opprettMigreringsbehandling(ManuellMigreringRequest(personident = personident)) }
            .isInstanceOfSatisfying(Feil::class.java) { feil ->
                assertThat(feil.httpStatus).isEqualTo(HttpStatus.CONFLICT)
                assertThat(feil.melding).isEqualTo("Fagsaken har hatt utbetaling før. Migrering av slike saker er ikke støttet ennå.")
            }
        assertThat(antallRader("behandling")).isEqualTo(1)
    }

    @Test
    fun `feil i et steg ruller tilbake fagsak og behandling`() {
        assertThatThrownBy {
            migreringService.opprettMigreringsbehandling(ManuellMigreringRequest(personident = personident, diagnosekode = "XYZ"))
        }.isInstanceOf(UgyldigInput::class.java)

        assertThat(fagsakPersonService.finnPerson(personident)).isNull()
        assertThat(antallRader("behandling")).isZero()
        assertThat(tasktyper()).isEmpty()
    }

    @Test
    fun `to samtidige kall på samme fagsak oppretter én behandling`() {
        fagsakService.hentEllerOpprettFagsak(personident = personident, stønadstype = StønadType.GRUNNSTØNAD)
        val start = CountDownLatch(1)
        val executor = Executors.newFixedThreadPool(2)
        try {
            val resultater =
                (1..2).map {
                    executor.submit<Result<ManuellMigreringResponse>> {
                        loggInn()
                        start.await()
                        runCatching { migreringService.opprettMigreringsbehandling(fulltGrunnlag()) }
                    }
                }
            start.countDown()

            val migreringsresultater = resultater.map { resultat -> resultat.get(30, TimeUnit.SECONDS) }
            assertThat(migreringsresultater.count { resultat -> resultat.isSuccess }).isEqualTo(1)
            assertThat(antallRader("behandling")).isEqualTo(1)
            assertThat(tasktyper()).containsExactly(IverksettOppdragTask.TYPE.navn)
        } finally {
            executor.shutdownNow()
        }
    }

    private fun fulltGrunnlag() =
        ManuellMigreringRequest(
            personident = personident,
            diagnosekode = "K900",
            sats = Sats.SATS_1,
            trygdetidIÅr = 40,
            hjemmelbokstav = Hjemmelbokstav.F,
        )

    private fun loggInn() {
        val jwt =
            Jwt
                .withTokenValue("token")
                .header("alg", "none")
                .claim("NAVident", "Z999999")
                .build()
        SecurityContextHolder.getContext().authentication = JwtAuthenticationToken(jwt)
    }

    private fun tasktyper(): List<String> = jdbcTemplate.queryForList("SELECT type FROM prosessering_task", String::class.java).filterNotNull()

    private fun antallRader(tabell: String): Int = jdbcTemplate.queryForObject("SELECT COUNT(*) FROM $tabell", Int::class.java)!!
}
