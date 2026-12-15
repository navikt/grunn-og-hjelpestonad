package no.nav.grunn.og.hjelpestonad.hendelser.inst2

import org.apache.kafka.clients.consumer.ConsumerRecord
import org.slf4j.LoggerFactory
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component
import tools.jackson.databind.ObjectMapper
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

/**
 * Lytter på hendelser om institusjonsopphold fra INST2 og lager oppgave om å vurdere konsekvens for ytelsen.
 * Slås av og på med `inst2-hendelser.enabled`, som er av når den ikke er satt.
 *
 * Starter på `earliest` første gang consumer-gruppen leser. Offset committes etter hver melding, når
 * [Inst2KafkaHendelseService.behandleKafkaHendelse] har committet databasetransaksjonen.
 */
@Component
class Inst2KafkaHendelseListener(
    private val inst2KafkaHendelseService: Inst2KafkaHendelseService,
    private val objectMapper: ObjectMapper,
) {
    private val secureLogger = LoggerFactory.getLogger("secureLogger")

    @KafkaListener(
        id = "inst2-hendelser",
        topics = ["\${inst2-hendelser.topic:team-rocket.institusjon-opphold-hendelser}"],
        groupId = "grunn-og-hjelpestonad-inst2-hendelser",
        autoStartup = "\${inst2-hendelser.enabled:false}",
        properties = [
            "auto.offset.reset=earliest",
            "key.deserializer=org.apache.kafka.common.serialization.LongDeserializer",
            "value.deserializer=org.apache.kafka.common.serialization.StringDeserializer",
        ],
    )
    fun lytt(consumerRecord: ConsumerRecord<Long, String?>) {
        try {
            val meldingsinnhold = consumerRecord.value() ?: throw IllegalStateException("Meldingen fra INST2 har ikke innhold (tombstone)")
            inst2KafkaHendelseService.behandleKafkaHendelse(
                inst2KafkaHendelse = objectMapper.readValue(meldingsinnhold, Inst2KafkaHendelse::class.java),
                publiseringsmåned = consumerRecord.publiseringsmåned,
            )
        } catch (feil: Exception) {
            secureLogger.error("Kunne ikke behandle hendelse fra INST2 på offset=${consumerRecord.offset()}", feil)
            throw Inst2HendelseFeiletException(consumerRecord)
        }
    }

    private val ConsumerRecord<*, *>.publiseringsmåned: YearMonth
        get() = YearMonth.from(Instant.ofEpochMilli(this.timestamp()).atZone(NORSK_TIDSSONE))

    private companion object {
        val NORSK_TIDSSONE: ZoneId = ZoneId.of("Europe/Oslo")
    }
}

class Inst2HendelseFeiletException(
    consumerRecord: ConsumerRecord<*, *>,
) : RuntimeException(
        "Kunne ikke behandle hendelse fra ${consumerRecord.topic()}, partisjon=${consumerRecord.partition()}, " +
            "offset=${consumerRecord.offset()}. Consumeren står stille til feilen er rettet. Rett feilen innen 30 dager " +
            "etter at hendelsen ble publisert (12 timer i dev), ellers sletter Kafka den og vi mister hendelsen. " +
            "Se Team Logs for detaljer.",
    )
