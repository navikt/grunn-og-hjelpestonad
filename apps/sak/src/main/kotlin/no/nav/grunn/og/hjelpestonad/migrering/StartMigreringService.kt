package no.nav.grunn.og.hjelpestonad.migrering

import efterlatte.prosessering.spring.TaskService
import no.nav.grunn.og.hjelpestonad.felles.sikkerhet.SikkerhetContext
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional

@Service
class StartMigreringService(
    private val migreringValideringService: MigreringValideringService,
    private val migreringRepository: MigreringRepository,
    private val lagreMigreringService: LagreMigreringService,
) {
    fun start(personident: String): OpprettMigreringResultat {
        migreringRepository.finnStartet(personident)?.let { return OpprettMigreringResultat(it, opprettet = false) }

        val migreringValideringResponse = migreringValideringService.validerMigrering(personident)
        return lagreMigreringService.lagreOgOpprettTaskVedOppstart(
            personident = personident,
            blokkeringer = migreringValideringResponse.blokkeringer.toSet(),
            opprettetAv = SikkerhetContext.hentSaksbehandler(),
        )
    }
}

@Service
class LagreMigreringService(
    private val migreringRepository: MigreringRepository,
    private val taskService: TaskService,
) {
    @Transactional
    fun lagreOgOpprettTaskVedOppstart(
        personident: String,
        blokkeringer: Set<MigreringBlokkering>,
        opprettetAv: String,
    ): OpprettMigreringResultat {
        val migrering =
            Migrering(
                personident = personident,
                status = if (blokkeringer.isEmpty()) MigreringStatus.STARTET else MigreringStatus.AVVIST,
                blokkeringer = blokkeringer,
                opprettetAv = opprettetAv,
            )

        if (migrering.status == MigreringStatus.AVVIST) {
            migreringRepository.lagreAvvist(migrering)
            return OpprettMigreringResultat(migrering, opprettet = false)
        }

        if (!migreringRepository.lagreStartetHvisLedig(migrering)) {
            val eksisterendeMigrering = checkNotNull(migreringRepository.finnStartet(personident))
            return OpprettMigreringResultat(eksisterendeMigrering, opprettet = false)
        }

        taskService.opprett(MigrerPersonTask.TYPE, MigrerPersonTaskData(personident))
        return OpprettMigreringResultat(migrering, opprettet = true)
    }
}
