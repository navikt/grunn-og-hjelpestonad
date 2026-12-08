package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.fagsak.validerErPersonident
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service

/**
 * Samler kontrollene for migrering. Tilgangen til personen sjekkes før alle oppslag, og alle kontrollene kjøres
 * selv om en av dem blokkerer. PDL-kontrollen slås av i dev, fordi PDL i dev ikke har personene fra Infotrygd i dev.
 * Er den slått av i prod, feiler valideringen i stedet for å svare uten PDL-kontroll.
 */
@Service
class MigreringValideringService(
    private val tilgangService: TilgangService,
    private val migreringPersonValideringService: MigreringPersonValideringService,
    private val migreringInfotrygdValideringService: MigreringInfotrygdValideringService,
    @Value("\${migrering.pdl-kontroll.aktivert}")
    private val pdlKontrollForMigreringAktivert: Boolean,
    @Value("\${nais.miljo}")
    private val naisMiljø: String,
) {
    private val logger = LoggerFactory.getLogger(MigreringValideringService::class.java)

    fun validerMigrering(personident: String): MigreringValideringResponse {
        validerErPersonident(personident)
        tilgangService.validerTilgangTilPerson(personident)
        validerAtPdlKontrollenIkkeErSlåttAvIProd()

        val infotrygdblokkeringer =
            migreringInfotrygdValideringService
                .validerInfotrygdForMigrering(personident)
                .map { infotrygdblokkeringForMigrering -> infotrygdblokkeringForMigrering.tilMigreringBlokkering() }
        val personblokkeringer = hentPersonblokkeringer(personident)
        return MigreringValideringResponse(blokkeringer = personblokkeringer + infotrygdblokkeringer)
    }

    private fun validerAtPdlKontrollenIkkeErSlåttAvIProd() {
        if (!pdlKontrollForMigreringAktivert && naisMiljø == PROD_MILJØ) {
            logger.error("PDL-kontrollen for migrering er slått av i prod")
            throw Feil("PDL-kontrollen for migrering er slått av i prod", HttpStatus.INTERNAL_SERVER_ERROR)
        }
    }

    private fun hentPersonblokkeringer(personident: String): List<MigreringBlokkering> {
        if (!pdlKontrollForMigreringAktivert) {
            logger.info("PDL-kontrollen for migrering er slått av i dette miljøet")
            return emptyList()
        }
        return migreringPersonValideringService
            .validerPersonForMigrering(personident)
            .blokkeringer
            .map { personblokkeringForMigrering -> personblokkeringForMigrering.tilMigreringBlokkering() }
    }

    private fun PersonblokkeringForMigrering.tilMigreringBlokkering(): MigreringBlokkering =
        when (this) {
            PersonblokkeringForMigrering.DØD -> MigreringBlokkering.DØD
            PersonblokkeringForMigrering.FALSK_IDENTITET -> MigreringBlokkering.FALSK_IDENTITET
        }

    private fun InfotrygdblokkeringForMigrering.tilMigreringBlokkering(): MigreringBlokkering =
        when (this) {
            InfotrygdblokkeringForMigrering.INGEN_GRUNNSTØNAD -> MigreringBlokkering.INGEN_GRUNNSTØNAD
            InfotrygdblokkeringForMigrering.FLERE_VEDTAK -> MigreringBlokkering.FLERE_VEDTAK
            InfotrygdblokkeringForMigrering.IKKE_FØRSTEGANGSVEDTAK -> MigreringBlokkering.IKKE_FØRSTEGANGSVEDTAK
            InfotrygdblokkeringForMigrering.IKKE_LØPENDE -> MigreringBlokkering.IKKE_LØPENDE
            InfotrygdblokkeringForMigrering.HAR_LØPENDE_HJELPESTØNAD -> MigreringBlokkering.HAR_LØPENDE_HJELPESTØNAD
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_HJEMMEL -> MigreringBlokkering.MANGLENDE_GODKJENT_HJEMMEL
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_SATS -> MigreringBlokkering.MANGLENDE_GODKJENT_SATS
            InfotrygdblokkeringForMigrering.MANGLENDE_TRYGDETID -> MigreringBlokkering.MANGLENDE_TRYGDETID
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_DIAGNOSE -> MigreringBlokkering.MANGLENDE_GODKJENT_DIAGNOSE
        }

    companion object {
        private const val PROD_MILJØ = "prod"
    }
}
