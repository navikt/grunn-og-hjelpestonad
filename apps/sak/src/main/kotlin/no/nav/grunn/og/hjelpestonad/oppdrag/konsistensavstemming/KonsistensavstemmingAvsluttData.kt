package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import no.nav.grunn.og.hjelpestonad.oppdrag.GrunnOgHjelpFagsystem
import java.time.LocalDateTime
import java.util.UUID

data class KonsistensavstemmingAvsluttData(
    val transaksjonId: UUID,
    val avstemmingstidspunkt: LocalDateTime,
) {
    internal fun tomForespørsel() = KonsistensavstemmingRequest(GrunnOgHjelpFagsystem.IT28.kode, emptyList(), avstemmingstidspunkt)
}
