package com.letsplay.auth;

import java.security.SecureRandom;
import org.springframework.stereotype.Component;

@Component
public class UserCodeGenerator {

    private static final int MAX_ATTEMPTS = 50;
    private final AccountRepository accounts;
    private final SecureRandom random = new SecureRandom();

    public UserCodeGenerator(AccountRepository accounts) {
        this.accounts = accounts;
    }

    /** Generates a unique 6-digit numeric user code (100000-999999). */
    public String generateUnique() {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            String candidate = String.valueOf(100000 + random.nextInt(900_000));
            if (!accounts.existsByUserCode(candidate)) {
                return candidate;
            }
        }
        throw new IllegalStateException("Không thể tạo mã người dùng duy nhất.");
    }
}
