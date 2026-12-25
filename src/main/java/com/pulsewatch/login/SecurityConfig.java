package com.pulsewatch.login;

import com.pulsewatch.common.ServerAddress;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * The operator logs in with the username and password from the settings, and customers with their own accounts.
 * The login may be left out only while the server is local, and then every request is the operator's.
 */
@Configuration
class SecurityConfig {

    /** Called by other companies' servers, which have no login or CSRF token here. They sign their requests instead. */
    private static final String WEBHOOKS = "/webhooks/payments";

    @Bean
    SecurityFilterChain securityFilterChain(
            HttpSecurity http, LoginProperties login, ServerAddress address, Accounts accounts) {
        if (!login.isEnabled()) {
            if (!address.isLocalOnly()) {
                throw new IllegalStateException("Other computers can connect to this server, so LOGIN_PASSWORD must be set");
            }
            SignedInAccount operator = new SignedInAccount(accounts.operatorId(), login.username(), "");
            return http
                    .authorizeHttpRequests(requests -> requests.anyRequest().permitAll())
                    .anonymous(anonymous -> anonymous.principal(operator))
                    .csrf(csrf -> csrf.disable())
                    .build();
        }
        return http
                .authorizeHttpRequests(requests -> requests
                        .requestMatchers("/login", "/signup", "/dashboard.css").permitAll()
                        .requestMatchers(HttpMethod.POST, WEBHOOKS).permitAll()
                        .anyRequest().authenticated())
                // The dashboard needs a plain 401 from the API, not a redirect to the login page.
                .exceptionHandling(errors -> errors.defaultAuthenticationEntryPointFor(
                        new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED),
                        PathPatternRequestMatcher.withDefaults().matcher("/api/**")))
                .formLogin(form -> form.loginPage("/login").defaultSuccessUrl("/", true))
                .csrf(csrf -> {
                    csrf.spa();
                    csrf.ignoringRequestMatchers(WEBHOOKS);
                })
                .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return PasswordEncoderFactories.createDelegatingPasswordEncoder();
    }

    @Bean
    UserDetailsService users(LoginProperties login, PasswordEncoder encoder, Accounts accounts) {
        String operatorPassword = login.isEnabled() ? encoder.encode(login.password()) : null;
        return username -> {
            if (operatorPassword != null && username.equals(login.username())) {
                return new SignedInAccount(accounts.operatorId(), username, operatorPassword);
            }
            return accounts.findCustomer(username)
                    .map(account -> new SignedInAccount(account.getId(), account.getEmail(), account.getPasswordHash()))
                    .orElseThrow(() -> new UsernameNotFoundException("Unknown account"));
        };
    }
}
