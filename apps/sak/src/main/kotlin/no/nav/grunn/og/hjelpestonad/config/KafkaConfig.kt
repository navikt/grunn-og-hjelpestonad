package no.nav.grunn.og.hjelpestonad.config

import no.nav.grunn.og.hjelpestonad.logging.kjørMedTraceId
import org.aopalliance.intercept.MethodInterceptor
import org.springframework.aop.Advisor
import org.springframework.aop.support.DefaultPointcutAdvisor
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut
import org.springframework.beans.factory.config.BeanDefinition
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Role
import org.springframework.core.Ordered
import org.springframework.kafka.annotation.KafkaListener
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

    @Bean
    @Role(BeanDefinition.ROLE_INFRASTRUCTURE)
    fun kafkaListenerTraceIdAdvisor(): Advisor =
        DefaultPointcutAdvisor(
            AnnotationMatchingPointcut.forMethodAnnotation(KafkaListener::class.java),
            MethodInterceptor { invocation -> kjørMedTraceId { invocation.proceed() } },
        ).apply {
            order = Ordered.HIGHEST_PRECEDENCE
        }
}
