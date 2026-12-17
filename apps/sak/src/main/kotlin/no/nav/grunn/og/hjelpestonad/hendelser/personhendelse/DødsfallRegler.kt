package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import no.nav.grunn.og.hjelpestonad.oppdrag.Utbetalingsandel
import java.time.LocalDate
import java.time.YearMonth

/** Regler for når et dødsfall gir vurder konsekvens-oppgave, se ADR-0024. */
object DødsfallRegler {
    /**
     * Ytelsen skal ikke utbetales etter måneden personen døde. Det er utbetaling etter dødsmåneden når minst én andel
     * varer til første dag i måneden etter dødsmåneden eller senere. En andel uten til og med-dato varer etter dødsmåneden.
     */
    fun harUtbetalingEtterDødsmåneden(
        utbetalingsandelerFraSisteIverksatteBehandling: List<Utbetalingsandel>,
        dødsdato: LocalDate,
    ): Boolean {
        val førsteDagEtterDødsmåneden = YearMonth.from(dødsdato).plusMonths(1).atDay(1)
        return utbetalingsandelerFraSisteIverksatteBehandling.any { utbetalingsandel ->
            val tilOgMed = utbetalingsandel.tom
            tilOgMed == null || !tilOgMed.isBefore(førsteDagEtterDødsmåneden)
        }
    }
}
