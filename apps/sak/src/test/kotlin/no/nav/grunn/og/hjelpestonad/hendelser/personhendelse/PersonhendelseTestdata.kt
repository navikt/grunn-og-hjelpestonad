package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import org.apache.avro.Schema
import org.apache.avro.generic.GenericData
import org.apache.avro.generic.GenericRecord
import org.apache.avro.generic.GenericRecordBuilder
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.apache.kafka.common.header.internals.RecordHeaders
import org.apache.kafka.common.record.TimestampType
import java.util.Optional

/** Et utdrag av Personhendelse-skjemaet til `pdl.leesah-v1`, med feltene listeneren leser og endringstypen. */
private val PERSONHENDELSE_SKJEMA: Schema =
    Schema.Parser().parse(
        """
        {
          "type": "record",
          "name": "Personhendelse",
          "namespace": "no.nav.person.pdl.leesah",
          "fields": [
            {"name": "hendelseId", "type": "string"},
            {"name": "personidenter", "type": {"type": "array", "items": "string"}},
            {"name": "opplysningstype", "type": "string"},
            {"name": "endringstype", "type": {"type": "enum", "name": "Endringstype", "symbols": ["OPPRETTET", "KORRIGERT", "ANNULLERT", "OPPHOERT"]}}
          ]
        }
        """.trimIndent(),
    )

internal fun personhendelseRecord(
    hendelseId: String,
    personidenter: List<String>,
    opplysningstype: String = Personhendelsetype.DØDSFALL.opplysningstype,
    endringstype: String = "OPPRETTET",
): GenericRecord =
    GenericRecordBuilder(PERSONHENDELSE_SKJEMA)
        .set("hendelseId", hendelseId)
        .set("personidenter", personidenter)
        .set("opplysningstype", opplysningstype)
        .set("endringstype", GenericData.EnumSymbol(PERSONHENDELSE_SKJEMA.getField("endringstype").schema(), endringstype))
        .build()

// Argumentene i konstruktøren er posisjonelle, fordi Kafka-klassene ikke har navngitte parametre i Kotlin.
// personhendelseRecord = null gir en tombstone, som listeneren avviser.
internal fun personhendelseConsumerRecord(
    personhendelseRecord: GenericRecord?,
    timestamp: Long,
    topic: String = "pdl.leesah-v1",
    partition: Int = 0,
    offset: Long = 0L,
): ConsumerRecord<ByteArray?, GenericRecord?> =
    ConsumerRecord(
        topic,
        partition,
        offset,
        timestamp,
        TimestampType.CREATE_TIME,
        ConsumerRecord.NULL_SIZE,
        ConsumerRecord.NULL_SIZE,
        null,
        personhendelseRecord,
        RecordHeaders(),
        Optional.empty<Int>(),
    )
