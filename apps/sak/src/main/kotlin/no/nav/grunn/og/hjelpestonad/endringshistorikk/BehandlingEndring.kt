package no.nav.grunn.og.hjelpestonad.endringshistorikk

import no.nav.grunn.og.hjelpestonad.beslutter.ÅrsakUnderkjent
import no.nav.grunn.og.hjelpestonad.felles.sikkerhet.SikkerhetContext
import no.nav.grunn.og.hjelpestonad.felles.sporbar.SporbarUtils
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Column
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDateTime
import java.util.UUID

enum class EndringType {
    BEHANDLING_OPPRETTET,
    SENDT_TIL_BESLUTTER,
    VILKÅR_VURDERING_OPPRETTET,
    VILKÅR_VURDERING_OPPDATERT,
    VILKÅR_VURDERING_SLETTET,
    VILKÅR_VURDERING_FULLFØRT,
    INNGANGSVILKÅR_VURDERING_FULLFØRT,
    SATS_OG_TRYGDETID_FULLFØRT,
    VEDTAK_LAGRET,
    ÅRSAK_LAGRET,
    ÅRSAK_OPPDATERT,
    BESLUTTER_GODKJENT,
    BESLUTTER_UNDERKJENT,
    BEHANDLING_HENLAGT,
    TRYGDETID_OPPRETTET,
    TRYGDETID_OPPDATERT,
    TRYGDETID_SLETTET,
    MIGRERT,
}

@Table("behandling_endring")
data class BehandlingEndring(
    @Id
    val id: UUID = UUID.randomUUID(),
    val behandlingId: UUID,
    @Column("endring_type")
    val endringType: EndringType,
    @Column("utfort_av")
    val utførtAv: String = SikkerhetContext.hentSaksbehandlerEllerSystembruker(),
    @Column("utfort_tid")
    val utførtTid: LocalDateTime = SporbarUtils.now(),
    val detaljer: String? = null,
    @Column("arsak_underkjent")
    val årsakUnderkjent: ÅrsakUnderkjent? = null,
    @Column("begrunnelse_underkjent")
    val begrunnelseUnderkjent: String? = null,
)
