package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import no.nav.familie.felles.utbetalingsgenerator.domain.Utbetalingsoppdrag
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragResultat
import no.nav.grunn.og.hjelpestonad.oppdrag.OppdragStatus
import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import java.time.LocalDate
import java.util.UUID

fun lagKonsistensavstemmingsoppdrag(
    sisteOppdragResultat: OppdragResultat,
    kildeOppdragPerBehandlingId: Map<UUID, OppdragResultat>,
    aktivPersonident: String,
    avstemmingsdato: LocalDate,
): Utbetalingsoppdrag {
    check(sisteOppdragResultat.status in OppdragStatus.FERDIG) {
        "Uavklart oppdragsstatus for behandling=${sisteOppdragResultat.behandlingId}"
    }
    val utbetalingsandelerTilAvstemming = sisteOppdragResultat.andeler.filter { (it.tom == null || !it.tom.isBefore(avstemmingsdato)) && it.beløp != 0 }
    check(utbetalingsandelerTilAvstemming.isNotEmpty()) {
        "Planlagt oppdrag mangler andeler til konsistensavstemming for behandling=${sisteOppdragResultat.behandlingId}"
    }

    val kontrollerteKildeOppdragPerBehandlingId =
        hentOgKontrollerKildeOppdrag(
            utbetalingsandelerTilAvstemming = utbetalingsandelerTilAvstemming,
            kildeOppdragPerBehandlingId = kildeOppdragPerBehandlingId,
            fagsakId = sisteOppdragResultat.fagsakId,
        )

    return sisteOppdragResultat.utbetalingsoppdrag.copy(
        aktoer = aktivPersonident,
        utbetalingsperiode =
            utbetalingsandelerTilAvstemming.sortedBy { it.periodeId }.map { utbetalingsandel ->
                val kildeOppdragResultat = kontrollerteKildeOppdragPerBehandlingId.getValue(utbetalingsandel.kildeBehandlingId)
                val kildeperiode =
                    kildeOppdragResultat.utbetalingsoppdrag.utbetalingsperiode.single { it.periodeId == utbetalingsandel.periodeId }
                kildeperiode.copy(
                    opphør = null,
                    vedtakdatoFom = utbetalingsandel.fom,
                    vedtakdatoTom = utbetalingsandel.tom,
                    sats = utbetalingsandel.beløp.toBigDecimal(),
                    utbetalesTil = aktivPersonident,
                )
            },
    )
}

private fun hentOgKontrollerKildeOppdrag(
    utbetalingsandelerTilAvstemming: List<Utbetalingsandel>,
    kildeOppdragPerBehandlingId: Map<UUID, OppdragResultat>,
    fagsakId: UUID,
): Map<UUID, OppdragResultat> =
    utbetalingsandelerTilAvstemming.map { it.kildeBehandlingId }.distinct().associateWith { kildeBehandlingId ->
        val kildeOppdragResultat =
            checkNotNull(kildeOppdragPerBehandlingId[kildeBehandlingId]) {
                "Mangler kildeoppdrag for behandling=$kildeBehandlingId"
            }
        check(kildeOppdragResultat.fagsakId == fagsakId && kildeOppdragResultat.status == OppdragStatus.KVITTERT_OK) {
            "Kildeoppdrag er ikke kvittert OK på samme fagsak for behandling=$kildeBehandlingId"
        }
        kildeOppdragResultat
    }
