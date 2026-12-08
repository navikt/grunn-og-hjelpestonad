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
    private val konsistensavstemmingService: KonsistensavstemmingService,
    private val clock: Clock = Clock.system(ZoneId.of("Europe/Oslo")),
) {
    @Transactional
    fun aktiver() {
        if (konsistensavstemmingPlanleggingRepository.hentOgLåsSisteAktiverteDato() != null) return
        val aktiveringstidspunkt = Instant.now(clock)
        val førsteAvstemmingsdato =
            konsistensavstemmingsdatoer.firstOrNull { konsistensavstemmingTriggerTid(it).isAfter(aktiveringstidspunkt) }
                ?: throw Feil("Ingen kommende konsistensavstemmingsdatoer er definert i koden", HttpStatus.CONFLICT)
        opprettTaskForDato(førsteAvstemmingsdato)
    }

    @Transactional
    fun opprettNesteKjøring(fullførtAvstemmingsdato: LocalDate) {
        val sisteAktiverteDato = konsistensavstemmingPlanleggingRepository.hentOgLåsSisteAktiverteDato()
        if (sisteAktiverteDato != null && sisteAktiverteDato.isAfter(fullførtAvstemmingsdato)) return
        val nesteAvstemmingsdato = finnNesteKonsistensavstemmingsdato(fullførtAvstemmingsdato) ?: return
        opprettTaskForDato(nesteAvstemmingsdato)
    }

    private fun opprettTaskForDato(avstemmingsdato: LocalDate) {
        konsistensavstemmingService.opprettTask(
            transaksjonId = UUID.randomUUID(),
            triggerTid = konsistensavstemmingTriggerTid(avstemmingsdato),
        )
        logger.info("Opprettet neste konsistensavstemming med avstemmingsdato=$avstemmingsdato")
    }

    private companion object {
        val logger = LoggerFactory.getLogger(KonsistensavstemmingPlanleggingService::class.java)
    }
}
