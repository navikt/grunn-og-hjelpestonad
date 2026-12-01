package no.nav.grunn.og.hjelpestonad.config

import no.nav.grunn.og.hjelpestonad.security.Rolle
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.context.annotation.Primary
import org.springframework.context.annotation.Profile
import org.springframework.core.convert.converter.Converter
import org.springframework.security.authentication.AbstractAuthenticationToken
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity
import org.springframework.security.config.annotation.web.builders.HttpSecurity
import org.springframework.security.core.authority.SimpleGrantedAuthority
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken
import org.springframework.security.web.SecurityFilterChain
import org.springframework.stereotype.Component
import org.springframework.web.cors.CorsConfiguration
import org.springframework.web.cors.CorsConfigurationSource
import org.springframework.web.cors.UrlBasedCorsConfigurationSource

@Configuration
@EnableMethodSecurity(prePostEnabled = true)
@Profile("local-mock")
open class MockSecurityConfig {
    @Bean
    @Primary
    open fun mockSecurityFilterChain(http: HttpSecurity): SecurityFilterChain {
        http
            .cors { it.configurationSource(mockCorsConfigurationSource()) }
            .authorizeHttpRequests { auth ->
                auth
                    .requestMatchers(
                        "/internal/**",
                        "/actuator/**",
                        "/swagger-ui/**",
                        "/v3/api-docs/**",
                        "/swagger-ui.html",
                    ).permitAll()
                    .anyRequest()
                    .authenticated()
            }.oauth2ResourceServer { oauth2 ->
                oauth2.jwt { jwt ->
                    jwt.jwtAuthenticationConverter(MockJwtAuthenticationConverter())
                }
            }.csrf { it.disable() }

        return http.build()
    }

    @Bean
    open fun mockCorsConfigurationSource(): CorsConfigurationSource {
        val configuration = CorsConfiguration()
        configuration.allowedOrigins = listOf("*")
        configuration.allowedMethods = listOf("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH")
        configuration.allowedHeaders = listOf("*")
        configuration.maxAge = 3600L

        val source = UrlBasedCorsConfigurationSource()
        source.registerCorsConfiguration("/**", configuration)
        return source
    }
}

@Component
@Profile("local-mock")
@Primary
class MockJwtAuthenticationConverter : Converter<Jwt, AbstractAuthenticationToken> {
    private val logger = LoggerFactory.getLogger(javaClass)

    // Rollene kommer fra gruppene i tokenet, som i dev. Mock-brukerne i docker-compose.yml bestemmer dem.
    override fun convert(jwt: Jwt): AbstractAuthenticationToken {
        val navIdent = jwt.getClaimAsString("NAVident") ?: "Z999999"
        val grupper = jwt.getClaimAsStringList("groups") ?: emptyList()
        val roller = Rolle.fraAzureGrupper(grupper)
        logger.info("MockJwtAuthenticationConverter: Autentiserer bruker $navIdent med roller: ${roller.joinToString(", ")}")

        val authorities = roller.map { SimpleGrantedAuthority(it.authority()) }

        return JwtAuthenticationToken(jwt, authorities, navIdent)
    }
}
