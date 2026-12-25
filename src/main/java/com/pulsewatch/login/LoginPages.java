package com.pulsewatch.login;

import jakarta.validation.Valid;
import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.stereotype.Controller;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** The pages for signing in and signing up. They only show fixed texts, never anything a visitor typed. */
@Controller
class LoginPages {

    private static final String SIGN_UP_LINK = "<p>New here? <a href=\"/signup\">Create an account</a></p>";
    private static final Map<String, String> LOGIN_MESSAGES = Map.of(
            "error", "<p class=\"notice\" role=\"alert\">That email or password is not right.</p>",
            "logout", "<p role=\"status\">You are logged out.</p>",
            "registered", "<p role=\"status\">Your account is ready. Log in to start.</p>");
    private static final Map<String, String> SIGN_UP_ERRORS = Map.of(
            "email", "Enter a valid email address.",
            "password", "Use a password of 12 to 72 characters.",
            "taken", "This email address already has an account.");

    private final LoginProperties login;
    private final Accounts accounts;
    private final String loginPage = read("pages/login.html");
    private final String signUpPage = read("pages/signup.html");

    LoginPages(LoginProperties login, Accounts accounts) {
        this.login = login;
        this.accounts = accounts;
    }

    @GetMapping("/login")
    ResponseEntity<String> login(@RequestParam Map<String, String> parameters, CsrfToken csrf) {
        if (!login.isEnabled()) {
            return redirect("/");
        }
        String message = LOGIN_MESSAGES.entrySet().stream()
                .filter(entry -> parameters.containsKey(entry.getKey()))
                .map(Map.Entry::getValue)
                .findFirst().orElse("");
        return page(loginPage, csrf, message, login.signUp() ? SIGN_UP_LINK : "");
    }

    @GetMapping("/signup")
    ResponseEntity<String> signUp(@RequestParam(defaultValue = "") String error, CsrfToken csrf) {
        if (!canSignUp()) {
            return redirect("/login");
        }
        String message = SIGN_UP_ERRORS.get(error);
        return page(signUpPage, csrf, message == null ? "" : "<p class=\"notice\" role=\"alert\">" + message + "</p>", "");
    }

    @PostMapping("/signup")
    ResponseEntity<String> signUp(@Valid @ModelAttribute SignUpForm form, BindingResult result) {
        if (!canSignUp()) {
            return redirect("/login");
        }
        if (result.hasErrors()) {
            return redirect("/signup?error=email");
        }
        if (!form.hasValidPassword()) {
            return redirect("/signup?error=password");
        }
        return redirect(accounts.signUp(form.email(), form.password()) ? "/login?registered" : "/signup?error=taken");
    }

    private boolean canSignUp() {
        return login.isEnabled() && login.signUp();
    }

    private static ResponseEntity<String> page(String template, CsrfToken csrf, String message, String link) {
        return ResponseEntity.ok()
                .contentType(new MediaType(MediaType.TEXT_HTML, StandardCharsets.UTF_8))
                .body(template.replace("{{csrf}}", csrf.getToken())
                        .replace("{{message}}", message)
                        .replace("{{link}}", link));
    }

    private static ResponseEntity<String> redirect(String path) {
        return ResponseEntity.status(HttpStatus.FOUND).location(URI.create(path)).build();
    }

    private static String read(String path) {
        try {
            return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new IllegalStateException(path + " is missing from the application", e);
        }
    }
}
