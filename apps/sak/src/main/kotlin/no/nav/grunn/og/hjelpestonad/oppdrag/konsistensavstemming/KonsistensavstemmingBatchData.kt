package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import java.time.LocalDateTime
import java.util.UUID

data class KonsistensavstemmingBatchData(
    val transaksjonId: UUID,
    val avstemmingstidspunkt: LocalDateTime,
    val batchnummer: Int = 1,
    val behandlingIder: List<UUID>,
) {
    internal fun tilAvsluttData() = KonsistensavstemmingAvsluttData(transaksjonId, avstemmingstidspunkt)
}
