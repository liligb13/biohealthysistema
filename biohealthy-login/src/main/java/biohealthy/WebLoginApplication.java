package biohealthy;

import biohealthy.services.AuthDatabase;
import java.io.IOException;
import java.net.http.HttpClient;
import java.sql.SQLException;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.http.client.JdkClientHttpRequestFactory;

@SpringBootApplication
public class WebLoginApplication {
    public static void main(String[] args) {
        SpringApplication.run(WebLoginApplication.class, args);
    }

    @Bean
    AuthDatabase authDatabase(
            @Value("${app.totp.clock-offset-millis:0}") long totpClockOffsetMillis)
            throws SQLException, IOException {
        return new AuthDatabase(totpClockOffsetMillis);
    }

    @Bean
    RestClientCustomizer captchaClientTimeouts() {
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build());
        requestFactory.setReadTimeout(Duration.ofSeconds(5));
        return builder -> builder.requestFactory(requestFactory);
    }
}
