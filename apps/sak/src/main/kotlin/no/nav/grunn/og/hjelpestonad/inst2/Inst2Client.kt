package no.nav.grunn.og.hjelpestonad.inst2

import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.infrastruktur.http.kallEksternTjeneste
import no.nav.grunn.og.hjelpestonad.texas.TexasClient
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.stereotype.Service
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

/**
 * Klient mot inst2 (team-rocket), som gir institusjonsopphold for én person.
 *
 * Bruker maskintoken, fordi inst2 avviser OBO-token.
 */
@Service
class Inst2Client(
    restClientBuilder: RestClient.Builder,
    private val texasClient: TexasClient,
    @Value("\${integrasjoner.inst2.url}")
    url: String,
    @Value("\${integrasjoner.inst2.scope}")
    private val scope: String,
) {
    private val restClient = restClientBuilder.clone().baseUrl(url).build()

    fun hentInstitusjonsopphold(personident: String): List<Institusjonsopphold> {
        val maskinToken = texasClient.hentMaskinToken(targetAudience = scope)

        return kallEksternTjeneste(tjeneste = TJENESTENAVN, formål = "Henting av institusjonsopphold") {
            val institusjonsoppholdSvar: List<Institusjonsopphold>? =
                restClient
                    .post()
                    .uri(SOEK_PATH)
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers { headers ->
                        headers.setBearerAuth(maskinToken)
                        headers.set(NAV_FORMAAL_HEADER, NAV_FORMAAL_VERDI)
                        headers.set(NAV_CONSUMER_ID_HEADER, NAV_CONSUMER_ID_VERDI)
                    }.body(InstitusjonsoppholdSoekRequest(personident = personident))
                    .retrieve()
                    .body<List<Institusjonsopphold>>()

            institusjonsoppholdSvar
                ?: throw Feil("Henting av institusjonsopphold feilet med tomt svar", HttpStatus.BAD_GATEWAY)
        }
    }

    private data class InstitusjonsoppholdSoekRequest(
        val personident: String,
    )

    companion object {
        private const val TJENESTENAVN = "inst2"
        private const val SOEK_PATH = "/api/v1/person/institusjonsopphold/soek"
        private const val NAV_FORMAAL_HEADER = "Nav-Formaal"
        private const val NAV_FORMAAL_VERDI = "GrunnOgHjelp"
        private const val NAV_CONSUMER_ID_HEADER = "Nav-Consumer-Id"
        private const val NAV_CONSUMER_ID_VERDI = "grunn-og-hjelpestonad"
    }
}
