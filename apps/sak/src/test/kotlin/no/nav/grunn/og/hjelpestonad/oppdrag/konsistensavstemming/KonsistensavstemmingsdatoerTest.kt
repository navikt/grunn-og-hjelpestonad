package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class KonsistensavstemmingsdatoerTest {
    @Test
    fun `avstemmingsdatoer må være definert mer enn 60 dager frem i tid`() {
        val påminnelsesgrense = LocalDate.now(ZoneId.of("Europe/Oslo")).plusDays(60)
        val sisteAvstemmingsdato = konsistensavstemmingsdatoer.last()

        assertThat(sisteAvstemmingsdato)
            .withFailMessage("Legg inn og deploy nye konsistensavstemmingsdatoer før siste kjøring $sisteAvstemmingsdato fullføres")
            .isAfter(påminnelsesgrense)
    }

    @Test
    fun `nye og endrede datoer velges fra gjeldende liste uten å kreve den fullførte datoen i listen`() {
        val fullførtDato = LocalDate.of(2027, 11, 23)
        val endretDato = LocalDate.of(2027, 12, 2)
        val nyDato = LocalDate.of(2028, 1, 6)
        assertThat(finnNesteKonsistensavstemmingsdato(fullførtDato, listOf(endretDato, nyDato))).isEqualTo(endretDato)
        assertThat(finnNesteKonsistensavstemmingsdato(endretDato, listOf(endretDato, nyDato))).isEqualTo(nyDato)
        assertThat(finnNesteKonsistensavstemmingsdato(nyDato, listOf(endretDato, nyDato))).isNull()
    }

    @Test
    fun `triggertiden er klokken 22 i Oslo både vinter og sommer`() {
        assertThat(konsistensavstemmingTriggerTid(LocalDate.of(2027, 1, 7))).isEqualTo(Instant.parse("2027-01-07T21:00:00Z"))
        assertThat(konsistensavstemmingTriggerTid(LocalDate.of(2027, 7, 1))).isEqualTo(Instant.parse("2027-07-01T20:00:00Z"))
    }

    @Test
    fun `datolisten inneholder de tolv avtalte datoene for 2027`() {
        assertThat(konsistensavstemmingsdatoer.map(LocalDate::toString)).containsExactly(
            "2027-01-07",
            "2027-02-02",
            "2027-03-02",
            "2027-04-01",
            "2027-04-26",
            "2027-05-28",
            "2027-07-01",
            "2027-08-03",
            "2027-09-01",
            "2027-10-01",
            "2027-11-02",
            "2027-11-23",
        )
    }

    @Test
    fun `tomme datoer duplikater og usorterte datoer avvises`() {
        val førsteDato = LocalDate.of(2027, 1, 7)
        val andreDato = LocalDate.of(2027, 2, 2)
        listOf(emptyList(), listOf(førsteDato, førsteDato), listOf(andreDato, førsteDato)).forEach { ugyldigeDatoer ->
            assertThatThrownBy { validerKonsistensavstemmingsdatoer(ugyldigeDatoer) }.isInstanceOf(IllegalStateException::class.java)
        }
    }
}
