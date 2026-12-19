package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import java.util.UUID

data class KonsistensavstemmingBatchTaskData(
    val transaksjonId: UUID,
    val batchnummer: Int,
)
