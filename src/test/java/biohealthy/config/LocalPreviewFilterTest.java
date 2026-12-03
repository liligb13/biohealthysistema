package biohealthy.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

class LocalPreviewFilterTest {
    @Test
    void grantsMockPermissionsOnlyToLoopbackGetRequests() throws Exception {
        LocalPreviewFilter filter = new LocalPreviewFilter(true);
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Authentication> authentication = new AtomicReference<>();

        filter.doFilter(request, response,
                (servletRequest, servletResponse) ->
                        authentication.set(SecurityContextHolder.getContext().getAuthentication()));

        assertNotNull(authentication.get());
        assertEquals("Vista previa local", authentication.get().getName());
        assertTrue(authentication.get().getAuthorities().stream()
                .anyMatch(authority -> authority.getAuthority().equals("GESTIONAR_CITAS")));
        assertTrue(Boolean.TRUE.equals(request.getAttribute(LocalPreviewFilter.REQUEST_ATTRIBUTE)));
    }

    @Test
    void blocksWritesInLocalPreview() throws Exception {
        LocalPreviewFilter filter = new LocalPreviewFilter(true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/pacientes");
        request.setRemoteAddr("127.0.0.1");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, (servletRequest, servletResponse) -> {
            throw new AssertionError("Preview POST must not reach the application.");
        });

        assertEquals(405, response.getStatus());
    }

    @Test
    void doesNotGrantPreviewToRemoteRequestsOrWhenDisabled() throws Exception {
        assertNoPreviewAuthentication(new LocalPreviewFilter(true), "192.0.2.10");
        assertNoPreviewAuthentication(new LocalPreviewFilter(false), "127.0.0.1");
    }

    private static void assertNoPreviewAuthentication(LocalPreviewFilter filter, String remoteAddress)
            throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/app");
        request.setRemoteAddr(remoteAddress);
        MockHttpServletResponse response = new MockHttpServletResponse();
        AtomicReference<Authentication> authentication = new AtomicReference<>();

        filter.doFilter(request, response,
                (servletRequest, servletResponse) ->
                        authentication.set(SecurityContextHolder.getContext().getAuthentication()));

        assertFalse(Boolean.TRUE.equals(request.getAttribute(LocalPreviewFilter.REQUEST_ATTRIBUTE)));
        assertNull(authentication.get());
        SecurityContextHolder.clearContext();
    }
}
