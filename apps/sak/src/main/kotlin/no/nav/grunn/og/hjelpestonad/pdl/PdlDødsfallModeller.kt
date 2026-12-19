package no.nav.grunn.og.hjelpestonad.pdl

import com.fasterxml.jackson.annotation.JsonProperty
import java.time.LocalDate

data class PdlResponseHentDødsfall(
    val data: HentDødsfallData?,
    val errors: List<PdlError>? = null,
)

data class HentDødsfallData(
    val hentPerson: PersonMedDødsfall?,
)

data class PersonMedDødsfall(
    @JsonProperty("doedsfall")
    val dødsfall: List<Dødsfall> = emptyList(),
)

data class Dødsfall(
    @JsonProperty("doedsdato")
    val dødsdato: LocalDate? = null,
)
