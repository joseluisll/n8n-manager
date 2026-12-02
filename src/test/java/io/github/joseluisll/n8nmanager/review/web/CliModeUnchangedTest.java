package io.github.joseluisll.n8nmanager.review.web;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.web.context.WebApplicationContext;

import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * US-12.3: without the server profile the application keeps its CLI
 * shape — no servlet listener, exactly as before US-12.
 */
@SpringBootTest(webEnvironment = WebEnvironment.NONE)
class CliModeUnchangedTest {

    @Autowired
    private ConfigurableApplicationContext context;

    @Test
    void cliModeStaysNonWeb() {
        assertFalse(context instanceof WebApplicationContext,
                "the CLI must not boot a servlet container");
    }
}
