package no.nav.grunn.og.hjelpestonad.migrering

import io.mockk.every
import io.mockk.justRun
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import no.nav.grunn.og.hjelpestonad.felles.UgyldigInput
import no.nav.grunn.og.hjelpestonad.pdl.PdlException
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.ManglerTilgangTilPersonFeil
import no.nav.grunn.og.hjelpestonad.tilgangskontroll.TilgangService
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource

class MigreringValideringServiceTest {
    private val tilgangService = mockk<TilgangService>()
    private val migreringPersonValideringService = mockk<MigreringPersonValideringService>()
    private val migreringValideringService =
        MigreringValideringService(
            tilgangService = tilgangService,
            migreringPersonValideringService = migreringPersonValideringService,
        )
    private val personident = "12345678901"

    @Test
    fun `sjekker tilgang før personvalidering og returnerer godkjent resultat uten blokkeringer`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = emptySet())

        val migreringValideringResponse = migreringValideringService.validerMigrering(personident)

        assertThat(migreringValideringResponse.kanMigreres).isTrue()
        assertThat(migreringValideringResponse.blokkeringer).isEmpty()
        verifyOrder {
            tilgangService.validerTilgangTilPerson(personident)
            migreringPersonValideringService.validerPersonForMigrering(personident)
        }
    }

    @Test
    fun `mapper begge personblokkeringene til stabile migreringskoder`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } returns
            PersonopplysningerForMigreringValideringResultat(blokkeringer = PersonblokkeringForMigrering.entries.toSet())

        val migreringValideringResponse = migreringValideringService.validerMigrering(personident)

        assertThat(migreringValideringResponse.kanMigreres).isFalse()
        assertThat(migreringValideringResponse.blokkeringer)
            .containsExactlyInAnyOrder(MigreringBlokkering.DØD, MigreringBlokkering.FALSK_IDENTITET)
    }

    @ParameterizedTest
    @ValueSource(strings = ["", " ", "123", "123456789012", "1234567890a"])
    fun `ugyldig personident avvises før tilgangssjekk og personvalidering`(personident: String) {
        assertThatThrownBy { migreringValideringService.validerMigrering(personident) }
            .isInstanceOf(UgyldigInput::class.java)

        verify(exactly = 0) { tilgangService.validerTilgangTilPerson(any()) }
        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    fun `tilgangsavslag stopper før personvalidering`() {
        every { tilgangService.validerTilgangTilPerson(personident) } throws ManglerTilgangTilPersonFeil(avvisningskode = null)

        assertThatThrownBy { migreringValideringService.validerMigrering(personident) }
            .isInstanceOf(ManglerTilgangTilPersonFeil::class.java)

        verify(exactly = 0) { migreringPersonValideringService.validerPersonForMigrering(any()) }
    }

    @Test
    fun `PDL-feil propagerer uten å bli en faglig blokkering`() {
        justRun { tilgangService.validerTilgangTilPerson(personident) }
        val pdlException = PdlException("Teknisk feil")
        every { migreringPersonValideringService.validerPersonForMigrering(personident) } throws pdlException

        assertThatThrownBy { migreringValideringService.validerMigrering(personident) }.isSameAs(pdlException)
    }
}
