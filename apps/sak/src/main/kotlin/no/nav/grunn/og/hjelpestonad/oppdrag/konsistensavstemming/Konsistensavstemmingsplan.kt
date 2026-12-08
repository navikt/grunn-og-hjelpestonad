package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpFagsystem
import java.time.LocalDateTime
import java.util.UUID

data class Konsistensavstemmingsplan(
    val transaksjonId: UUID,
    val avstemmingstidspunkt: LocalDateTime,
    val behandlingIderPerBatch: Map<Int, List<UUID>>,
) {
    init {
        check(behandlingIderPerBatch.isNotEmpty()) { "Konsistensavstemmingsplan kan ikke være tom" }
    }

    internal fun lagBatch(
        batchnummer: Int,
    ): KonsistensavstemmingBatchData? =
        behandlingIderPerBatch[batchnummer]?.let { behandlingIder ->
            KonsistensavstemmingBatchData(
                transaksjonId = transaksjonId,
                avstemmingstidspunkt = avstemmingstidspunkt,
                batchnummer = batchnummer,
                behandlingIder = behandlingIder,
            )
        }

    internal fun tomForespørsel() = KonsistensavstemmingRequest(GrunnOgHjelpFagsystem.IT28.kode, emptyList(), avstemmingstidspunkt)

    internal fun tilAvsluttData() = KonsistensavstemmingAvsluttData(transaksjonId, avstemmingstidspunkt)
}
