package no.nav.grunn.og.hjelpestonad.migrering

import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.behandling.Behandling
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingResultat
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.behandling.årsak.Årsak
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandlingRequest
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandlingService
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringType
import no.nav.grunn.og.hjelpestonad.endringshistorikk.EndringshistorikkService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakRepository
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt.IverksettOppdragTask
import no.nav.grunn.og.hjelpestonad.iverksett.iverksettingsflyt.IverksettingTaskData
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultatRepository
import no.nav.grunn.og.hjelpestonad.steg.satsOgTrygdetid.SatsOgTrygdetidService
import no.nav.grunn.og.hjelpestonad.steg.vilkårVurdering.InngangsvilkårStegService
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.TilkjentYtelseService
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidKilde
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidRequest
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidService
import no.nav.grunn.og.hjelpestonad.vedtak.VedtakService
import no.nav.grunn.og.hjelpestonad.vilkår.Vurdering
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.Icd10
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.VilkårDiagnoseRequest
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.VilkårDiagnoseService
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Ekstrautgift
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.VilkårEkstrautgifterRequest
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.VilkårEkstrautgifterService
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.Regelverk
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.VilkårMedlemskapRequest
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.VilkårMedlemskapService
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import java.util.UUID

@Service
class MigreringService(
    private val fagsakService: FagsakService,
    private val fagsakRepository: FagsakRepository,
    private val behandlingService: BehandlingService,
    private val oppdragResultatRepository: OppdragResultatRepository,
    private val årsakBehandlingService: ÅrsakBehandlingService,
    private val vilkårMedlemskapService: VilkårMedlemskapService,
    private val vilkårDiagnoseService: VilkårDiagnoseService,
    private val inngangsvilkårStegService: InngangsvilkårStegService,
    private val vilkårEkstrautgifterService: VilkårEkstrautgifterService,
    private val trygdetidService: TrygdetidService,
    private val satsOgTrygdetidService: SatsOgTrygdetidService,
    private val tilkjentYtelseService: TilkjentYtelseService,
    private val vedtakService: VedtakService,
    private val endringshistorikkService: EndringshistorikkService,
    private val taskService: TaskService,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    private val logger = LoggerFactory.getLogger(MigreringService::class.java)

    @Transactional
    fun opprettMigreringsbehandling(request: ManuellMigreringRequest): ManuellMigreringResponse {
        validerRekkefølge(request)
        val migreringsdato = YearMonth.now(clock).atDay(1)

        val fagsak = fagsakService.hentEllerOpprettFagsak(personident = request.personident, stønadstype = StønadType.GRUNNSTØNAD)
        validerKanMigrereFagsak(fagsak.id)
        val migreringsbehandling = opprettBehandling(fagsak.id)

        årsakBehandlingService.lagreÅrsakForBehandling(
            behandlingId = migreringsbehandling.id,
            årsakBehandlingRequest = ÅrsakBehandlingRequest(kravdato = migreringsdato, årsak = Årsak.MIGRERING, beskrivelse = BEGRUNNELSE),
        )
        fyllUtInngangsvilkår(behandlingId = migreringsbehandling.id, request = request, migreringsdato = migreringsdato)
        fyllUtSatsOgTrygdetid(behandlingId = migreringsbehandling.id, request = request, migreringsdato = migreringsdato)
        iverksettHvisUtbetalingNesteMåned(behandlingId = migreringsbehandling.id, nesteMåned = YearMonth.from(migreringsdato).plusMonths(1))

        val lagretMigreringsbehandling = behandlingService.hentBehandlingEllerKast(migreringsbehandling.id)
        logger.info(
            "Opprettet migreringsbehandling={} på fagsak={} med status={}",
            lagretMigreringsbehandling.id,
            fagsak.id,
            lagretMigreringsbehandling.status,
        )
        return ManuellMigreringResponse(
            fagsakPersonId = fagsak.fagsakPersonId,
            behandlingId = lagretMigreringsbehandling.id,
            behandlingStatus = lagretMigreringsbehandling.status,
            gjeldendeSteg = lagretMigreringsbehandling.gjeldendeSteg,
        )
    }

    /** Fagsaken låses først, slik at et samtidig kall venter og deretter ser behandlingen dette kallet oppretter. */
    private fun validerKanMigrereFagsak(fagsakId: UUID) {
        fagsakRepository.låsFagsak(fagsakId)
        if (behandlingService.finnesÅpenBehandling(fagsakId)) {
            throw Feil(
                melding = "Fagsaken har en åpen behandling. Lukk den før du migrerer.",
                httpStatus = HttpStatus.CONFLICT,
            )
        }
        val harHattUtbetaling =
            oppdragResultatRepository.existsByFagsakId(fagsakId) || behandlingService.finnSisteIverksatteBehandling(fagsakId) != null
        if (harHattUtbetaling) {
            throw Feil(
                melding = "Fagsaken har hatt utbetaling før. Migrering av slike saker er ikke støttet ennå.",
                httpStatus = HttpStatus.CONFLICT,
            )
        }
    }

    private fun opprettBehandling(fagsakId: UUID): Behandling {
        val migreringsbehandling =
            behandlingService.opprett(
                Behandling(
                    fagsakId = fagsakId,
                    status = BehandlingStatus.OPPRETTET,
                    resultat = BehandlingResultat.IKKE_SATT,
                ),
            )
        endringshistorikkService.registrerEndring(behandlingId = migreringsbehandling.id, endringType = EndringType.BEHANDLING_OPPRETTET)
        return migreringsbehandling
    }

    private fun fyllUtInngangsvilkår(
        behandlingId: UUID,
        request: ManuellMigreringRequest,
        migreringsdato: LocalDate,
    ) {
        vilkårMedlemskapService.lagrePeriode(
            behandlingId = behandlingId,
            request =
                VilkårMedlemskapRequest(
                    regelverk = Regelverk.NASJONALE_REGLER,
                    vurdering = Vurdering.JA,
                    begrunnelse = BEGRUNNELSE,
                    fraOgMedDato = migreringsdato,
                ),
        )
        val diagnosekode = request.diagnosekode?.takeIf { request.harDiagnosekode } ?: return
        vilkårDiagnoseService.lagrePeriode(
            behandlingId = behandlingId,
            request =
                VilkårDiagnoseRequest(
                    kode = diagnosekode,
                    vurdering = Vurdering.JA,
                    begrunnelse = BEGRUNNELSE,
                    fraOgMedDato = migreringsdato,
                ),
        )
        inngangsvilkårStegService.fullførSteg(behandlingId)
    }

    /** Kalles etter [fyllUtInngangsvilkår]. [validerRekkefølge] har sikret at diagnosen da er lagret. */
    private fun fyllUtSatsOgTrygdetid(
        behandlingId: UUID,
        request: ManuellMigreringRequest,
        migreringsdato: LocalDate,
    ) {
        val sats = request.sats
        val hjemmelbokstav = request.hjemmelbokstav
        val diagnosekode = request.diagnosekode
        if (sats != null && hjemmelbokstav != null && diagnosekode != null) {
            vilkårEkstrautgifterService.lagrePeriode(
                behandlingId = behandlingId,
                request =
                    VilkårEkstrautgifterRequest(
                        vurdering = Vurdering.JA,
                        sats = sats,
                        ekstrautgifter =
                            listOf(
                                Ekstrautgift(
                                    hjemmelbokstav = hjemmelbokstav,
                                    diagnosekoder = setOf(Icd10.normaliserKode(diagnosekode)),
                                ),
                            ),
                        begrunnelse = BEGRUNNELSE,
                        fraOgMedDato = migreringsdato,
                    ),
            )
        }
        val trygdetidIÅr = request.trygdetidIÅr
        if (trygdetidIÅr != null) {
            trygdetidService.lagrePeriode(
                behandlingId = behandlingId,
                request =
                    TrygdetidRequest(
                        antallÅr = trygdetidIÅr,
                        kilde = TrygdetidKilde.MIGRERING,
                        begrunnelse = BEGRUNNELSE,
                        fraOgMedDato = migreringsdato,
                    ),
            )
        }
        if (sats != null && trygdetidIÅr != null) {
            satsOgTrygdetidService.fullførSteg(behandlingId)
        }
    }

    private fun iverksettHvisUtbetalingNesteMåned(
        behandlingId: UUID,
        nesteMåned: YearMonth,
    ) {
        val tilkjentYtelse = tilkjentYtelseService.hentTilkjentYtelse(behandlingId) ?: return
        if (!harUtbetalingIMåned(andelerTilkjentYtelse = tilkjentYtelse.andelerTilkjentYtelse, måned = nesteMåned)) {
            logger.error("Migreringsbehandling={} har ingen utbetaling i {} og blir ikke iverksatt", behandlingId, nesteMåned)
            return
        }

        vedtakService.lagreVedtakFraBehandlingsgrunnlag(behandlingId)
        vedtakService.validerVedtaksresultatMotBeregning(behandlingId)
        behandlingService.oppdaterBehandlingResultat(behandlingId = behandlingId, resultat = BehandlingResultat.INNVILGET)
        behandlingService.oppdaterBehandlingStatus(behandlingId = behandlingId, status = BehandlingStatus.IVERKSETTER_VEDTAK)
        taskService.opprett(IverksettOppdragTask.TYPE, IverksettingTaskData(behandlingId))
    }

    private companion object {
        const val BEGRUNNELSE = "Migrert"
    }
}
