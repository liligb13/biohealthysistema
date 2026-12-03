package biohealthy.services;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class TurnstileVerifierTest {
    @Test
    void acceptsOnlySuccessfulCloudflareResponseFromAllowedHostname() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TurnstileVerifier verifier = new TurnstileVerifier(builder, "server-secret", "sistema.example.com");
        server.expect(requestTo(TurnstileVerifier.VERIFY_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(org.hamcrest.Matchers.allOf(
                        org.hamcrest.Matchers.containsString("secret=server-secret"),
                        org.hamcrest.Matchers.containsString("response=valid-token"),
                        org.hamcrest.Matchers.containsString("remoteip=203.0.113.9"))))
                .andRespond(withSuccess(
                        "{\"success\":true,\"hostname\":\"sistema.example.com\",\"error-codes\":[]}",
                        MediaType.APPLICATION_JSON));

        assertEquals(TurnstileVerifier.Verification.VERIFIED, verifier.verify("valid-token", "203.0.113.9"));
        server.verify();
    }

    @Test
    void rejectsSuccessfulResponseForUnexpectedHostname() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TurnstileVerifier verifier = new TurnstileVerifier(builder, "server-secret", "sistema.example.com");
        server.expect(requestTo(TurnstileVerifier.VERIFY_URL))
                .andRespond(withSuccess("{\"success\":true,\"hostname\":\"otro-sitio.example\"}",
                        MediaType.APPLICATION_JSON));

        assertEquals(TurnstileVerifier.Verification.REJECTED, verifier.verify("valid-token", null));
        server.verify();
    }

    @Test
    void rejectsFailedValidation() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        TurnstileVerifier verifier = new TurnstileVerifier(builder, "server-secret", "localhost");
        server.expect(requestTo(TurnstileVerifier.VERIFY_URL))
                .andRespond(withSuccess("{\"success\":false,\"error-codes\":[\"timeout-or-duplicate\"]}",
                        MediaType.APPLICATION_JSON));

        assertEquals(TurnstileVerifier.Verification.REJECTED, verifier.verify("used-token", null));
        server.verify();
    }

    @Test
    void notConfiguredAndMissingTokenNeverCallCloudflare() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        assertEquals(TurnstileVerifier.Verification.NOT_CONFIGURED,
                new TurnstileVerifier(builder, "", "localhost").verify("token", null));
        assertEquals(TurnstileVerifier.Verification.REJECTED,
                new TurnstileVerifier(builder, "server-secret", "localhost").verify(" ", null));
        server.verify();
    }
}
