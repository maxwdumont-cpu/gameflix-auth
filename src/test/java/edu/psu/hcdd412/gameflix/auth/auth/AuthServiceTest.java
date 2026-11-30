package edu.psu.hcdd412.gameflix.auth.auth;

import edu.psu.hcdd412.gameflix.auth.user.Role;
import edu.psu.hcdd412.gameflix.auth.user.User;
import edu.psu.hcdd412.gameflix.auth.user.UserRepository;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.TestPropertySource;

import java.util.List;

/**
 * Service-layer tests for AuthService (HCDD 412 "Backend Test" assignment).
 *
 * Unlike AuthApiTest, which goes through HTTP with MockMvc, these call the service bean
 * directly, so they test the business rules on their own: email normalization, the
 * duplicate-email rule enforced by the MySQL unique key, bcrypt hashing, and login.
 * Runs against the real gameflix_test MySQL database, rebuilt for each test run.
 */
@SpringBootTest
@TestPropertySource(properties = {
        "spring.datasource.url=${TEST_DB_URL:jdbc:mysql://localhost:3307/gameflix_test}",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "gameflix.cors.allowed-origin=http://localhost:3000"
})
class AuthServiceTest {

    private static final String PASSWORD = "Throwaway-Pass-123";

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository users;

    @BeforeEach
    void clean() {
        users.deleteAll();
    }

    @Test
    @DisplayName("register: saved user gets an id, the default USER role, and shows up in the user list")
    void register_ShouldSaveUserAndReturnList() {
        User saved = authService.register(new RegisterRequest("player.one@example.com", "Player One", PASSWORD));

        Assertions.assertNotNull(saved.getId());
        Assertions.assertEquals(Role.USER, saved.getRole());

        List<User> all = users.findAll();
        Assertions.assertFalse(all.isEmpty());
        Assertions.assertEquals(1, all.size());
    }

    @Test
    @DisplayName("register: email is trimmed and lower-cased before saving")
    void register_ShouldNormalizeEmail() {
        User saved = authService.register(new RegisterRequest("  Mixed.Case@Example.COM ", "Mixed Case", PASSWORD));

        Assertions.assertEquals("mixed.case@example.com", saved.getEmail());
        Assertions.assertTrue(users.findByEmail("mixed.case@example.com").isPresent());
    }

    @Test
    @DisplayName("register: same email in a different case is rejected, and no second row is written")
    void register_DuplicateEmail_ShouldThrow() {
        authService.register(new RegisterRequest("dup@example.com", "First", PASSWORD));

        Assertions.assertThrows(EmailAlreadyRegisteredException.class,
                () -> authService.register(new RegisterRequest("DUP@example.com", "Second", PASSWORD)));
        Assertions.assertEquals(1, users.count());
    }

    @Test
    @DisplayName("register: password is stored as a bcrypt cost-12 hash, never as plaintext")
    void register_ShouldStoreBcryptHash() {
        User saved = authService.register(new RegisterRequest("hash.check@example.com", "Hash Check", PASSWORD));

        String hash = saved.getPasswordHash();
        Assertions.assertNotEquals(PASSWORD, hash);
        Assertions.assertFalse(hash.contains(PASSWORD));
        Assertions.assertTrue(hash.startsWith("{bcrypt}$2a$12$"), "expected {bcrypt}$2a$12$ prefix");
    }

    @Test
    @DisplayName("login: right password returns a Bearer token, wrong password throws InvalidCredentials")
    void login_ShouldIssueTokenOnlyForCorrectPassword() {
        authService.register(new RegisterRequest("login.user@example.com", "Login User", PASSWORD));

        TokenResponse token = authService.login(new LoginRequest("Login.User@example.com", PASSWORD));
        Assertions.assertEquals("Bearer", token.tokenType());
        Assertions.assertFalse(token.accessToken().isBlank());
        Assertions.assertEquals(900, token.expiresIn());

        Assertions.assertThrows(InvalidCredentialsException.class,
                () -> authService.login(new LoginRequest("login.user@example.com", "Wrong-Pass-456")));
    }
}
