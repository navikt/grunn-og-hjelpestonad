package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

@Service
class KonsistensavstemmingPlanleggingService(
    private val konsistensavstemmingPlanleggingRepository: KonsistensavstemmingPlanleggingRepository,
    private val lagKonsistensavstemmingsplanTask: LagKonsistensavstemmingsplanTask,
    private val clock: Clock = Clock.system(ZoneId.of("Europe/Oslo")),
    private val avstemmingsdatoer: List<LocalDate> = konsistensavstemmingsdatoer,
) {
    @Transactional
    fun aktiver() {
        if (konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato() != null) return
        val aktiveringstidspunkt = Instant.now(clock)
        val førsteAvstemmingsdato =
            avstemmingsdatoer.firstOrNull { konsistensavstemmingTriggerTid(it).isAfter(aktiveringstidspunkt) }
                ?: throw Feil("Ingen kommende konsistensavstemmingsdatoer er definert i koden", HttpStatus.CONFLICT)
        opprettTaskForDato(førsteAvstemmingsdato)
    }

    @Transactional
    fun opprettNesteKjøring(fullførtAvstemmingsdato: LocalDate) {
        val sistePlanlagteAvstemmingsdato = konsistensavstemmingPlanleggingRepository.hentOgLåsSistePlanlagteAvstemmingsdato()
        if (sistePlanlagteAvstemmingsdato != null && sistePlanlagteAvstemmingsdato.isAfter(fullførtAvstemmingsdato)) return
        val nesteAvstemmingsdato = finnNesteKonsistensavstemmingsdato(fullførtAvstemmingsdato, avstemmingsdatoer) ?: return
        opprettTaskForDato(nesteAvstemmingsdato)
    }

    private fun opprettTaskForDato(avstemmingsdato: LocalDate) {
        lagKonsistensavstemmingsplanTask.opprett(
            transaksjonId = UUID.randomUUID(),
            triggerTid = konsistensavstemmingTriggerTid(avstemmingsdato),
        )
        logger.info("Opprettet neste konsistensavstemming med avstemmingsdato=$avstemmingsdato")
    }

    private companion object {
        val logger = LoggerFactory.getLogger(KonsistensavstemmingPlanleggingService::class.java)
    }
}
