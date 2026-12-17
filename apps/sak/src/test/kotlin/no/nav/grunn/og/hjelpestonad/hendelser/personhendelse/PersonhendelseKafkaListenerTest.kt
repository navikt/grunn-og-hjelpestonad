package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class PersonhendelseKafkaListenerTest {
    private val personhendelseService = mockk<PersonhendelseService>()
    private val personhendelseKafkaListener = PersonhendelseKafkaListener(personhendelseService = personhendelseService)

    @Test
    fun `dødsfall gir servicen hendelseId, alle personidenter og personhendelsetype`() {
        every { personhendelseService.behandlePersonhendelse(personhendelse = any()) } just Runs

        personhendelseKafkaListener.lytt(
            personhendelseConsumerRecord(
                personhendelseRecord = personhendelseRecord(hendelseId = HENDELSE_ID, personidenter = listOf(FNR, AKTØR_ID)),
            ),
        )

        verify(exactly = 1) {
            personhendelseService.behandlePersonhendelse(
                personhendelse =
                    Personhendelse(
                        hendelseId = HENDELSE_ID,
                        personidenter = setOf(FNR, AKTØR_ID),
                        personhendelsetype = Personhendelsetype.DØDSFALL,
                    ),
            )
        }
    }

    @Test
    fun `alle endringstyper for dødsfall gir servicen hendelsen`() {
        every { personhendelseService.behandlePersonhendelse(personhendelse = any()) } just Runs

        listOf("OPPRETTET", "KORRIGERT", "ANNULLERT", "OPPHOERT").forEach { endringstype ->
            personhendelseKafkaListener.lytt(
                personhendelseConsumerRecord(
                    personhendelseRecord = personhendelseRecord(hendelseId = endringstype, personidenter = listOf(FNR), endringstype = endringstype),
                ),
            )
        }

        verify(exactly = 4) { personhendelseService.behandlePersonhendelse(personhendelse = any()) }
    }

    @Test
    fun `opplysningstyper som ikke er en personhendelsetype, hoppes over uten kall til servicen`() {
        personhendelseKafkaListener.lytt(
            personhendelseConsumerRecord(
                personhendelseRecord = personhendelseRecord(hendelseId = HENDELSE_ID, personidenter = listOf(FNR), opplysningstype = "BOSTEDSADRESSE_V1"),
            ),
        )

        verify(exactly = 0) { personhendelseService.behandlePersonhendelse(personhendelse = any()) }
    }

    @Test
    fun `melding uten innhold kaster feil uten årsak, med topic, offset og fristen, og servicen kalles ikke`() {
        assertThatThrownBy {
            personhendelseKafkaListener.lytt(
                personhendelseConsumerRecord(personhendelseRecord = null, offset = OFFSET),
            )
        }.isInstanceOf(PersonhendelseFeiletException::class.java)
            .hasMessageContaining("pdl.leesah-v1")
            .hasMessageContaining("offset=$OFFSET")
            .hasMessageContaining("30 dager")
            .hasNoCause()
        verify(exactly = 0) { personhendelseService.behandlePersonhendelse(personhendelse = any()) }
    }

    @Test
    fun `dødsfall uten personidenter kaster feil uten årsak, og servicen kalles ikke`() {
        assertThatThrownBy {
            personhendelseKafkaListener.lytt(
                personhendelseConsumerRecord(
                    personhendelseRecord = personhendelseRecord(hendelseId = HENDELSE_ID, personidenter = emptyList()),
                ),
            )
        }.isInstanceOf(PersonhendelseFeiletException::class.java)
            .hasNoCause()
        verify(exactly = 0) { personhendelseService.behandlePersonhendelse(personhendelse = any()) }
    }

    @Test
    fun `feil fra servicen med fnr i meldingen gir feil uten fnr og uten årsak`() {
        every { personhendelseService.behandlePersonhendelse(personhendelse = any()) } throws
            IllegalStateException("Kunne ikke lagre oppgave for $FNR")

        assertThatThrownBy {
            personhendelseKafkaListener.lytt(
                personhendelseConsumerRecord(
                    personhendelseRecord = personhendelseRecord(hendelseId = HENDELSE_ID, personidenter = listOf(FNR)),
                ),
            )
        }.isInstanceOf(PersonhendelseFeiletException::class.java)
            .hasMessageNotContaining(FNR)
            .hasNoCause()
    }

    @Test
    fun `toString på Personhendelse inneholder hendelseId og personhendelsetype, men ikke personidenter`() {
        assertThat(Personhendelse(hendelseId = HENDELSE_ID, personidenter = setOf(FNR, AKTØR_ID), personhendelsetype = Personhendelsetype.DØDSFALL).toString())
            .contains(HENDELSE_ID)
            .contains("DØDSFALL")
            .doesNotContain(FNR)
            .doesNotContain(AKTØR_ID)
    }

    private companion object {
        const val HENDELSE_ID = "a3f1c2d4-0000-4000-8000-000000000042"
        const val OFFSET = 17L

        // Syntetiske identer.
        const val FNR = "01010199997"
        const val AKTØR_ID = "1000000000001"
    }
}
