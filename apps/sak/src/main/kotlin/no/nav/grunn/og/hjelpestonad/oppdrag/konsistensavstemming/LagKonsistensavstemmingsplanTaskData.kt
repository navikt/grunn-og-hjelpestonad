package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import java.time.LocalDateTime
import java.util.UUID

data class LagKonsistensavstemmingsplanTaskData(
    val transaksjonId: UUID,
    val avstemmingstidspunkt: LocalDateTime,
)
