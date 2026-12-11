package biohealthy;
import biohealthy.services.AuthDatabase;
import biohealthy.services.CajaDatabase;
import biohealthy.services.ClinicaDatabase;
import biohealthy.services.EnfermeriaDatabase;
import biohealthy.services.HistoriaClinicaDatabase;
import biohealthy.services.StockDatabase;
import biohealthy.services.RecetaDatabase;
import java.awt.Desktop;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.sql.SQLException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.client.JdkClientHttpRequestFactory;

@SpringBootApplication
public class WebLoginApplication {
    public static void main(String[] args) {
        SpringApplication.run(WebLoginApplication.class, args);
    }

    @Bean
    AuthDatabase authDatabase(
            Environment environment,
            @Value("${app.totp.clock-offset-seconds:0}") long clockOffsetSeconds)
            throws SQLException, IOException {
        if (clockOffsetSeconds != 0 && !environment.acceptsProfiles(Profiles.of("local"))) {
            throw new IllegalStateException("El desfase TOTP solo se permite con el perfil local.");
        }
        if (clockOffsetSeconds < -3600 || clockOffsetSeconds > 3600) {
            throw new IllegalArgumentException("El desfase TOTP no puede superar una hora.");
        }
        return new AuthDatabase(Math.multiplyExact(clockOffsetSeconds, 1000L));
    }

    @Bean
    ClinicaDatabase clinicaDatabase() throws SQLException, IOException {
        return new ClinicaDatabase();
    }

    @Bean
    CajaDatabase cajaDatabase(ClinicaDatabase clinicaDatabase) throws SQLException {
        return new CajaDatabase(clinicaDatabase);
    }

    @Bean
    StockDatabase stockDatabase(ClinicaDatabase clinicaDatabase) throws SQLException {
        return new StockDatabase(clinicaDatabase);
    }

    @Bean
    RecetaDatabase recetaDatabase(ClinicaDatabase clinicaDatabase) throws SQLException {
        return new RecetaDatabase(clinicaDatabase);
    }

    @Bean
    EnfermeriaDatabase enfermeriaDatabase(ClinicaDatabase clinicaDatabase) throws SQLException {
        return new EnfermeriaDatabase(clinicaDatabase);
    }

    @Bean
    HistoriaClinicaDatabase historiaClinicaDatabase(ClinicaDatabase clinicaDatabase) throws SQLException {
        return new HistoriaClinicaDatabase(clinicaDatabase);
    }

    @Bean
    RestClientCustomizer captchaClientTimeouts() {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return builder -> builder.requestFactory(requestFactory);
    }

    @EventListener(ApplicationReadyEvent.class)
    public void openBrowser() {
        String url = "http://localhost:8080";
        try {
            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            } else {
                Runtime.getRuntime().exec(new String[]{"cmd", "/c", "start", url});
            }
        } catch (IOException e) {
            System.err.println("No se pudo abrir el navegador: " + e.getMessage());
        }
    }
}
