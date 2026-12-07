package no.nav.grunn.og.hjelpestonad.migrering

import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.grunn.og.hjelpestonad.felles.UgyldigInput
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import no.nav.grunn.og.hjelpestonad.pdl.PdlException
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.ManglerTilgangTilPersonFeil
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpStatus

class MigreringValideringServiceTest {
    private val tilgangService = mockk<TilgangService>()
    private val migreringPersonValideringService = mockk<MigreringPersonValideringService>()
    private val migreringInfotrygdValideringService = mockk<MigreringInfotrygdValideringService>()
    private val personident = "12345678901"

    private fun migreringValideringService(
        pdlKontrollForMigreringAktivert: Boolean = true,
        naisMiljø: String = "dev",
    ) = MigreringValideringService(
        tilgangService = tilgangService,
        migreringPersonValideringService = migreringPersonValideringService,
        migreringInfotrygdValideringService = migreringInfotrygdValideringService,
        pdlKontrollForMigreringAktivert = pdlKontrollForMigreringAktivert,
        naisMiljø = naisMiljø,
    )

    @Test
    fun `sjekker tilgang før Infotrygd og PDL og returnerer godkjent resultat uten blokkeringer`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = emptySet())
        every { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) } returns emptySet()

        val migreringValideringResponse = migreringValideringService().validerMigrering(personident)

        assertThat(migreringValideringResponse.kanMigreres).isTrue()
        assertThat(migreringValideringResponse.blokkeringer).isEmpty()
        verifyOrder {
            tilgangService.validerTilgangTilPerson(personident)
            migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident)
            migreringPersonValideringService.validerPersonForMigrering(personident)
        }
    }

    @Test
    fun `kjører begge kontrollene og samler alle blokkeringene med stabile koder`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = PersonblokkeringForMigrering.entries.toSet())
        every { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) } returns
            InfotrygdblokkeringForMigrering.entries.toSet()

        val migreringValideringResponse = migreringValideringService().validerMigrering(personident)

        assertThat(migreringValideringResponse.kanMigreres).isFalse()
        assertThat(migreringValideringResponse.blokkeringer).containsExactlyInAnyOrder(*MigreringBlokkering.entries.toTypedArray())
    }

    @Test
    fun `blokkeringer fra Infotrygd stopper ikke PDL-kontrollen`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) } returns
            setOf(InfotrygdblokkeringForMigrering.IKKE_LØPENDE)
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = setOf(PersonblokkeringForMigrering.DØD))

        val migreringValideringResponse = migreringValideringService().validerMigrering(personident)

        assertThat(migreringValideringResponse.blokkeringer)
            .containsExactlyInAnyOrder(MigreringBlokkering.IKKE_LØPENDE, MigreringBlokkering.DØD)
        verify(exactly = 1) { migreringPersonValideringService.validerPersonForMigrering(personident) }
    }

    @Test
    fun `avslått PDL-kontroll hopper over PDL, men sjekker fortsatt tilgang og Infotrygd`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) } returns
            setOf(InfotrygdblokkeringForMigrering.IKKE_LØPENDE)

        val migreringValideringResponse =
            migreringValideringService(pdlKontrollForMigreringAktivert = false).validerMigrering(personident)

        assertThat(migreringValideringResponse.blokkeringer).containsExactly(MigreringBlokkering.IKKE_LØPENDE)
        verify(exactly = 1) { tilgangService.validerTilgangTilPerson(personident) }
        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    fun `avslått PDL-kontroll i prod gir systemfeil uten PDL- eller Infotrygd-oppslag`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }

        assertThatThrownBy {
            migreringValideringService(pdlKontrollForMigreringAktivert = false, naisMiljø = "prod")
                .validerMigrering(personident)
        }.isInstanceOfSatisfying(Feil::class.java) { feil ->
            assertThat(feil.httpStatus).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR)
            assertThat(feil.melding).isEqualTo("PDL-kontrollen for migrering er slått av i prod")
        }

        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
        verify(exactly = 0) { migreringInfotrygdValideringService.validerInfotrygdForMigrering(any()) }
    }

    @Test
    fun `PDL-kontrollen kjøres i prod når den er aktivert`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = emptySet())
        every { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) } returns emptySet()

        val migreringValideringResponse =
            migreringValideringService(pdlKontrollForMigreringAktivert = true, naisMiljø = "prod")
                .validerMigrering(personident)

        assertThat(migreringValideringResponse.kanMigreres).isTrue()
        verify(exactly = 1) { migreringPersonValideringService.validerPersonForMigrering(personident) }
    }

    @ParameterizedTest
    @ValueSource(strings = ["", " ", "123", "123456789012", "1234567890a"])
    fun `ugyldig personident avvises før tilgangssjekk og alle oppslag`(personident: String) {
        assertThatThrownBy { migreringValideringService().validerMigrering(personident) }
            .isInstanceOf(UgyldigInput::class.java)

        verify(exactly = 0) { tilgangService.validerTilgangTilPerson(any()) }
        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
        verify(exactly = 0) { migreringInfotrygdValideringService.validerInfotrygdForMigrering(any()) }
    }

    @Test
    fun `tilgangsavslag stopper før alle oppslag`() {
        every { tilgangService.validerTilgangTilPerson(personident) } throws ManglerTilgangTilPersonFeil(avvisningskode = null)

        assertThatThrownBy { migreringValideringService().validerMigrering(personident) }
            .isInstanceOf(ManglerTilgangTilPersonFeil::class.java)

        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
        verify(exactly = 0) { migreringInfotrygdValideringService.validerInfotrygdForMigrering(any()) }
    }

    @Test
    fun `PDL-feil propagerer uten å bli en faglig blokkering`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) } returns emptySet()
        val pdlException = PdlException("Teknisk feil")
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } throws pdlException

        assertThatThrownBy { migreringValideringService().validerMigrering(personident) }.isSameAs(pdlException)
    }

    @Test
    fun `Infotrygd-feil propagerer uten å bli en faglig blokkering og uten PDL-oppslag`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        val feilFraInfotrygd = Feil("Kunne ikke hente stønader fra Infotrygd")
        every { migreringInfotrygdValideringService.validerInfotrygdForMigrering(personident) } throws feilFraInfotrygd

        assertThatThrownBy { migreringValideringService().validerMigrering(personident) }.isSameAs(feilFraInfotrygd)
        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }
}
