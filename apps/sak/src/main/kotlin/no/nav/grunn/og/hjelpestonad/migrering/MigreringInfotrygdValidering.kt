package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.InfotrygdEvaluering
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.InfotrygdStonadResponse
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.InfotrygdVedtakResponse

enum class InfotrygdblokkeringForMigrering {
    INGEN_GRUNNSTØNAD,
    FLERE_VEDTAK,
    IKKE_FØRSTEGANGSVEDTAK,
    IKKE_LØPENDE,
    HAR_LØPENDE_HJELPESTØNAD,
    MANGLENDE_GODKJENT_HJEMMEL,
    MANGLENDE_GODKJENT_SATS,
    MANGLENDE_TRYGDETID,
    MANGLENDE_GODKJENT_DIAGNOSE,
}

/**
 * Deterministisk validering av stønadene i Infotrygd for første fase av migreringen: Personen skal ha nøyaktig ett
 * grunnstønadsvedtak med godkjent hjemmelbokstav, sats og diagnose1, samt trygdetid fra 1 til 40 år. Det skal være et løpende førstegangsvedtak,
 * og personen skal ikke ha løpende hjelpestønad. Sats og trygdetid hentes fra nyeste t_gh-registrering.
 *
 * Stønadene er rådata fra Infotrygd, uten arv fra tidligere vedtak. Infotrygd har allerede fjernet vedtak som bare har
 * endringskodene AN eller UA. Ren funksjon uten Spring-avhengigheter (jf. ADR-0008).
 */
object MigreringInfotrygdValidering {
    private const val ENDRINGSKODE_FØRSTEGANGSVEDTAK = "F"
    private val godkjenteHjemmelbokstaver = setOf("F")
    private val godkjenteSatser = setOf(1L)
    private val godkjenteDiagnoser = setOf("K900")

    fun valider(
        grunnstønader: List<InfotrygdStonadResponse>,
        hjelpestønader: List<InfotrygdStonadResponse>,
    ): Set<InfotrygdblokkeringForMigrering> = validerGrunnstønader(grunnstønader) + validerHjelpestønader(hjelpestønader)

    /**
     * Ingen eller flere vedtak stopper kontrollen av grunnstønaden, så vi aldri velger ett vedtak blant flere.
     * Har personen nøyaktig ett vedtak, kontrolleres også endringskode, løpende status, hjemmel, sats, trygdetid og diagnose1.
     */
    private fun validerGrunnstønader(grunnstønader: List<InfotrygdStonadResponse>): Set<InfotrygdblokkeringForMigrering> {
        val antallGrunnstønadsvedtak = grunnstønader.sumOf { grunnstønad -> grunnstønad.vedtak.size }
        if (antallGrunnstønadsvedtak == 0) return setOf(InfotrygdblokkeringForMigrering.INGEN_GRUNNSTØNAD)
        if (antallGrunnstønadsvedtak > 1) return setOf(InfotrygdblokkeringForMigrering.FLERE_VEDTAK)

        val grunnstønadMedVedtak = grunnstønader.single { grunnstønad -> grunnstønad.vedtak.isNotEmpty() }
        val grunnstønadsvedtak = grunnstønadMedVedtak.vedtak.single()
        val hjemmelbokstav = grunnstønadsvedtak.evaluering?.hjemmelbokstav?.trim()
        val nyesteGhRegistrering = grunnstønadsvedtak.gh.maxByOrNull { ghRegistrering -> ghRegistrering.tidspunktReg }
        return setOfNotNull(
            InfotrygdblokkeringForMigrering.IKKE_FØRSTEGANGSVEDTAK.takeIf {
                ENDRINGSKODE_FØRSTEGANGSVEDTAK !in grunnstønadsvedtak.endringer
            },
            InfotrygdblokkeringForMigrering.IKKE_LØPENDE.takeUnless {
                erLøpende(stønad = grunnstønadMedVedtak, vedtak = grunnstønadsvedtak)
            },
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_HJEMMEL.takeUnless {
                hjemmelbokstav in godkjenteHjemmelbokstaver
            },
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_SATS.takeUnless { nyesteGhRegistrering?.satsGs in godkjenteSatser },
            InfotrygdblokkeringForMigrering.MANGLENDE_TRYGDETID.takeUnless { nyesteGhRegistrering?.trygdetid in 1L..40L },
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_DIAGNOSE.takeUnless {
                grunnstønadsvedtak.evaluering?.diagnose1 in godkjenteDiagnoser &&
                    grunnstønadsvedtak.evaluering?.diagnose2.isNullOrBlank() &&
                    InfotrygdEvaluering.MotstridendeFelt.DIAGNOSE_2 !in grunnstønadsvedtak.evaluering?.motstridendeFelt.orEmpty()
            },
        )
    }

    private fun validerHjelpestønader(hjelpestønader: List<InfotrygdStonadResponse>): Set<InfotrygdblokkeringForMigrering> {
        val harLøpendeHjelpestønad =
            hjelpestønader.any { hjelpestønad ->
                hjelpestønad.vedtak.any { hjelpestønadsvedtak -> erLøpende(stønad = hjelpestønad, vedtak = hjelpestønadsvedtak) }
            }
        return if (harLøpendeHjelpestønad) setOf(InfotrygdblokkeringForMigrering.HAR_LØPENDE_HJELPESTØNAD) else emptySet()
    }

    /** Løpende betyr at stønaden ikke er opphørt og at vedtaket ikke har tom-dato for virkningstidspunktet. */
    private fun erLøpende(
        stønad: InfotrygdStonadResponse,
        vedtak: InfotrygdVedtakResponse,
    ): Boolean = stønad.datoOpphør == null && vedtak.datoInnvTom == null
}
