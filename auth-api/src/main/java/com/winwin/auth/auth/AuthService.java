package com.winwin.auth.auth;

import java.util.Locale;
import java.util.UUID;

import com.winwin.auth.error.ApiException;
import com.winwin.auth.security.JwtService;
import com.winwin.auth.user.User;
import com.winwin.auth.user.UserRepository;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
public class AuthService {

    static final String INVALID_CREDENTIALS = "invalid credentials";
    static final String EMAIL_TAKEN = "email already registered";

    // A real bcrypt hash so a missing account still pays for a password compare.
    private static final String DUMMY_PASSWORD_HASH =
            "$2a$10$N9qo8uLOickgx2ZMRZoMyeIjZAgcfl7p92ldGxad68LJZdL17lhWy";

    private final UserRepository users;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final TransactionTemplate transactions;

    public AuthService(
            UserRepository users,
            PasswordEncoder passwordEncoder,
            JwtService jwtService,
            PlatformTransactionManager transactionManager) {
        this.users = users;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public RegisterResponse register(RegisterRequest request) {
        String email = normalize(request.email());
        String passwordHash = passwordEncoder.encode(request.password());
        try {
            return transactions.execute(status -> insert(email, passwordHash));
        } catch (DataIntegrityViolationException exception) {
            throw new ApiException(HttpStatus.CONFLICT, EMAIL_TAKEN);
        }
    }

    public TokenResponse login(LoginRequest request) {
        String email = normalize(request.email());
        User user = users.findByEmail(email).orElse(null);
        String hash = user == null ? DUMMY_PASSWORD_HASH : user.getPasswordHash();
        boolean passwordMatches = passwordEncoder.matches(request.password(), hash);
        if (user == null || !passwordMatches) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, INVALID_CREDENTIALS);
        }
        return new TokenResponse(jwtService.issue(user.getId()));
    }

    private RegisterResponse insert(String email, String passwordHash) {
        if (users.findByEmail(email).isPresent()) {
            throw new ApiException(HttpStatus.CONFLICT, EMAIL_TAKEN);
        }
        User user = users.saveAndFlush(new User(UUID.randomUUID(), email, passwordHash));
        return new RegisterResponse(user.getId(), user.getEmail());
    }

    private static String normalize(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
