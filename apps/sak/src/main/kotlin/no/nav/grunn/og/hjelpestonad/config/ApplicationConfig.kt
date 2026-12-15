package no.nav.grunn.og.hjelpestonad.config

import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.context.properties.ConfigurationPropertiesScan
import org.springframework.transaction.annotation.EnableTransactionManagement
import org.springframework.transaction.annotation.RollbackOn

@SpringBootConfiguration
@ConfigurationPropertiesScan
@EnableTransactionManagement(rollbackOn = RollbackOn.ALL_EXCEPTIONS)
open class ApplicationConfig
