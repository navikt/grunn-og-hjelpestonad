package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import java.time.LocalDate
import java.time.LocalDateTime

/**
 * `hentetTidspunkt == null` betyr at grunnlaget ikke er hentet fra inst2, enten fordi inst2 feilet
 * da behandlingen ble opprettet, eller fordi behandlingen er eldre enn integrasjonen.
 * Tom liste med `hentetTidspunkt` betyr at personen ikke har institusjonsopphold.
 */
data class InstitusjonsoppholdFaktagrunnlagResponse(
    val hentetTidspunkt: LocalDateTime?,
    val institusjonsopphold: List<InstitusjonsoppholdResponse>,
)

data class InstitusjonsoppholdResponse(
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

/** inst2 sorterer ikke. Nyeste opphold først. */
fun Inst2Faktagrunnlag?.tilInstitusjonsoppholdFaktagrunnlagResponse(): InstitusjonsoppholdFaktagrunnlagResponse =
    InstitusjonsoppholdFaktagrunnlagResponse(
        hentetTidspunkt = this?.hentetTidspunkt,
        institusjonsopphold =
            this
                ?.institusjonsopphold
                .orEmpty()
                .sortedWith(compareByDescending<Inst2Institusjonsopphold> { it.startdato }.thenByDescending { it.oppholdId })
                .map { it.tilInstitusjonsoppholdResponse() },
    )

private fun Inst2Institusjonsopphold.tilInstitusjonsoppholdResponse() =
    InstitusjonsoppholdResponse(
        oppholdId = oppholdId,
        institusjonstype = institusjonstype,
        kategori = kategori,
        varighet = varighet,
        startdato = startdato,
        faktiskSluttdato = faktiskSluttdato,
        forventetSluttdato = forventetSluttdato,
        forventetGjenopptagelsesdato = forventetGjenopptagelsesdato,
        tilleggsinformasjon = tilleggsinformasjon,
        kilde = kilde,
        endringstidspunkt = endringstidspunkt,
    )
