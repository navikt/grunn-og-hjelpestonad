package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import no.nav.grunn.og.hjelpestonad.inst2.Institusjonsopphold
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

data class Inst2Faktagrunnlag(
    val hentetTidspunkt: LocalDateTime,
    val institusjonsopphold: List<Inst2Institusjonsopphold>,
)

@Table("faktagrunnlag_inst2_institusjonsopphold")
data class Inst2Institusjonsopphold(
    @Id
    val id: UUID = UUID.randomUUID(),
    val behandlingId: UUID,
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

fun Institusjonsopphold.tilInst2Institusjonsopphold(behandlingId: UUID): Inst2Institusjonsopphold =
    Inst2Institusjonsopphold(
        behandlingId = behandlingId,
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
