package no.nav.grunn.og.hjelpestonad.mottak.hendelser

import io.confluent.kafka.serializers.KafkaAvroSerializer
import no.nav.joarkjournalfoeringhendelser.JournalfoeringHendelseRecord
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.clients.producer.ProducerRecord
import org.apache.kafka.common.serialization.StringSerializer
import org.assertj.core.api.Assertions.assertThat
import org.awaitility.Awaitility.await
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.system.CapturedOutput
import org.springframework.boot.test.system.OutputCaptureExtension
import org.springframework.kafka.test.EmbeddedKafkaBroker
import org.springframework.kafka.test.context.EmbeddedKafka
import java.time.Duration
import java.util.concurrent.TimeUnit

@SpringBootTest(
    properties = [
        "journalhendelser.enabled=true",
        "spring.kafka.security.protocol=PLAINTEXT",
        "spring.kafka.consumer.properties[schema.registry.url]=mock://journalhendelser-test",
    ],
)
@EmbeddedKafka(partitions = 1, topics = ["\${journalhendelser.topic}"])
@ExtendWith(OutputCaptureExtension::class)
class JournalhendelseKafkaListenerTest
    @Autowired
    constructor(
        private val kafka: EmbeddedKafkaBroker,
        @Value("\${journalhendelser.topic}") private val journalhendelseTopic: String,
    ) {
        @Test
        fun `logger bare journalføringshendelser for GRU`(capturedOutput: CapturedOutput) {
            val journalhendelseForGru =
                JournalfoeringHendelseRecord
                    .newBuilder()
                    .setHendelsesId("hendelse-1")
                    .setVersjon(1)
                    .setHendelsesType("JournalpostMottatt")
                    .setJournalpostId(123L)
                    .setJournalpostStatus("MOTTATT")
                    .setTemaGammelt("")
                    .setTemaNytt("GRU")
                    .setMottaksKanal("NAV_NO")
                    .setKanalReferanseId("")
                    .build()
            val journalhendelseForAnnetTema =
                JournalfoeringHendelseRecord
                    .newBuilder(journalhendelseForGru)
                    .setHendelsesId("hendelse-2")
                    .setJournalpostId(456L)
                    .setTemaNytt("ENF")
                    .build()
            val produsentkonfigurasjon =
                mapOf(
                    ProducerConfig.BOOTSTRAP_SERVERS_CONFIG to kafka.brokersAsString,
                    ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG to StringSerializer::class.java,
                    ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG to KafkaAvroSerializer::class.java,
                    "schema.registry.url" to "mock://journalhendelser-test",
                )

            val gruMeldingsmetadata =
                KafkaProducer<String, JournalfoeringHendelseRecord>(produsentkonfigurasjon).use { produsent ->
                    produsent.send(ProducerRecord(journalhendelseTopic, "456", journalhendelseForAnnetTema)).get(10, TimeUnit.SECONDS)
                    produsent.send(ProducerRecord(journalhendelseTopic, "123", journalhendelseForGru)).get(10, TimeUnit.SECONDS)
                }

            await().atMost(Duration.ofSeconds(10)).untilAsserted {
                assertThat(capturedOutput.out)
                    .containsOnlyOnce("Mottok journalføringshendelse")
                    .contains(
                        "Mottok journalføringshendelse for GRU: topic=$journalhendelseTopic, " +
                            "partisjon=${gruMeldingsmetadata.partition()}, offset=${gruMeldingsmetadata.offset()}",
                    )
            }
        }
    }
