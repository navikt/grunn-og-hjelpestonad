package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.fagsak.validerErPersonident
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.springframework.stereotype.Service

@Service
class MigreringValideringService(
    private val tilgangService: TilgangService,
    private val migreringPersonValideringService: MigreringPersonValideringService,
) {
    fun validerMigrering(personident: String): MigreringValideringResponse {
        validerErPersonident(personident)
        tilgangService.validerTilgangTilPerson(personident)

        val personopplysningerForMigreringValideringResultat = migreringPersonValideringService.validerPersonForMigrering(personident)
        return MigreringValideringResponse(
            blokkeringer =
                personopplysningerForMigreringValideringResultat.blokkeringer.map { personblokkeringForMigrering ->
                    when (personblokkeringForMigrering) {
                        PersonblokkeringForMigrering.DØD -> MigreringBlokkering.DØD
                        PersonblokkeringForMigrering.FALSK_IDENTITET -> MigreringBlokkering.FALSK_IDENTITET
                    }
                },
        )
    }
}
