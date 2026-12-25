package com.pulsewatch.login;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.pulsewatch.common.ServerAddress;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class LoginRulesTest {

    @ParameterizedTest
    @ValueSource(strings = {"", "0.0.0.0", "::", "192.168.1.5"})
    void aServerOthersCanReachDoesNotStartWithoutAPassword(String address) {
        LoginProperties noPassword = new LoginProperties("admin", "", false);

        assertThatThrownBy(() -> new SecurityConfig().securityFilterChain(
                        null, noPassword, new ServerAddress(address), null))
                .hasMessageContaining("LOGIN_PASSWORD must be set");
    }

    @ParameterizedTest
    @ValueSource(strings = {"127.0.0.1", "::1", "localhost"})
    void recognisesAServerOnlyThisComputerCanReach(String address) {
        assertThat(new ServerAddress(address).isLocalOnly()).isTrue();
    }

    @Test
    void refusesAShortPasswordWithoutRevealingIt() {
        assertThatThrownBy(() -> new LoginProperties("admin", "hunter2", false))
                .hasMessageContaining("at least 12 characters")
                .hasMessageNotContaining("hunter2");
        assertThat(new LoginProperties("admin", "a-long-password", false).toString()).doesNotContain("a-long-password");
    }
}
