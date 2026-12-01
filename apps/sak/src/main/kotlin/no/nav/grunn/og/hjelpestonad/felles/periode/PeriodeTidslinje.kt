package no.nav.grunn.og.hjelpestonad.felles.periode

import no.nav.familie.tidslinje.Periode
import no.nav.familie.tidslinje.Tidslinje
import no.nav.familie.tidslinje.filtrerIkkeNull
import no.nav.familie.tidslinje.tilTidslinje
import no.nav.familie.tidslinje.utvidelser.kombinerMed
import no.nav.familie.tidslinje.utvidelser.tilPerioder
import java.util.UUID

fun <T : PeriodeMedBegrunnelse<T>> List<T>.tilTidslinje(): Tidslinje<T> = map { it.tilPeriode() }.tilTidslinje()

fun <T> tomTidslinje(): Tidslinje<T> = emptyList<Periode<T>>().tilTidslinje()

/**
 * Legger [nyEllerEndretPeriode] inn og forkorter eller deler perioder på samme tidslinje som overlapper.
 * En forkortet eller delt periode får ny id og regnes som endret i behandlingen den nye perioden hører til.
 * Perioder som ikke blir berørt, beholder id og behandlingen de sist ble endret i.
 */
fun <T : PeriodeMedBegrunnelse<T>> List<T>.medNyPeriode(nyEllerEndretPeriode: T): List<T> {
    val nyTidslinje = nyEllerEndretPeriode.tilPeriode().tilTidslinje()
    val gjeldendeBehandlingId = nyEllerEndretPeriode.behandlingId

    val tidslinjer = filterNot { it.id == nyEllerEndretPeriode.id }.groupBy { it.tidslinjenøkkel() }
    val tidslinjeMedNyPeriode =
        tidslinjer[nyEllerEndretPeriode.tidslinjenøkkel()]?.forkortetAv(nyTidslinje)?.map {
            val urørt = it.fom == it.verdi.fraOgMedDato && it.tom == it.verdi.tilOgMedDato
            if (urørt) {
                it.verdi
            } else {
                it.verdi
                    .kopierMedTidsrom(id = UUID.randomUUID(), fraOgMedDato = it.fom, tilOgMedDato = it.tom)
                    .medSistEndretIBehandling(gjeldendeBehandlingId)
            }
        } ?: emptyList()

    val uendredeTidslinjer = tidslinjer.filterKeys { it != nyEllerEndretPeriode.tidslinjenøkkel() }
    return uendredeTidslinjer.values.flatten() + tidslinjeMedNyPeriode + nyEllerEndretPeriode
}

fun <T : PeriodeMedBegrunnelse<T>, N> List<T>.forkortetAv(nyTidslinje: Tidslinje<N>): List<Periode<T>> =
    nyTidslinje
        .kombinerMed(tilTidslinje()) { ny, lagret -> if (ny != null) null else lagret }
        .tilPerioder()
        .filtrerIkkeNull()
