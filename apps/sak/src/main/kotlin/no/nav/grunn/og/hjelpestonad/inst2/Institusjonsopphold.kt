package no.nav.grunn.og.hjelpestonad.inst2

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.LocalDate
import java.time.LocalDateTime

/**
 * Kodefeltene er String, ikke enum, fordi eldre data kan ha koder som ikke finnes i dag.
 * Feltene er begrenset til det appen bruker (dataminimering).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
data class Institusjonsopphold(
    val oppholdId: Long,
    val institusjonstype: String?,
    val kategori: String?,
    val varighet: String?,
    val startdato: LocalDate,
    val faktiskSluttdato: LocalDate?,
    val forventetSluttdato: LocalDate?,
    val forventetGjenopptagelsesdato: LocalDate?,
    val tilleggsinformasjon: String?,
    val kilde: String,
    val endringstidspunkt: LocalDateTime?,
)
