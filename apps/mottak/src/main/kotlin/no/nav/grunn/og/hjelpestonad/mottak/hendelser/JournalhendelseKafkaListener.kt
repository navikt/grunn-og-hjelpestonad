package no.nav.grunn.og.hjelpestonad.mottak.hendelser

import no.nav.joarkjournalfoeringhendelser.JournalfoeringHendelseRecord
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.slf4j.LoggerFactory
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.stereotype.Component

@Component
class JournalhendelseKafkaListener {
    private val logger = LoggerFactory.getLogger(JournalhendelseKafkaListener::class.java)

    @KafkaListener(
        id = "journalhendelser",
        topics = ["\${journalhendelser.topic}"],
        groupId = "\${journalhendelser.consumer-group}",
        autoStartup = "\${journalhendelser.enabled}",
    )
    fun lytt(journalhendelse: ConsumerRecord<String, JournalfoeringHendelseRecord>) {
        if (journalhendelse.value()?.temaNytt?.toString() == "GRU") {
            logger.info(
                "Mottok journalføringshendelse for GRU: topic=${journalhendelse.topic()}, " +
                    "partisjon=${journalhendelse.partition()}, offset=${journalhendelse.offset()}",
            )
        }
    }
}
