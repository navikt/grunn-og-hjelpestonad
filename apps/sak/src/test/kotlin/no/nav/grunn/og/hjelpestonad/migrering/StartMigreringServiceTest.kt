package no.nav.grunn.og.hjelpestonad.migrering

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class StartMigreringServiceTest {
    private val migreringValideringService = mockk<MigreringValideringService>()
    private val migreringRepository = mockk<MigreringRepository>()
    private val lagreMigreringService = mockk<LagreMigreringService>()
    private val startMigreringService =
        StartMigreringService(migreringValideringService, migreringRepository, lagreMigreringService)
    private val personident = "12345678901"

    @Test
    fun `eksisterende startet migrering returneres uten ny validering`() {
        val migrering = Migrering(personident = personident, status = MigreringStatus.STARTET, blokkeringer = emptySet(), opprettetAv = "Z123456")
        every { migreringRepository.finnStartet(personident) } returns migrering

        val opprettMigreringResultat = startMigreringService.start(personident)

        assertThat(opprettMigreringResultat).isEqualTo(OpprettMigreringResultat(migrering, opprettet = false))
        verify(exactly = 0) { migreringValideringService.validerMigrering(any()) }
        verify(exactly = 0) { lagreMigreringService.lagreOgOpprettTaskVedOppstart(any(), any(), any()) }
    }

    @Test
    fun `teknisk valideringsfeil lagres ikke som avvist migrering`() {
        every { migreringRepository.finnStartet(personident) } returns null
        every { migreringValideringService.validerMigrering(personident) } throws IllegalStateException("Infotrygd svarte ikke")

        assertThatThrownBy { startMigreringService.start(personident) }.isInstanceOf(IllegalStateException::class.java)

        verify(exactly = 0) { lagreMigreringService.lagreOgOpprettTaskVedOppstart(any(), any(), any()) }
    }
}
