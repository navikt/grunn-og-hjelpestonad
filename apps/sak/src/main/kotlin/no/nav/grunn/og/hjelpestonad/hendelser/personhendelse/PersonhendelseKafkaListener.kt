package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import org.apache.avro.generic.GenericRecord
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.slf4j.LoggerFactory
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

/**
 * Lytter på personhendelser fra PDL og legger dem med en [Personhendelsetype] vi reagerer på, i kø for personer med sak
 * hos oss. Slås av og på med `pdl-personhendelser.enabled`, som er av når den ikke er satt.
 *
 * Leser meldingen som [GenericRecord], så vi slipper å kopiere Avro-skjemaet. Nøkkelen er aktør-ID og leses ikke.
 * Starter på `earliest` når consumer-gruppen ikke har offset. Topicen har høyst 30 dager med meldinger, og en melding som
 * leses på nytt, gir ikke en ny task (ADR-0024). Offset committes etter hver melding, når
 * [PersonhendelseService.behandlePersonhendelse] har committet databasetransaksjonen.
 */
@Component
class PersonhendelseKafkaListener(
    private val personhendelseService: PersonhendelseService,
) {
    private val secureLogger = LoggerFactory.getLogger("secureLogger")

    @KafkaListener(
        id = "pdl-personhendelser",
        topics = ["\${pdl-personhendelser.topic:pdl.leesah-v1}"],
        groupId = "grunn-og-hjelpestonad-pdl-personhendelser",
        autoStartup = "\${pdl-personhendelser.enabled:false}",
        properties = [
            "auto.offset.reset=earliest",
            "key.deserializer=org.apache.kafka.common.serialization.ByteArrayDeserializer",
            "value.deserializer=io.confluent.kafka.serializers.KafkaAvroDeserializer",
            "schema.registry.url=\${KAFKA_SCHEMA_REGISTRY}",
            "basic.auth.credentials.source=USER_INFO",
            "basic.auth.user.info=\${KAFKA_SCHEMA_REGISTRY_USER}:\${KAFKA_SCHEMA_REGISTRY_PASSWORD}",
        ],
    )
    fun lytt(consumerRecord: ConsumerRecord<ByteArray?, GenericRecord?>) {
        try {
            val personhendelseRecord = consumerRecord.value() ?: throw IllegalStateException("Meldingen fra PDL har ikke innhold (tombstone)")
            val personhendelsetype = Personhendelse.finnPersonhendelsetype(personhendelseRecord)
            if (personhendelsetype == null) {
                return
            }

            val personhendelse = Personhendelse.fraGenericRecord(personhendelseRecord = personhendelseRecord, personhendelsetype = personhendelsetype)
            personhendelseService.behandlePersonhendelse(
                personhendelse = personhendelse,
            )
        } catch (feil: Exception) {
            secureLogger.error("Kunne ikke behandle personhendelse fra PDL på partisjon=${consumerRecord.partition()}, offset=${consumerRecord.offset()}", feil)
            throw PersonhendelseFeiletException(consumerRecord)
        }
    }
}

class PersonhendelseFeiletException(
    consumerRecord: ConsumerRecord<*, *>,
) : RuntimeException(
        "Kunne ikke behandle personhendelse fra ${consumerRecord.topic()}, partisjon=${consumerRecord.partition()}, " +
            "offset=${consumerRecord.offset()}. Consumeren står stille til feilen er rettet. Rett feilen innen 30 dager " +
            "etter at hendelsen ble publisert, ellers sletter Kafka den og vi mister hendelsen. Se Team Logs for detaljer.",
    )
