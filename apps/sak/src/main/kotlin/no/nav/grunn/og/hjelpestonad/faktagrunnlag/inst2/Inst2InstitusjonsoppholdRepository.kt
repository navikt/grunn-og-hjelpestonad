package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import no.nav.grunn.og.hjelpestonad.felles.InsertUpdateRepository
import no.nav.grunn.og.hjelpestonad.felles.RepositoryInterface
import org.springframework.data.jdbc.repository.query.Modifying
import org.springframework.data.jdbc.repository.query.Query
import org.springframework.stereotype.Repository
import java.util.UUID

@Repository
interface Inst2InstitusjonsoppholdRepository :
    RepositoryInterface<Inst2Institusjonsopphold, UUID>,
    InsertUpdateRepository<Inst2Institusjonsopphold> {
    fun findByBehandlingId(behandlingId: UUID): List<Inst2Institusjonsopphold>

    @Modifying
    @Query("DELETE FROM faktagrunnlag_inst2_institusjonsopphold WHERE behandling_id = :behandlingId")
    fun slettForBehandling(behandlingId: UUID)
}
