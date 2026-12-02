package no.nav.grunn.og.hjelpestonad.faktagrunnlag.inst2

import efterlatte.prosessering.TaskKontekst
import efterlatte.prosessering.TaskStep
import no.nav.grunn.og.hjelpestonad.behandling.BehandlingService
import no.nav.grunn.og.hjelpestonad.behandling.erRedigerbar
import no.nav.grunn.og.hjelpestonad.task.lagEksponentiellBackoffPolicy
import no.nav.grunn.og.hjelpestonad.task.lagUuidTaskType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import java.util.UUID

/**
 * Henter institusjonsopphold fra inst2 etter at behandlingen er opprettet (ADR-0021).
 *
 * Tasken opprettes i samme transaksjon som behandlingen, etter at saksbehandler har fått tilgang til fagsaken.
 * Feiler inst2, prøver tasken igjen. Til den lykkes, ser saksbehandler at oppholdene ikke er hentet, og kan hente på nytt.
 */
@Service
class HentInstitusjonsoppholdFraInst2Task(
    private val behandlingService: BehandlingService,
    private val inst2FaktagrunnlagService: Inst2FaktagrunnlagService,
) : TaskStep<UUID> {
    override val type = TYPE
    override val retry = lagEksponentiellBackoffPolicy()

    override fun utfor(kontekst: TaskKontekst<UUID>) {
        val behandling = behandlingService.hentBehandlingEllerKast(kontekst.payload)
        // Et nytt forsøk kan komme timer senere. Faktagrunnlaget skal ikke endres etter at behandlingen er låst (ADR-0007).
        if (!behandling.erRedigerbar()) {
            logger.info("Henter ikke institusjonsopphold for behandling {}, den kan ikke lenger redigeres", behandling.id)
            return
        }
        inst2FaktagrunnlagService.innhentFaktagrunnlagFraInst2(behandling)
    }

    companion object {
        val TYPE = lagUuidTaskType("HentInstitusjonsoppholdFraInst2Task")
        private val logger = LoggerFactory.getLogger(HentInstitusjonsoppholdFraInst2Task::class.java)
    }
}
