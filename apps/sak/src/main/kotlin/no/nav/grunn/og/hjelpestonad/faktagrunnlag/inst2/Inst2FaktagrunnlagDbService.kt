package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import no.nav.grunn.og.hjelpestonad.faktagrunnlag.FaktagrunnlagHenting
import no.nav.grunn.og.hjelpestonad.faktagrunnlag.FaktagrunnlagHentingRepository
import no.nav.grunn.og.hjelpestonad.faktagrunnlag.Faktagrunnlagskilde
import no.nav.grunn.og.hjelpestonad.inst2.Institusjonsopphold
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.util.UUID

@Service
class Inst2FaktagrunnlagDbService(
    private val fakturagrunnlagHentingRepository: FaktagrunnlagHentingRepository,
    private val institusjonsoppholdRepository: Inst2InstitusjonsoppholdRepository,
) {
    fun hent(behandlingId: UUID): Inst2Faktagrunnlag? {
        val henting =
            fakturagrunnlagHentingRepository.findByBehandlingIdAndKilde(behandlingId, Faktagrunnlagskilde.INST2)
                ?: return null
        return Inst2Faktagrunnlag(
            hentetTidspunkt = henting.hentetTidspunkt,
            institusjonsopphold = institusjonsoppholdRepository.findByBehandlingId(behandlingId),
        )
    }

    @Transactional
    fun erstatt(
        behandlingId: UUID,
        institusjonsopphold: List<Institusjonsopphold>,
    ): Inst2Faktagrunnlag {
        slett(behandlingId)
        val henting =
            fakturagrunnlagHentingRepository.insert(
                FaktagrunnlagHenting(behandlingId = behandlingId, kilde = Faktagrunnlagskilde.INST2),
            )
        return Inst2Faktagrunnlag(
            hentetTidspunkt = henting.hentetTidspunkt,
            institusjonsopphold =
                institusjonsoppholdRepository.insertAll(
                    institusjonsopphold.map { it.tilInst2Institusjonsopphold(behandlingId) },
                ),
        )
    }

    private fun slett(behandlingId: UUID) {
        fakturagrunnlagHentingRepository.slett(behandlingId, Faktagrunnlagskilde.INST2)
        institusjonsoppholdRepository.slettForBehandling(behandlingId)
    }
}
