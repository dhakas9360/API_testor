package com.pulsewatch.login;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import java.nio.charset.StandardCharsets;

record SignUpForm(@NotBlank @Email @Size(max = 254) String email, String password) {

    private static final int MAX_BYTES = 72; // bcrypt can't use more

    boolean hasValidPassword() {
        return password != null
                && password.strip().length() >= LoginProperties.MIN_LENGTH
                && password.getBytes(StandardCharsets.UTF_8).length <= MAX_BYTES;
    }

    @Override
    public String toString() {
        return "SignUpForm[email=" + email + "]";
    }
}
