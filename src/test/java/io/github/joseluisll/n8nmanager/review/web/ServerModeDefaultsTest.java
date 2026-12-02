package io.github.joseluisll.n8nmanager.review.web;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;

import java.util.Properties;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * US-12.3: the shipped server-mode defaults — loopback binding,
 * documented port, servlet type, headless shell — and the guarantee
 * that the CLI default stays non-web.
 */
class ServerModeDefaultsTest {

    private static Properties load(String location) {
        YamlPropertiesFactoryBean factory = new YamlPropertiesFactoryBean();
        factory.setResources(new ClassPathResource(location));
        return factory.getObject();
    }

    @Test
    void serverProfileShipsLoopbackDefaultPortAndHeadlessShell() {
        Properties server = load("application-server.yml");
        assertEquals("servlet", server.getProperty("spring.main.web-application-type"));
        assertEquals("127.0.0.1", server.getProperty("server.address"));
        assertEquals("8090", server.getProperty("server.port"));
        assertEquals("false", server.getProperty("spring.shell.interactive.enabled"));
    }

    @Test
    void cliDefaultStaysNonWeb() {
        Properties cli = load("application.yml");
        assertEquals("none", cli.getProperty("spring.main.web-application-type"),
                "without the server profile the CLI must keep web-application-type none");
    }
}
