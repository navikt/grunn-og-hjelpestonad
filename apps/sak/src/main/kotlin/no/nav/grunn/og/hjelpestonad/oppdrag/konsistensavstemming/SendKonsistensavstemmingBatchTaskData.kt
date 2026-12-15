package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

data class SendKonsistensavstemmingBatchTaskData(
    val konsistensavstemmingRequest: KonsistensavstemmingRequest,
    val batch: KonsistensavstemmingBatchData,
)
