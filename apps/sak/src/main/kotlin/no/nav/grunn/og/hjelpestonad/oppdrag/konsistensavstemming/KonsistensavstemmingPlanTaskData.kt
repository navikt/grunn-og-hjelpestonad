package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import java.time.LocalDateTime
import java.util.UUID

data class KonsistensavstemmingPlanTaskData(
    val transaksjonId: UUID,
    val avstemmingstidspunkt: LocalDateTime,
)
