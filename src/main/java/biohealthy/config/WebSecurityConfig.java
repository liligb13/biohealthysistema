package biohealthy.config;

import biohealthy.models.Permission;
import biohealthy.services.AuthDatabase;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

@Configuration
public class WebSecurityConfig {
    @Bean
    SecurityContextRepository securityContextRepository() {
        return new HttpSessionSecurityContextRepository();
    }

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http,
            SecurityContextRepository securityContextRepository,
            AuthDatabase authDatabase) throws Exception {
        http
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/", "/login", "/login/verificar", "/login/configurar-2fa",
                                "/login/cambiar-contrasena", "/error", "/favicon.ico",
                                "/logo.png", "/icono-usuario.png", "/icono-contrasena.png")
                        .permitAll()
                        .requestMatchers("/admin/auditoria").hasAuthority(Permission.VER_AUDITORIA.name())
                        .requestMatchers("/admin/**").hasAuthority(Permission.ADMINISTRAR_USUARIOS.name())
                        .requestMatchers("/expedientes/*/historia")
                        .hasAuthority(Permission.ESCRIBIR_HISTORIA_CLINICA.name())
                        .requestMatchers("/expedientes/recetas", "/expedientes/recetas/**")
                        .hasAuthority(Permission.GESTIONAR_RECETAS.name())
                        .requestMatchers("/expedientes/**").hasAuthority(Permission.VER_EXPEDIENTE_CLINICO.name())
                        .requestMatchers(HttpMethod.POST, "/enfermeria/**").hasAuthority(Permission.REGISTRAR_ENFERMERIA.name())
                        .requestMatchers("/enfermeria/**").hasAnyAuthority(Permission.REGISTRAR_ENFERMERIA.name(),
                                Permission.VER_ENFERMERIA.name())
                        .requestMatchers("/almacen/**").hasAuthority(Permission.GESTIONAR_INVENTARIO.name())
                        .requestMatchers("/caja/**", "/ajustes/**").hasAuthority(Permission.ADMINISTRAR_CLINICA.name())
                        .requestMatchers("/recepcion/**", "/agenda/**", "/pacientes/**").hasAuthority(Permission.GESTIONAR_CITAS.name())
                        .anyRequest()
                        .authenticated())
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .securityContext(context -> context.securityContextRepository(securityContextRepository))
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint(new LoginUrlAuthenticationEntryPoint("/login"))
                        .accessDeniedHandler((request, response, exception) -> {
                            var authentication = SecurityContextHolder.getContext().getAuthentication();
                            String user = authentication != null ? authentication.getName() : "anonimo";
                            try {
                                authDatabase.audit("ACCESS_DENIED", user, request.getRemoteAddr(),
                                        request.getRequestURI());
                            } catch (java.sql.SQLException sqlException) {
                                throw new IllegalStateException("No se pudo escribir en el registro de auditoría.",
                                        sqlException);
                            }
                            response.sendError(HttpServletResponse.SC_FORBIDDEN);
                        }))
                .sessionManagement(session -> session.sessionFixation(fixation -> fixation.changeSessionId()))
                .logout(logout -> logout
                        .logoutUrl("/logout")
                        .logoutSuccessUrl("/login?logout")
                        .invalidateHttpSession(true)
                        .deleteCookies("JSESSIONID"));
        return http.build();
    }
}
