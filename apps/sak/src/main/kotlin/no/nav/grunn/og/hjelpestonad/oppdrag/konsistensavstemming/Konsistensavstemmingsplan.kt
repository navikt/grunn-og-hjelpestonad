package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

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
}
