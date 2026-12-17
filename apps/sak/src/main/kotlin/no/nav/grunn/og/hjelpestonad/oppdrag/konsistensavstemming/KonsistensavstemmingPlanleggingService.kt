package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.infrastruktur.exception.Feil
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID

@Service
class KonsistensavstemmingPlanleggingService(
    private val konsistensavstemmingPlanleggingRepository: KonsistensavstemmingPlanleggingRepository,
    private val taskService: TaskService,
    private val clock: Clock = Clock.systemDefaultZone(),
    private val avstemmingsdatoer: List<LocalDate> = konsistensavstemmingsdatoer,
) {
    @Transactional
    fun aktiver() {
        if (konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato() != null) return
        val nesteAvstemmingsdato =
            avstemmingsdatoer.firstOrNull { konsistensavstemmingstidspunkt(it).isAfter(LocalDateTime.now(clock)) }
                ?: throw Feil("Ingen kommende konsistensavstemmingsdatoer er definert i koden", HttpStatus.CONFLICT)
        opprettTaskForDato(nesteAvstemmingsdato)
    }

    @Transactional
    fun opprettNesteKjøring(fullførtAvstemmingsdato: LocalDate) {
        val sistePlanlagteAvstemmingsdato = konsistensavstemmingPlanleggingRepository.hentSistePlanlagteAvstemmingsdato()
        if (sistePlanlagteAvstemmingsdato != null && sistePlanlagteAvstemmingsdato.isAfter(fullførtAvstemmingsdato)) return
        val nesteAvstemmingsdato =
            checkNotNull(finnNesteKonsistensavstemmingsdato(fullførtAvstemmingsdato, avstemmingsdatoer)) {
                "Ingen konsistensavstemmingsdato er definert etter $fullførtAvstemmingsdato"
            }
        opprettTaskForDato(nesteAvstemmingsdato)
    }

    private fun opprettTaskForDato(avstemmingsdato: LocalDate) {
        val avstemmingstidspunkt = konsistensavstemmingstidspunkt(avstemmingsdato)
        taskService.opprett(
            type = LagKonsistensavstemmingsplanTask.TYPE,
            payload = LagKonsistensavstemmingsplanTaskData(UUID.randomUUID(), avstemmingstidspunkt),
            triggerTid = avstemmingstidspunkt.atZone(OSLO_TIDSSONE).toInstant(),
        )
        logger.info("Opprettet neste konsistensavstemming med avstemmingsdato=$avstemmingsdato")
    }

    private companion object {
        val logger = LoggerFactory.getLogger(KonsistensavstemmingPlanleggingService::class.java)
    }
}
