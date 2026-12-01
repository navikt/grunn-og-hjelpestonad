package no.nav.grunn.og.hjelpestonad.behandling.dev

import no.nav.grunn.og.hjelpestonad.behandling.årsak.Årsak
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandlingRequest
import no.nav.grunn.og.hjelpestonad.behandling.årsak.ÅrsakBehandlingService
import no.nav.grunn.og.hjelpestonad.steg.satsOgTrygdetid.SatsOgTrygdetidService
import no.nav.grunn.og.hjelpestonad.steg.vilkårVurdering.InngangsvilkårStegService
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidKilde
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidRegler
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidRequest
import no.nav.grunn.og.hjelpestonad.trygdetid.TrygdetidService
import no.nav.grunn.og.hjelpestonad.vilkår.Vurdering
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.VilkårDiagnoseRequest
import no.nav.grunn.og.hjelpestonad.vilkår.diagnose.VilkårDiagnoseService
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Ekstrautgift
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Hjemmelbokstav
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Sats
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.VilkårEkstrautgifterRequest
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.VilkårEkstrautgifterService
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.Regelverk
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.VilkårMedlemskapRequest
import no.nav.grunn.og.hjelpestonad.vilkår.medlemskap.VilkårMedlemskapService
import org.springframework.context.annotation.Profile
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.util.UUID

@Service
@Profile("(dev | local-mock) & !prod")
class DevFyllUtBehandlingService(
    private val årsakBehandlingService: ÅrsakBehandlingService,
    private val vilkårMedlemskapService: VilkårMedlemskapService,
    private val vilkårDiagnoseService: VilkårDiagnoseService,
    private val inngangsvilkårStegService: InngangsvilkårStegService,
    private val vilkårEkstrautgifterService: VilkårEkstrautgifterService,
    private val trygdetidService: TrygdetidService,
    private val satsOgTrygdetidService: SatsOgTrygdetidService,
    private val clock: Clock = Clock.systemDefaultZone(),
) {
    @Transactional
    fun fyllUtBehandling(behandlingId: UUID) {
        val dagensDato = LocalDate.now(clock)
        val ekstrautgiftFraOgMedDato = dagensDato.minusMonths(ANTALL_MÅNEDER_TILBAKE_FOR_EKSTRAUTGIFT)

        årsakBehandlingService.lagreÅrsakForBehandling(
            behandlingId = behandlingId,
            årsakBehandlingRequest =
                ÅrsakBehandlingRequest(
                    kravdato = dagensDato,
                    årsak = Årsak.SØKNAD,
                    beskrivelse = "",
                ),
        )

        vilkårMedlemskapService.lagrePeriode(
            behandlingId = behandlingId,
            request =
                VilkårMedlemskapRequest(
                    regelverk = Regelverk.NASJONALE_REGLER,
                    vurdering = Vurdering.JA,
                    fraOgMedDato = null,
                    tilOgMedDato = null,
                ),
        )

        vilkårDiagnoseService.lagrePeriode(
            behandlingId = behandlingId,
            request =
                VilkårDiagnoseRequest(
                    kode = STANDARD_DIAGNOSEKODE,
                    erYrkesskade = false,
                    vurdering = Vurdering.JA,
                    fraOgMedDato = null,
                    tilOgMedDato = null,
                ),
        )

        inngangsvilkårStegService.fullførSteg(behandlingId)

        vilkårEkstrautgifterService.lagrePeriode(
            behandlingId = behandlingId,
            request =
                VilkårEkstrautgifterRequest(
                    vurdering = Vurdering.JA,
                    sats = Sats.SATS_1,
                    ekstrautgifter =
                        listOf(
                            Ekstrautgift(
                                hjemmelbokstav = Hjemmelbokstav.G,
                                diagnosekoder = setOf(STANDARD_DIAGNOSEKODE),
                            ),
                        ),
                    fraOgMedDato = ekstrautgiftFraOgMedDato,
                    tilOgMedDato = null,
                ),
        )

        trygdetidService.lagrePeriode(
            behandlingId = behandlingId,
            request =
                TrygdetidRequest(
                    antallÅr = TrygdetidRegler.FULL_TRYGDETID,
                    kilde = TrygdetidKilde.INGEN,
                    fraOgMedDato = null,
                    tilOgMedDato = null,
                ),
        )

        satsOgTrygdetidService.fullførSteg(behandlingId)
    }

    companion object {
        const val STANDARD_DIAGNOSEKODE = "F900"
        private const val ANTALL_MÅNEDER_TILBAKE_FOR_EKSTRAUTGIFT = 3L
    }
}
