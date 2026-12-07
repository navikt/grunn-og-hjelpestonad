package no.nav.grunn.og.hjelpestonad.config

import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.listener.CommonErrorHandler
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.kafka.support.LoggingProducerListener
import org.springframework.kafka.support.ProducerListener
import org.springframework.util.backoff.FixedBackOff

@Configuration
class KafkaConfig {
    @Bean
    fun kafkaProducerListener(): ProducerListener<Any, Any> =
        LoggingProducerListener<Any, Any>().apply {
            setIncludeContents(false)
        }

    /**
     * Felles for alle listenere. En melding som feiler, prøves på nytt hvert minutt uten grense, og consumeren står
     * stille til feilen er rettet. Vi hopper aldri over en melding.
     *
     * Spring logger bare topic, partisjon og offset for recorden. Listenerne må selv sørge for at unntakene de kaster,
     * ikke har personopplysninger i meldingen eller i årsakene, fordi feilen logges til vanlig logg.
     */
    @Bean
    fun kafkaErrorHandler(): CommonErrorHandler = DefaultErrorHandler(FixedBackOff(60_000L, FixedBackOff.UNLIMITED_ATTEMPTS))
}
