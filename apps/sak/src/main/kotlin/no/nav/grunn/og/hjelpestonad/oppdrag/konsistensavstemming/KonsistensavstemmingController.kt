package no.nav.grunn.og.hjelpestonad.oppdrag.konsistensavstemming

import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/prosessering/konsistensavstemming")
class KonsistensavstemmingController(
    private val konsistensavstemmingPlanleggingService: KonsistensavstemmingPlanleggingService,
) {
    @PostMapping("/aktiver")
    fun aktiver(): ResponseEntity<Void> {
        konsistensavstemmingPlanleggingService.aktiver()
        return ResponseEntity.noContent().build()
    }
}
