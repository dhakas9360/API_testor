package com.pulsewatch.monitor;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.pulsewatch.TestDatabase;
import com.pulsewatch.common.SecretCipher;
import java.util.List;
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
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/** Login headers, editing, pausing and deleting. */
@SpringBootTest(properties = "pulsewatch.scheduling.enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class MonitorEditingTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private SecretCipher cipher;

    @Autowired
    private MonitorSchedule schedule;

    private Long id;

    @BeforeEach
    void registerOne() throws Exception {
        TestDatabase.clear(jdbc);
        send(post("/api/v1/monitors"), "https://example.com/a", "{\"TOKEN\": \"first-secret\", \"USERID\": \"42\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.headerNames", contains("TOKEN", "USERID")))
                .andExpect(content().string(not(containsString("first-secret"))));
        id = jdbc.queryForObject("SELECT id FROM monitors", Long.class);
    }

    @Test
    void storesHeaderValuesEncryptedAndNeverReturnsThem() throws Exception {
        assertThat(stored("TOKEN")).doesNotContain("first-secret");
        assertThat(cipher.decrypt(stored("TOKEN"))).isEqualTo("first-secret");
        for (String path : List.of("/api/v1/monitors", "/api/v1/monitors/" + id)) {
            mvc.perform(get(path)).andExpect(status().isOk())
                    .andExpect(content().string(containsString("TOKEN")))
                    .andExpect(content().string(not(containsString("first-secret"))))
                    .andExpect(content().string(not(containsString(stored("TOKEN")))));
        }
    }

    @Test
    void editReplacesKeepsAndRemovesHeaders() throws Exception {
        String userId = stored("USERID");
        edit("https://example.com/b", "{\"token\": \"second-secret\", \"USERID\": null}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.url").value("https://example.com/b"));
        assertThat(cipher.decrypt(jdbc.queryForObject(
                "SELECT encrypted_value FROM monitor_headers WHERE LOWER(name) = 'token'", String.class)))
                .isEqualTo("second-secret");
        assertThat(stored("USERID")).isEqualTo(userId);

        edit("https://example.com/b", "{\"USERID\": null}").andExpect(jsonPath("$.headerNames", contains("USERID")));
        edit("https://example.com/b", "null").andExpect(jsonPath("$.headerNames", contains("USERID")));
        edit("https://example.com/b", "{}").andExpect(jsonPath("$.headerNames", empty()));
    }

    @ParameterizedTest
    @ValueSource(strings = {"https://evil.example/a", "http://example.com/a", "https://example.com:8443/a"})
    void savedHeadersCannotBeRedirectedToAnotherServer(String url) throws Exception {
        for (String headers : List.of("{\"TOKEN\": null}", "null")) {
            edit(url, headers).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.headers").value(containsString("different server")));
        }
        mvc.perform(get("/api/v1/monitors/" + id)).andExpect(jsonPath("$.url").value("https://example.com/a"));

        edit(url, "{\"TOKEN\": \"new-secret\"}").andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "{\"Bad Name\": \"abcdefgh\"}", "{\"Host\": \"abcdefgh\"}", "{\"X-A\": \"abcdefgh\\r\\nX-B: 1\"}",
            "{\"X-A\": \"\"}", "{\"X-A\": \"abcdefgh\", \"x-a\": \"abcdefgh\"}"})
    void rejectsInvalidHeadersWithoutRepeatingTheValue(String headers) throws Exception {
        send(post("/api/v1/monitors"), "https://example.com", headers)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.headers").isNotEmpty())
                .andExpect(content().string(not(containsString("abcdefgh"))));
    }

    @Test
    void editMakesTheMonitorDue() throws Exception {
        assertThat(schedule.claimDue(10)).hasSize(1);
        assertThat(schedule.claimDue(10)).isEmpty();
        edit("https://example.com/b", "null").andExpect(status().isOk());
        assertThat(schedule.claimDue(10)).singleElement().satisfies(target -> {
            assertThat(target.url()).isEqualTo("https://example.com/b");
            assertThat(cipher.decrypt(target.encryptedHeaders().get("TOKEN"))).isEqualTo("first-secret");
        });
    }

    @Test
    void pausedMonitorIsNotCheckedUntilResumed() throws Exception {
        assertThat(schedule.claimDue(10)).hasSize(1);
        setEnabled(false).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
        jdbc.update("UPDATE monitors SET next_check_at = '2020-01-01 00:00:00'");
        assertThat(schedule.claimDue(10)).isEmpty();

        jdbc.update("UPDATE monitors SET next_check_at = '2099-01-01 00:00:00'");
        setEnabled(true).andExpect(jsonPath("$.enabled").value(true));
        assertThat(schedule.claimDue(10)).hasSize(1);
    }

    @Test
    void deleteRemovesTheMonitorAndEverythingThatBelongsToIt() throws Exception {
        jdbc.update("INSERT INTO check_results (monitor_id, checked_at, successful, latency_ms) VALUES (?, '2026-01-01', FALSE, 1)", id);
        jdbc.update("INSERT INTO incidents (monitor_id, open_monitor_id, started_at, detected_at, reason) VALUES (?, ?, '2026-01-01', '2026-01-01', 'x')", id, id);
        jdbc.update("""
                INSERT INTO notifications (incident_id, recipient, subject, body, status, attempts, next_attempt_at, created_at)
                SELECT id, 'a@example.com', 's', 'b', 'PENDING', 0, '2026-01-01', '2026-01-01' FROM incidents""");

        mvc.perform(delete("/api/v1/monitors/" + id)).andExpect(status().isNoContent());

        for (String table : List.of("monitors", "monitor_headers", "check_results", "incidents", "notifications")) {
            assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class)).as(table).isZero();
        }
        mvc.perform(delete("/api/v1/monitors/" + id)).andExpect(status().isNotFound());
        edit("https://example.com", "{}").andExpect(status().isNotFound());
        setEnabled(true).andExpect(status().isNotFound());
    }

    private String stored(String name) {
        return jdbc.queryForObject("SELECT encrypted_value FROM monitor_headers WHERE name = ?", String.class, name);
    }

    private ResultActions edit(String url, String headers) throws Exception {
        return send(put("/api/v1/monitors/" + id), url, headers);
    }

    private ResultActions setEnabled(boolean enabled) throws Exception {
        return mvc.perform(put("/api/v1/monitors/" + id + "/enabled")
                .contentType(MediaType.APPLICATION_JSON).content("{\"enabled\": " + enabled + "}"));
    }

    private ResultActions send(MockHttpServletRequestBuilder request, String url, String headers) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content("""
                {"name": "Orders API", "url": "%s", "headers": %s}
                """.formatted(url, headers)));
    }
}
