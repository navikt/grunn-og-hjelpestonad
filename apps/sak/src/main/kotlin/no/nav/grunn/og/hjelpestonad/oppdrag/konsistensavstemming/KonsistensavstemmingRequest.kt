package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import java.time.LocalDateTime

data class KonsistensavstemmingRequest(
    val fagsystem: String,
    val utbetalingsoppdrag: List<Utbetalingsoppdrag>,
    val avstemmingstidspunkt: LocalDateTime,
)
