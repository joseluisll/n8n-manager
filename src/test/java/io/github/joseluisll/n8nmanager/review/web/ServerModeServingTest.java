package io.github.joseluisll.n8nmanager.review.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.web.ServerProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.context.WebApplicationContext;

import java.net.InetAddress;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;

/**
 * US-12.3: the server profile boots a servlet listener bound to the
 * loopback interface only, on an operator-configured port.
 */
@SpringBootTest(webEnvironment = WebEnvironment.RANDOM_PORT,
        properties = "spring.shell.interactive.enabled=false")
@ActiveProfiles("server")
class ServerModeServingTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ServerProperties serverProperties;

    @Test
    void serverProfileBootsAServletWebApplication() {
        assertInstanceOf(WebApplicationContext.class, context);
    }

    @Test
    void listenerBindsLoopbackOnly() throws Exception {
        assertEquals(InetAddress.getByName("127.0.0.1"), serverProperties.getAddress(),
                "server mode must bind the loopback interface only");
    }
}
