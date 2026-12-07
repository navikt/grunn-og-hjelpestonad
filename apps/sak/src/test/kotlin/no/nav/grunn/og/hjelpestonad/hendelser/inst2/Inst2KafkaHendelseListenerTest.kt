package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import io.mockk.Runs
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.verify
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.common.header.internals.RecordHeaders
import org.apache.kafka.common.record.TimestampType
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import tools.jackson.module.kotlin.jacksonObjectMapper
import java.time.Instant
import java.time.YearMonth
import java.util.Optional

class Inst2KafkaHendelseListenerTest {
    private val inst2KafkaHendelseService = mockk<Inst2KafkaHendelseService>()
    private val listener =
        Inst2KafkaHendelseListener(
            inst2KafkaHendelseService = inst2KafkaHendelseService,
            objectMapper = jacksonObjectMapper(),
        )

    @Test
    fun `gyldig hendelse gir servicen hendelse og publiseringsmåned i norsk tid`() {
        every { inst2KafkaHendelseService.behandleKafkaHendelse(inst2KafkaHendelse = any(), publiseringsmåned = any()) } just Runs

        // Ukjente felt som type og institusjonstype leses ikke, og skal ikke gi feil.
        listener.lytt(
            consumerRecord(
                value = """{"hendelseId": $HENDELSE_ID, "norskident": "$NORSKIDENT", "type": "NY", "institusjonstype": "FO"}""",
                timestamp = PUBLISERT_31_JANUAR_2026_KL_2330_UTC,
            ),
        )

        // 23:30 UTC er 00:30 i Oslo 1. februar, så måneden er februar, ikke januar.
        verify(exactly = 1) {
            inst2KafkaHendelseService.behandleKafkaHendelse(
                inst2KafkaHendelse = Inst2KafkaHendelse(hendelseId = HENDELSE_ID, norskident = NORSKIDENT),
                publiseringsmåned = YearMonth.of(2026, 2),
            )
        }
    }

    @Test
    fun `ugyldig hendelse kaster feil uten fnr og uten årsak, med topic, offset og fristen`() {
        val ugyldigRecord = consumerRecord(value = """{"hendelseId": "ikke-tall", "norskident": "$NORSKIDENT"}""")

        assertThatThrownBy { listener.lytt(ugyldigRecord) }
            .isInstanceOf(Inst2HendelseFeiletException::class.java)
            .hasMessageNotContaining(NORSKIDENT)
            .hasMessageContaining("30 dager")
            .hasMessageContaining(TOPIC)
            .hasMessageContaining("offset=$OFFSET")
            .hasNoCause()
        verify(exactly = 0) { inst2KafkaHendelseService.behandleKafkaHendelse(inst2KafkaHendelse = any(), publiseringsmåned = any()) }
    }

    @Test
    fun `feil fra servicen med fnr i meldingen gir feil uten fnr og uten årsak`() {
        every { inst2KafkaHendelseService.behandleKafkaHendelse(inst2KafkaHendelse = any(), publiseringsmåned = any()) } throws
            IllegalStateException("Kunne ikke lagre oppgave for $NORSKIDENT")

        assertThatThrownBy { listener.lytt(gyldigRecord()) }
            .isInstanceOf(Inst2HendelseFeiletException::class.java)
            .hasMessageNotContaining(NORSKIDENT)
            .hasNoCause()
    }

    @Test
    fun `melding uten innhold kaster feil uten fnr og uten årsak, med topic og offset, og servicen kalles ikke`() {
        val consumerRecordUtenInnhold = consumerRecord(value = null)

        assertThatThrownBy { listener.lytt(consumerRecordUtenInnhold) }
            .isInstanceOf(Inst2HendelseFeiletException::class.java)
            .hasMessageContaining(TOPIC)
            .hasMessageContaining("offset=$OFFSET")
            .hasNoCause()
        verify(exactly = 0) { inst2KafkaHendelseService.behandleKafkaHendelse(inst2KafkaHendelse = any(), publiseringsmåned = any()) }
    }

    @Test
    fun `toString på Inst2KafkaHendelse inneholder hendelseId, men ikke fnr`() {
        assertThat(Inst2KafkaHendelse(hendelseId = HENDELSE_ID, norskident = NORSKIDENT).toString())
            .contains(HENDELSE_ID.toString())
            .doesNotContain(NORSKIDENT)
    }

    private fun gyldigRecord(): ConsumerRecord<Long, String?> = consumerRecord(value = """{"hendelseId": $HENDELSE_ID, "norskident": "$NORSKIDENT"}""")

    // Argumentene i konstruktøren er posisjonelle, fordi Kafka-klassene ikke har navngitte parametre i Kotlin.
    private fun consumerRecord(
        value: String?,
        timestamp: Long = PUBLISERT_31_JANUAR_2026_KL_2330_UTC,
    ): ConsumerRecord<Long, String?> =
        ConsumerRecord(
            TOPIC,
            PARTITION,
            OFFSET,
            timestamp,
            TimestampType.CREATE_TIME,
            ConsumerRecord.NULL_SIZE,
            value?.toByteArray()?.size ?: 0,
            HENDELSE_ID,
            value,
            RecordHeaders(),
            Optional.empty<Int>(),
        )

    private companion object {
        const val TOPIC = "team-rocket.institusjon-opphold-hendelser"
        const val PARTITION = 0
        const val OFFSET = 17L
        const val HENDELSE_ID = 42L

        // Syntetisk fnr.
        const val NORSKIDENT = "01010199997"
        val PUBLISERT_31_JANUAR_2026_KL_2330_UTC: Long = Instant.parse("2026-01-31T23:30:00Z").toEpochMilli()
    }
}
