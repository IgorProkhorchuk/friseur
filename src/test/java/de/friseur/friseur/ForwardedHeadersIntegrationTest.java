package de.friseur.friseur;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "server.forward-headers-strategy=native")
class ForwardedHeadersIntegrationTest {
    @LocalServerPort int port;

    @Test
    void trustedProxyHttpsHeaderPreservesHttpsLoginRedirect() throws Exception {
        try (var client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build()) {
            var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/user/appointments/dashboard"))
                    .header("X-Forwarded-Proto", "https")
                    .header("X-Forwarded-Port", "443")
                    .GET().build();
            var response = client.send(request, HttpResponse.BodyHandlers.discarding());
            assertEquals(302, response.statusCode());
            URI location = URI.create(response.headers().firstValue("Location").orElseThrow());
            assertEquals("https", location.getScheme());
            assertEquals("/login", location.getPath());
        }
    }
}
