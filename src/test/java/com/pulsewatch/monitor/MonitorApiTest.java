package com.pulsewatch.monitor;

import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pulsewatch.TestDatabase;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

@SpringBootTest(properties = "pulsewatch.scheduling.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class MonitorApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @BeforeEach
    void clearMonitors() {
        TestDatabase.clear(jdbc);
    }

    @Test
    void registersWithDefaultsAndCanBeReadBack() throws Exception {
        String location = register("""
                {"name": "Orders API", "url": "https://example.com/health"}
                """)
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", matchesPattern("/api/v1/monitors/\\d+")))
                .andReturn().getResponse().getHeader("Location");

        mvc.perform(get(location))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Orders API"))
                .andExpect(jsonPath("$.url").value("https://example.com/health"))
                .andExpect(jsonPath("$.method").value("GET"))
                .andExpect(jsonPath("$.expectedStatus").value(200))
                .andExpect(jsonPath("$.intervalSeconds").value(60))
                .andExpect(jsonPath("$.timeoutMs").value(5000))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.createdAt").isNotEmpty());
    }

    @Test
    void keepsSuppliedSettings() throws Exception {
        register("""
                {"name": "Ping", "url": "http://localhost:9000/ping", "method": "HEAD",
                 "expectedStatus": 204, "intervalSeconds": 300, "timeoutMs": 1500}
                """)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.method").value("HEAD"))
                .andExpect(jsonPath("$.expectedStatus").value(204))
                .andExpect(jsonPath("$.intervalSeconds").value(300))
                .andExpect(jsonPath("$.timeoutMs").value(1500));
    }

    @Test
    void listsRegisteredMonitors() throws Exception {
        register("""
                {"name": "First", "url": "https://example.com/1"}
                """);
        register("""
                {"name": "Second", "url": "https://example.com/2"}
                """);

        mvc.perform(get("/api/v1/monitors"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].name").value("First"))
                .andExpect(jsonPath("$[1].name").value("Second"));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "example.com/health", "ftp://example.com/file", "file:///etc/passwd",
            "https://", "https://user:secret@example.com", "not a url", ""})
    void rejectsInvalidUrls(String url) throws Exception {
        register("""
                {"name": "Bad", "url": "%s"}
                """.formatted(url))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.url").isNotEmpty());

        mvc.perform(get("/api/v1/monitors")).andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void reportsEveryInvalidField() throws Exception {
        register("""
                {"url": "https://example.com", "expectedStatus": 99, "intervalSeconds": 5, "timeoutMs": 60000}
                """)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").isNotEmpty())
                .andExpect(jsonPath("$.errors.expectedStatus").isNotEmpty())
                .andExpect(jsonPath("$.errors.intervalSeconds").isNotEmpty())
                .andExpect(jsonPath("$.errors.timeoutMs").isNotEmpty());
    }

    @Test
    void rejectsUnsupportedMethod() throws Exception {
        register("""
                {"name": "Unsafe", "url": "https://example.com", "method": "DELETE"}
                """)
                .andExpect(status().isBadRequest());
    }

    @Test
    void returnsNotFoundForUnknownMonitor() throws Exception {
        mvc.perform(get("/api/v1/monitors/999999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Monitor 999999 not found"));
    }

    @Test
    void servesTheDashboard() throws Exception {
        mvc.perform(get("/")).andExpect(status().isOk()).andExpect(forwardedUrl("index.html"));
        mvc.perform(get("/dashboard.js")).andExpect(status().isOk());
        mvc.perform(get("/curl.js")).andExpect(status().isOk());
        mvc.perform(get("/dashboard.css")).andExpect(status().isOk());
    }

    private ResultActions register(String json) throws Exception {
        return mvc.perform(post("/api/v1/monitors").contentType(MediaType.APPLICATION_JSON).content(json));
    }
}
