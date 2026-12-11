package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

data class KonsistensavstemmingSendingData(
    val konsistensavstemmingRequest: KonsistensavstemmingRequest,
    val batch: KonsistensavstemmingBatchData,
)
