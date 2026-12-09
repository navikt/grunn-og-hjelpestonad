package no.nav.grunn.og.hjelpestonad.unleash

import io.getunleash.Unleash
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

@Service
class UnleashService(
    private val unleash: Unleash,
) {
    private val logger = LoggerFactory.getLogger(javaClass)

    fun hentFeatureToggles(): Map<String, Boolean> {
        val toggleNames = FeatureToggle.hentAlleFeatureToggleNavn()
        logger.info("Henter ${toggleNames.size} feature toggles fra Unleash")

        return toggleNames.associateWith { toggleName ->
            val enabled = unleash.isEnabled(toggleName)
            enabled
        }
    }

    fun erAktivert(featureToggle: FeatureToggle): Boolean = unleash.isEnabled(featureToggle.toggleName)
}
