package no.nav.grunn.og.hjelpestonad.migrering

import no.nav.grunn.og.hjelpestonad.infotrygd.InfotrygdTestdata
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.InfotrygdEvaluering
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.InfotrygdStonadResponse
import no.nav.grunn.og.hjelpestonad.infotrygd.kontrakt.InfotrygdVedtakResponse
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.NullAndEmptySource
import org.junit.jupiter.params.provider.ValueSource
import java.time.LocalDate

class MigreringInfotrygdValideringTest {
    @Test
    fun `godkjenner ett løpende førstegangsvedtak uten hjelpestønad`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = listOf(grunnstønad(løpendeFørstegangsvedtak(vedtakId = 1L))),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @Test
    fun `blokkerer når personen ikke har grunnstønad i Infotrygd`() {
        val infotrygdblokkeringer = MigreringInfotrygdValidering.valider(grunnstønader = emptyList(), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.INGEN_GRUNNSTØNAD)
    }

    @Test
    fun `blokkerer når grunnstønaden ikke har vedtak`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad()), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.INGEN_GRUNNSTØNAD)
    }

    @Test
    fun `flere vedtak på samme grunnstønad gir bare blokkeringen for flere vedtak`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader =
                    listOf(
                        grunnstønad(
                            løpendeFørstegangsvedtak(vedtakId = 1L),
                            vedtakMedEndringer(vedtakId = 2L, endringer = listOf("S")),
                        ),
                    ),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.FLERE_VEDTAK)
    }

    @Test
    fun `ett vedtak på hver av to grunnstønader telles samlet som flere vedtak`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader =
                    listOf(
                        grunnstønad(
                            InfotrygdTestdata.vedtak(vedtakId = 1L, fom = "2015-01-01", tom = "2016-12-31"),
                            stønadId = 1L,
                            datoOpphør = LocalDate.parse("2017-01-01"),
                        ),
                        grunnstønad(løpendeFørstegangsvedtak(vedtakId = 2L), stønadId = 2L),
                    ),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.FLERE_VEDTAK)
    }

    @Test
    fun `godkjenner førstegangsvedtak som også har andre endringskoder`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = listOf(grunnstønad(vedtakMedEndringer(vedtakId = 1L, endringer = listOf("AN", "F")))),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @Test
    fun `blokkerer vedtak uten endringskoden for førstegangsvedtak`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = listOf(grunnstønad(vedtakMedEndringer(vedtakId = 1L, endringer = listOf("S")))),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.IKKE_FØRSTEGANGSVEDTAK)
    }

    @Test
    fun `blokkerer vedtak med tom-dato for virkningstidspunktet`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = listOf(grunnstønad(løpendeFørstegangsvedtak(vedtakId = 1L).copy(datoInnvTom = LocalDate.parse("2099-12-31")))),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.IKKE_LØPENDE)
    }

    @Test
    fun `blokkerer når grunnstønaden har opphørsdato selv om vedtaket mangler tom-dato`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader =
                    listOf(
                        grunnstønad(
                            løpendeFørstegangsvedtak(vedtakId = 1L),
                            datoOpphør = LocalDate.parse("2099-01-01"),
                        ),
                    ),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.IKKE_LØPENDE)
    }

    @Test
    fun `ett vedtak som verken er førstegangsvedtak eller løpende gir begge blokkeringene`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader =
                    listOf(
                        grunnstønad(
                            vedtakMedEndringer(vedtakId = 1L, endringer = listOf("S"), tom = "2021-12-31"),
                        ),
                    ),
                hjelpestønader = emptyList(),
            )

        assertThat(infotrygdblokkeringer).containsExactlyInAnyOrder(
            InfotrygdblokkeringForMigrering.IKKE_FØRSTEGANGSVEDTAK,
            InfotrygdblokkeringForMigrering.IKKE_LØPENDE,
        )
    }

    @Test
    fun `blokkerer når personen har løpende hjelpestønad`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = listOf(grunnstønad(løpendeFørstegangsvedtak(vedtakId = 1L))),
                hjelpestønader = listOf(hjelpestønad(InfotrygdTestdata.vedtak(vedtakId = 2L))),
            )

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.HAR_LØPENDE_HJELPESTØNAD)
    }

    @Test
    fun `hjelpestønad er løpende når minst ett av vedtakene mangler tom-dato`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = listOf(grunnstønad(løpendeFørstegangsvedtak(vedtakId = 1L))),
                hjelpestønader =
                    listOf(
                        hjelpestønad(
                            InfotrygdTestdata.vedtak(vedtakId = 2L, tom = "2021-12-31"),
                            InfotrygdTestdata.vedtak(vedtakId = 3L, fom = "2022-01-01"),
                        ),
                    ),
            )

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.HAR_LØPENDE_HJELPESTØNAD)
    }

    @Test
    fun `blokkerer ikke hjelpestønad som er opphørt eller der alle vedtak har tom-dato`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = listOf(grunnstønad(løpendeFørstegangsvedtak(vedtakId = 1L))),
                hjelpestønader =
                    listOf(
                        hjelpestønad(
                            InfotrygdTestdata.vedtak(vedtakId = 2L),
                            stønadId = 2L,
                            datoOpphør = LocalDate.parse("2021-01-01"),
                        ),
                        hjelpestønad(
                            InfotrygdTestdata.vedtak(vedtakId = 3L, tom = "2021-12-31"),
                            stønadId = 3L,
                        ),
                    ),
            )

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @Test
    fun `hjelpestønaden kontrolleres selv om grunnstønaden er blokkert`() {
        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(
                grunnstønader = emptyList(),
                hjelpestønader = listOf(hjelpestønad(InfotrygdTestdata.vedtak(vedtakId = 1L))),
            )

        assertThat(infotrygdblokkeringer).containsExactlyInAnyOrder(
            InfotrygdblokkeringForMigrering.INGEN_GRUNNSTØNAD,
            InfotrygdblokkeringForMigrering.HAR_LØPENDE_HJELPESTØNAD,
        )
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = [" ", "AB", "F  hjemmel", "1", "?", "A", "B", "f"])
    fun `blokkerer hjemmel som ikke er godkjent`(hjemmelbokstav: String?) {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering = InfotrygdTestdata.evaluering(diagnose1 = "K900").copy(hjemmelbokstav = hjemmelbokstav),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_HJEMMEL)
    }

    @Test
    fun `blokkerer motstridende hjemmel fra evalueringen`() {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering =
                    InfotrygdTestdata.evaluering(diagnose1 = "K900").copy(
                        hjemmelbokstav = null,
                        motstridendeFelt = setOf(InfotrygdEvaluering.MotstridendeFelt.HJEMMELBOKSTAV),
                    ),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_HJEMMEL)
    }

    @ParameterizedTest
    @ValueSource(strings = ["F", " F "])
    fun `godkjenner hjemmel F etter trimming`(hjemmelbokstav: String) {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering = InfotrygdTestdata.evaluering(diagnose1 = "K900").copy(hjemmelbokstav = hjemmelbokstav),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @Test
    fun `samler alle manglende felt når vedtaket mangler evaluering og gh-registrering`() {
        val grunnstønadsvedtak = InfotrygdTestdata.vedtak(vedtakId = 1L)

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactlyInAnyOrder(
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_HJEMMEL,
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_SATS,
            InfotrygdblokkeringForMigrering.MANGLENDE_TRYGDETID,
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_DIAGNOSE,
        )
    }

    @Test
    fun `manglende gh-registrering blokkerer sats og trygdetid`() {
        val grunnstønadsvedtak = løpendeFørstegangsvedtak(vedtakId = 1L).copy(gh = emptyList())

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactlyInAnyOrder(
            InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_SATS,
            InfotrygdblokkeringForMigrering.MANGLENDE_TRYGDETID,
        )
    }

    @Test
    fun `manglende sats i nyeste registrering blokkerer selv om eldre registrering har sats`() {
        val eldreGhRegistrering = InfotrygdTestdata.gh()
        val nyesteGhRegistrering = eldreGhRegistrering.copy(tidspunktReg = eldreGhRegistrering.tidspunktReg.plusDays(1), satsGs = null)
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(gh = listOf(nyesteGhRegistrering, eldreGhRegistrering))

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_SATS)
    }

    @Test
    fun `godkjenner sats 1 og gyldig trygdetid i nyeste registrering uavhengig av eldre verdier`() {
        val eldreGhRegistrering = InfotrygdTestdata.gh().copy(satsGs = 2L)
        val nyesteGhRegistrering =
            eldreGhRegistrering.copy(tidspunktReg = eldreGhRegistrering.tidspunktReg.plusDays(1), satsGs = 1L, trygdetid = 1L)
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(gh = listOf(nyesteGhRegistrering, eldreGhRegistrering))

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @Test
    fun `manglende sats i eldre registrering blokkerer ikke nyeste registrering`() {
        val eldreGhRegistrering = InfotrygdTestdata.gh().copy(satsGs = null)
        val nyesteGhRegistrering = eldreGhRegistrering.copy(tidspunktReg = eldreGhRegistrering.tidspunktReg.plusDays(1), satsGs = 1L)
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(gh = listOf(eldreGhRegistrering, nyesteGhRegistrering))

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(longs = [0L, 2L, 3L, 4L, 5L, 6L])
    fun `blokkerer sats som ikke er godkjent selv om eldre registrering har sats 1`(sats: Long) {
        val eldreGhRegistrering = InfotrygdTestdata.gh()
        val nyesteGhRegistrering = eldreGhRegistrering.copy(tidspunktReg = eldreGhRegistrering.tidspunktReg.plusDays(1), satsGs = sats)
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(gh = listOf(nyesteGhRegistrering, eldreGhRegistrering))

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_SATS)
    }

    @ParameterizedTest
    @ValueSource(longs = [-1L, 0L, 41L, Long.MAX_VALUE])
    fun `blokkerer trygdetid utenfor 1 til 40 i nyeste registrering`(trygdetid: Long) {
        val eldreGhRegistrering = InfotrygdTestdata.gh()
        val nyesteGhRegistrering =
            eldreGhRegistrering.copy(tidspunktReg = eldreGhRegistrering.tidspunktReg.plusDays(1), trygdetid = trygdetid)
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(gh = listOf(nyesteGhRegistrering, eldreGhRegistrering))

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_TRYGDETID)
    }

    @ParameterizedTest
    @ValueSource(longs = [1L, 20L, 40L])
    fun `godkjenner trygdetid fra 1 til 40 i nyeste registrering`(trygdetid: Long) {
        val eldreGhRegistrering = InfotrygdTestdata.gh(trygdetid = 0L)
        val nyesteGhRegistrering =
            eldreGhRegistrering.copy(tidspunktReg = eldreGhRegistrering.tidspunktReg.plusDays(1), trygdetid = trygdetid)
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(gh = listOf(eldreGhRegistrering, nyesteGhRegistrering))

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = [" ", "E109", "K90.0", "k900"])
    fun `blokkerer manglende eller ikke godkjent diagnose1 selv om diagnose2 er K900`(diagnose1: String?) {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering =
                    InfotrygdTestdata.evaluering().copy(hjemmelbokstav = "F", diagnose1 = diagnose1, diagnose2 = "K900"),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_DIAGNOSE)
    }

    @Test
    fun `motstridende diagnose1 blokkerer migrering`() {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering =
                    InfotrygdTestdata.evaluering().copy(
                        hjemmelbokstav = "F",
                        diagnose1 = null,
                        motstridendeFelt = setOf(InfotrygdEvaluering.MotstridendeFelt.DIAGNOSE_1),
                    ),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_DIAGNOSE)
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = [" ", "  \t"])
    fun `godkjenner K900 i diagnose1 når diagnose2 er null eller blank`(diagnose2: String?) {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering = InfotrygdTestdata.evaluering(diagnose1 = "K900").copy(hjemmelbokstav = "F", diagnose2 = diagnose2),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).isEmpty()
    }

    @ParameterizedTest
    @ValueSource(strings = ["K900", "E109"])
    fun `blokkerer utfylt diagnose2 selv om diagnose1 er K900`(diagnose2: String) {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering = InfotrygdTestdata.evaluering(diagnose1 = "K900").copy(hjemmelbokstav = "F", diagnose2 = diagnose2),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_DIAGNOSE)
    }

    @Test
    fun `blokkerer motstridende diagnose2 selv om verdien er null og diagnose1 er K900`() {
        val grunnstønadsvedtak =
            løpendeFørstegangsvedtak(vedtakId = 1L).copy(
                evaluering =
                    InfotrygdTestdata.evaluering(diagnose1 = "K900").copy(
                        hjemmelbokstav = "F",
                        diagnose2 = null,
                        motstridendeFelt = setOf(InfotrygdEvaluering.MotstridendeFelt.DIAGNOSE_2),
                    ),
            )

        val infotrygdblokkeringer =
            MigreringInfotrygdValidering.valider(grunnstønader = listOf(grunnstønad(grunnstønadsvedtak)), hjelpestønader = emptyList())

        assertThat(infotrygdblokkeringer).containsExactly(InfotrygdblokkeringForMigrering.MANGLENDE_GODKJENT_DIAGNOSE)
    }

    private fun grunnstønad(
        vararg vedtak: InfotrygdVedtakResponse,
        stønadId: Long = 1L,
        datoOpphør: LocalDate? = null,
    ): InfotrygdStonadResponse = InfotrygdTestdata.stønad(*vedtak, stønadId = stønadId, datoOpphør = datoOpphør)

    private fun hjelpestønad(
        vararg vedtak: InfotrygdVedtakResponse,
        stønadId: Long = 1L,
        datoOpphør: LocalDate? = null,
    ): InfotrygdStonadResponse =
        InfotrygdTestdata
            .stønad(*vedtak, stønadId = stønadId, datoOpphør = datoOpphør)
            .copy(kodeRutine = "HS")

    private fun løpendeFørstegangsvedtak(vedtakId: Long): InfotrygdVedtakResponse =
        InfotrygdTestdata.vedtak(
            vedtakId = vedtakId,
            evaluering = InfotrygdTestdata.evaluering(diagnose1 = "K900").copy(hjemmelbokstav = "F"),
            gh = listOf(InfotrygdTestdata.gh()),
        )

    private fun vedtakMedEndringer(
        vedtakId: Long,
        endringer: List<String>,
        tom: String? = null,
    ): InfotrygdVedtakResponse = løpendeFørstegangsvedtak(vedtakId = vedtakId).copy(endringer = endringer, datoInnvTom = tom?.let(LocalDate::parse))
}
