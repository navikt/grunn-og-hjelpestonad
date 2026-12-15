package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class KonsistensavstemmingController(
    private val konsistensavstemmingPlanleggingService: KonsistensavstemmingPlanleggingService,
) {
    @PostMapping(AKTIVERINGSSTI)
    fun aktiver(): ResponseEntity<Void> {
        konsistensavstemmingPlanleggingService.aktiver()
        return ResponseEntity.noContent().build()
    }

    companion object {
        internal const val AKTIVERINGSSTI = "/api/oppdrag/konsistensavstemming/aktiver"
    }
}
