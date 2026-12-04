package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.infotrygd.InfotrygdClient
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.StonaderRequest
import org.springframework.stereotype.Service

/**
 * Henter ferske stønader fra Infotrygd og validerer dem for migrering. Tekniske feil og tilgangsavslag fra Infotrygd
 * propagerer og blir aldri en faglig blokkering.
 */
@Service
class MigreringInfotrygdValideringService(
    private val infotrygdClient: InfotrygdClient,
) {
    fun validerInfotrygdForMigrering(personident: String): Set<InfotrygdblokkeringForMigrering> {
        val grunnstønader =
            infotrygdClient.hentStønader(personident = personident, stønadstype = StonaderRequest.Stønadstype.GRUNNSTØNAD).stønader
        val hjelpestønader =
            infotrygdClient.hentStønader(personident = personident, stønadstype = StonaderRequest.Stønadstype.HJELPESTØNAD).stønader
        return MigreringInfotrygdValidering.valider(grunnstønader = grunnstønader, hjelpestønader = hjelpestønader)
    }
}
