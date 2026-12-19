package no.nav.grunn.og.hjelpestonad.hendelser

import org.apache.kafka.clients.consumer.ConsumerRecord
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId

private val NORSK_TIDSSONE: ZoneId = ZoneId.of("Europe/Oslo")

/** Måneden meldingen ble publisert i, i norsk tid. Regnes fra [ConsumerRecord.timestamp], ikke fra når vi leser den. */
val ConsumerRecord<*, *>.publiseringsmåned: YearMonth
    get() = YearMonth.from(Instant.ofEpochMilli(this.timestamp()).atZone(NORSK_TIDSSONE))
