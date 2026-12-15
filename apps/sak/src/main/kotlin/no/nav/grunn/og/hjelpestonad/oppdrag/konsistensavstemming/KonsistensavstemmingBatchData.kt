package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import java.util.UUID

data class KonsistensavstemmingBatchData(
    val transaksjonId: UUID,
    val batchnummer: Int,
)
