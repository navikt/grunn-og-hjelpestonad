package no.nav.grunn.og.hjelpestonad.migrering

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class MigreringTaskTest {
    @Test
    fun `tasken skriver og leser personident i JSON`() {
        val migrerTaskData = MigrerTaskData(personident = "12345678901")
        val lagretPayload = """{"personident":"12345678901"}"""

        assertThat(MigreringTask.TYPE.serialiser(migrerTaskData)).isEqualTo(lagretPayload)
        assertThat(MigreringTask.TYPE.deserialiser(lagretPayload)).isEqualTo(migrerTaskData)
    }
}
