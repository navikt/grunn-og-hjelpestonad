package no.nav.grunn.og.hjelpestonad.vilkår.medlemskap

import no.nav.grunn.og.hjelpestonad.felles.sporbar.Sporbar
import no.nav.grunn.og.hjelpestonad.vilkår.VilkårPeriode
import no.nav.grunn.og.hjelpestonad.vilkår.Vurdering
import org.springframework.data.annotation.Id
import org.springframework.data.relational.core.mapping.Embedded
import org.springframework.data.relational.core.mapping.Table
import java.time.LocalDate
import java.util.UUID

enum class Regelverk {
    NASJONALE_REGLER,
    EØS_FORORDNINGEN,
}

@Table("vilkar_medlemskap")
data class VilkårMedlemskap(
    @Id
    override val id: UUID = UUID.randomUUID(),
    override val behandlingId: UUID,
    override val sistEndretIBehandlingId: UUID = behandlingId,
    override val vurdering: Vurdering,
    override val begrunnelse: String = "",
    override val fraOgMedDato: LocalDate? = null,
    override val tilOgMedDato: LocalDate? = null,
    @Embedded(onEmpty = Embedded.OnEmpty.USE_EMPTY)
    override val sporbar: Sporbar = Sporbar(),
    val regelverk: Regelverk,
) : VilkårPeriode<VilkårMedlemskap> {
    override fun kopierTilBehandling(behandlingId: UUID) = copy(id = UUID.randomUUID(), behandlingId = behandlingId, sporbar = Sporbar())

    override fun medSistEndretIBehandling(behandlingId: UUID) = copy(sistEndretIBehandlingId = behandlingId)

    override fun kopierMedTidsrom(
        id: UUID,
        fraOgMedDato: LocalDate?,
        tilOgMedDato: LocalDate?,
    ) = copy(id = id, fraOgMedDato = fraOgMedDato, tilOgMedDato = tilOgMedDato)
}
