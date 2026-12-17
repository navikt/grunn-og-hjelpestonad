package no.nav.grunn.og.hjelpestonad.hendelser.personhendelse

import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakPersonService
import no.nav.grunn.og.hjelpestonad.fagsak.FagsakService
import no.nav.grunn.og.hjelpestonad.fagsak.domain.Fagsak
import no.nav.grunn.og.hjelpestonad.fagsak.domain.StønadType
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Duration
import java.time.Instant

@Service
class PersonhendelseService(
    private val fagsakPersonService: FagsakPersonService,
    private val fagsakService: FagsakService,
    private val personhendelseRepository: PersonhendelseRepository,
    private val taskService: TaskService,
) {
    private val logger = LoggerFactory.getLogger(PersonhendelseService::class.java)
    private val secureLogger = LoggerFactory.getLogger("secureLogger")

    /**
     * Legger én [HåndterPersonhendelseTask] i kø for hver fagsak som ikke har fått hendelsen før.
     * Duplikatkontrollen og køleggingen skjer i samme transaksjon. Tasken kjører etter [VENTETID_FØR_HÅNDTERING].
     */
    @Transactional
    fun behandlePersonhendelse(
        personhendelse: Personhendelse,
    ) {
        // Antar at personident har alle identene personen har hatt, som for INST2-hendelser (ADR-0023).
        val fagsakPerson = fagsakPersonService.finnPerson(personidenter = personhendelse.personidenter) ?: return

        StønadType.entries
            .mapNotNull { stønadstype -> fagsakService.finnFagsak(fagsakPersonId = fagsakPerson.id, stønadstype = stønadstype) }
            .forEach { fagsak ->
                køleggHåndterPersonhendelseTaskHvisNyHendelseForFagsaken(
                    personhendelse = personhendelse,
                    fagsak = fagsak,
                )
            }
    }

    private fun køleggHåndterPersonhendelseTaskHvisNyHendelseForFagsaken(
        personhendelse: Personhendelse,
        fagsak: Fagsak,
    ) {
        val erNyHendelseForFagsaken = personhendelseRepository.lagreHvisNy(hendelseId = personhendelse.hendelseId, fagsakId = fagsak.id)
        if (!erNyHendelseForFagsaken) {
            secureLogger.info("Personhendelsen er allerede behandlet for fagsaken: fagsakId={}, hendelseId={}", fagsak.id, personhendelse.hendelseId)
            return
        }

        val taskId =
            taskService.opprett(
                HåndterPersonhendelseTask.TYPE,
                HåndterPersonhendelseTaskData(
                    hendelseId = personhendelse.hendelseId,
                    fagsakId = fagsak.id,
                    personhendelsetype = personhendelse.personhendelsetype,
                ),
                triggerTid = Instant.now().plus(VENTETID_FØR_HÅNDTERING),
            )
        logger.info("La task for personhendelse i kø: personhendelsetype={}, taskId={}", personhendelse.personhendelsetype, taskId)
    }

    companion object {
        val VENTETID_FØR_HÅNDTERING: Duration = Duration.ofHours(1)
    }
}
