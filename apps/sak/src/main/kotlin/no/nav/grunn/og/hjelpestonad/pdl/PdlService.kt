package no.nav.grunn.og.hjelpestonad.pdl

import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonService
import no.nav.grunn.og.hjelpestonad.felles.sikkerhet.SikkerhetContext
import org.apache.commons.lang3.StringUtils
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.UUID

@Service
class PdlService(
    private val pdlClient: PdlClient,
    private val fagsakPersonService: FagsakPersonService,
) {
    private val logger = LoggerFactory.getLogger(PdlService::class.java)

    fun hentPersonMedFagsakPersonId(fagsakPersonId: UUID): PersonResponse? {
        val ident = fagsakPersonService.hentAktivIdent(fagsakPersonId)
        return hentPersonFraPdl(ident)
    }

    fun hentPersonMedPersonIdent(personident: String?): PersonResponse? {
        if (personident == null) throw PdlException("Personident er null, kan ikke hente navn fra PDL")
        return hentPersonFraPdl(personident)
    }

    private fun hentPersonFraPdl(personident: String): PersonResponse? {
        val request =
            PdlRequest(
                query = graphqlQuery("/pdl/hent_navn_og_foedselsdato.graphql"),
                variables = mapOf("ident" to personident),
            )
        val data: HentPersonData =
            if (SikkerhetContext.erMaskinTilMaskinToken()) {
                pdlClient.hentPersonDataMaskinToken(
                    request = request,
                ) ?: throw PdlException("Fant ingen person i PDL for ident")
            } else {
                pdlClient.hentPersonDataOBOToken(
                    request = request,
                ) ?: throw PdlException("Fant ingen person i PDL for ident")
            }
        val hentPerson =
            data.hentPerson
                ?: throw PdlException("Fant ingen person i PDL")
        val navnListe = hentPerson.navn
        if (navnListe.isEmpty()) {
            logger.warn("Personen har ingen navn registrert i PDL")
            return null
        }
        val fødselsdato = hentPerson.foedselsdato
        if (fødselsdato.isEmpty()) {
            logger.warn("Personen har ingen fødselsdato registrert i PDL")
            return null
        }

        return PersonResponse(navnListe.first(), fødselsdato.first().foedselsdato)
    }

    fun hentFaktagrunnlag(personident: String): PersonFaktagrunnlag {
        val request =
            PdlRequest(
                query = graphqlQuery("/pdl/hent_faktagrunnlag.graphql"),
                variables = mapOf("ident" to personident),
            )
        return pdlClient.hentFaktagrunnlag(request) ?: throw PdlException("Fant ingen person i PDL")
    }

    fun hentFalskIdentitetOgDødsfallForMigrering(personident: String): PersonopplysningerForMigrering {
        val pdlRequest =
            PdlRequest(
                query = graphqlQuery("/pdl/hent_falsk_identitet_og_doedsfall.graphql"),
                variables = mapOf("ident" to personident),
            )
        val personopplysningerForMigrering =
            if (SikkerhetContext.erMaskinTilMaskinToken()) {
                pdlClient.hentFalskIdentitetOgDødsfallMaskinToken(pdlRequest)
            } else {
                pdlClient.hentFalskIdentitetOgDødsfallOBOToken(pdlRequest)
            }
        return personopplysningerForMigrering ?: throw PdlException("Fant ingen person i PDL")
    }

    fun hentGjeldendeDødsfallMedMaskinToken(personident: String): List<Dødsfall> {
        val pdlRequest =
            PdlRequest(
                query = graphqlQuery("/pdl/hent_doedsfall.graphql"),
                variables = mapOf("ident" to personident),
            )
        val personMedDødsfall = pdlClient.hentDødsfallMaskinToken(pdlRequest) ?: throw PdlException("Fant ingen person i PDL")
        return personMedDødsfall.dødsfall
    }

    fun graphqlQuery(path: String) =
        PdlService::class.java
            .getResource(path)
            ?.readText()
            ?.graphqlCompatible() ?: throw PdlException("Kunne ikke lese graphql query fra path: $path")

    private fun String.graphqlCompatible(): String = StringUtils.normalizeSpace(this.replace("\n", ""))
}
