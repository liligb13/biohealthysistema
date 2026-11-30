package biohealthy.services;

import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

@Service
public class TurnstileVerifier {
    static final String VERIFY_URL = "https://challenges.cloudflare.com/turnstile/v0/siteverify";
    private static final Logger LOGGER = LoggerFactory.getLogger(TurnstileVerifier.class);
    private final String secretKey;
    private final Set<String> allowedHostnames;
    private final RestClient restClient;

    public enum Verification {
        VERIFIED, REJECTED, NOT_CONFIGURED, SERVICE_ERROR
    }

    public TurnstileVerifier(
            RestClient.Builder builder,
            @Value("${app.turnstile.secret-key:}") String secretKey,
            @Value("${app.turnstile.allowed-hostnames:localhost,127.0.0.1}") String allowedHostnames) {
        this.secretKey = secretKey.trim();
        this.allowedHostnames = Arrays.stream(allowedHostnames.split(","))
                .map(String::trim)
                .filter(host -> !host.isEmpty())
                .map(host -> host.toLowerCase(Locale.ROOT))
                .collect(Collectors.toUnmodifiableSet());
        this.restClient = builder.build();
    }

    public Verification verify(String responseToken, String remoteIp) {
        if (secretKey.isEmpty() || allowedHostnames.isEmpty()) {
            return Verification.NOT_CONFIGURED;
        }
        if (responseToken == null || responseToken.isBlank() || responseToken.length() > 2048) {
            return Verification.REJECTED;
        }

        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("secret", secretKey);
        form.add("response", responseToken);
        if (remoteIp != null && !remoteIp.isBlank()) {
            form.add("remoteip", remoteIp);
        }

        try {
            CloudflareResponse response = restClient.post()
                    .uri(VERIFY_URL)
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(form)
                    .retrieve()
                    .body(CloudflareResponse.class);
            if (response != null
                    && response.success()
                    && response.hostname() != null
                    && allowedHostnames.contains(response.hostname().toLowerCase(Locale.ROOT))) {
                return Verification.VERIFIED;
            }
            return Verification.REJECTED;
        } catch (RestClientException exception) {
            LOGGER.error("No se pudo verificar Turnstile con Cloudflare.", exception);
            return Verification.SERVICE_ERROR;
        }
    }

    public boolean isConfigured() {
        return !secretKey.isEmpty() && !allowedHostnames.isEmpty();
    }

    private record CloudflareResponse(boolean success, String hostname) {
    }
}
