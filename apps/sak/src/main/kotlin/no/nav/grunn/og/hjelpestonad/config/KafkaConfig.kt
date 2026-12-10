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

    @Bean
    fun kafkaErrorHandler(): CommonErrorHandler = DefaultErrorHandler(FixedBackOff(60_000L, FixedBackOff.UNLIMITED_ATTEMPTS))
}
