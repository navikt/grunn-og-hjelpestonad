package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

internal val OSLO_TIDSSONE: ZoneId = ZoneId.of("Europe/Oslo")

internal fun konsistensavstemmingstidspunkt(avstemmingsdato: LocalDate): LocalDateTime = avstemmingsdato.atTime(22, 0)

internal val konsistensavstemmingsdatoer =
    listOf(
        LocalDate.of(2027, 1, 7),
        LocalDate.of(2027, 2, 2),
        LocalDate.of(2027, 3, 2),
        LocalDate.of(2027, 4, 1),
        LocalDate.of(2027, 4, 26),
        LocalDate.of(2027, 5, 28),
        LocalDate.of(2027, 7, 1),
        LocalDate.of(2027, 8, 3),
        LocalDate.of(2027, 9, 1),
        LocalDate.of(2027, 10, 1),
        LocalDate.of(2027, 11, 2),
        LocalDate.of(2027, 11, 23),
    ).also(::validerKonsistensavstemmingsdatoer)

internal fun validerKonsistensavstemmingsdatoer(avstemmingsdatoer: List<LocalDate>) {
    check(avstemmingsdatoer.isNotEmpty()) { "Konsistensavstemmingsdatoer kan ikke være tomme" }
    check(avstemmingsdatoer.zipWithNext().all { it.first.isBefore(it.second) }) {
        "Konsistensavstemmingsdatoer må være unike og sortert i stigende rekkefølge"
    }
}

internal fun finnNesteKonsistensavstemmingsdato(
    fullførtAvstemmingsdato: LocalDate,
    avstemmingsdatoer: List<LocalDate> = konsistensavstemmingsdatoer,
): LocalDate? = avstemmingsdatoer.firstOrNull { it.isAfter(fullførtAvstemmingsdato) }
