package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.behandling.BehandlingStatus
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingSteg
import no.nav.grunn.og.hjelpestonad.felles.UgyldigInput
import no.nav.grunn.og.hjelpestonad.oppdrag.tilUtbetalingsbeløp
import no.nav.grunn.og.hjelpestonad.tilkjentytelse.AndelTilkjentYtelse
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Hjemmelbokstav
import no.nav.grunn.og.hjelpestonad.vilkår.ekstrautgifter.Sats
import java.time.YearMonth
import java.util.UUID

/** Grunnlaget saksbehandler taster inn. Bare personident er påkrevd. Feltene følger rekkefølgen i behandlingen. */
data class ManuellMigreringRequest(
    val personident: String,
    val diagnosekode: String? = null,
    val sats: Sats? = null,
    val trygdetidIÅr: Int? = null,
    val hjemmelbokstav: Hjemmelbokstav? = null,
)

internal val ManuellMigreringRequest.harDiagnosekode: Boolean get() = !diagnosekode.isNullOrBlank()

data class ManuellMigreringResponse(
    val fagsakPersonId: UUID,
    val behandlingId: UUID,
    val behandlingStatus: BehandlingStatus,
    val gjeldendeSteg: BehandlingSteg,
)

/**
 * Feltene må fylles ut i samme rekkefølge som stegene i behandlingen: diagnose før sats, trygdetid og hjemmelbokstav.
 * Sats og hjemmelbokstav hører til samme ekstrautgift og må fylles ut sammen. Ren funksjon (jf. ADR-0008).
 */
fun validerRekkefølge(request: ManuellMigreringRequest) {
    val harSatsOgTrygdetidsfelt = request.sats != null || request.trygdetidIÅr != null || request.hjemmelbokstav != null
    if (harSatsOgTrygdetidsfelt && !request.harDiagnosekode) {
        throw UgyldigInput("Fyll ut diagnose før sats, trygdetid og hjemmelbokstav.")
    }
    if ((request.sats == null) != (request.hjemmelbokstav == null)) {
        throw UgyldigInput("Sats og hjemmelbokstav må fylles ut sammen.")
    }
}

/** Om en andel gjelder [måned] og gir et utbetalingsbeløp over 0 kr etter avrundingen i Oppdrag. */
fun harUtbetalingIMåned(
    andelerTilkjentYtelse: Collection<AndelTilkjentYtelse>,
    måned: YearMonth,
): Boolean =
    andelerTilkjentYtelse.any { andel ->
        val gjelderMåned = YearMonth.from(andel.fom) <= måned && (andel.tom == null || YearMonth.from(andel.tom) >= måned)
        gjelderMåned && tilUtbetalingsbeløp(andel.beløp) > 0
    }
