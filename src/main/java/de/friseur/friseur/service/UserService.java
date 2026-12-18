package de.friseur.friseur.service;

import de.friseur.friseur.model.User;
import de.friseur.friseur.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.nio.charset.StandardCharsets;
import jakarta.validation.Validator;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {
    private static final Logger logger = LoggerFactory.getLogger(UserService.class);

    @Autowired
    private final UserRepository userRepository;
    @Autowired
    private final PasswordEncoder passwordEncoder;
    private final Validator validator;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder, Validator validator) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.validator = validator;
    }

    public boolean existsByEmail(String email) {
        return userRepository.findByEmail(email).isPresent();
    }
    public boolean existsByPhone(String phone) {
        return userRepository.findByPhone(phone).isPresent();
    }
    @Transactional
    public boolean registerUser(String username, String email, String phone, String password, String confirmPassword) {
        username = username == null ? null : username.trim();
        email = email == null ? null : email.trim();
        phone = phone == null || phone.isBlank() ? null : phone.trim();
        var violations = validator.validate(new Registration(username, email, phone, password));
        if (!violations.isEmpty()) {
            throw new IllegalArgumentException(violations.stream()
                    .map(violation -> violation.getMessage()).sorted().findFirst().orElseThrow());
        }
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("Password must be at most 72 UTF-8 bytes.");
        }
        if (!password.equals(confirmPassword)) {
            logger.warn("User registration failed: passwords do not match for username {}", username);
            throw new IllegalArgumentException("Passwords do not match!");
        }

        if (existsByEmail(email)) {
            logger.warn("User registration failed: email {} already exists", email);
            throw new IllegalArgumentException("User with this email already exists!");
        }
        if (phone != null && !phone.isBlank() && existsByPhone(phone)) {
            logger.warn("User registration failed: phone {} already exists", phone);
            throw new IllegalArgumentException("User with this phone number already exists!");
        }

        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPhone(phone);
        user.setPassword(passwordEncoder.encode(password));
        user.setRoles(Set.of("ROLE_USER"));

        try {
            userRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException e) {
            throw new IllegalArgumentException("An account with this email or phone already exists.", e);
        }
        logger.info("User registered successfully: username {}: email: {}", username, email);
        return true;
    }

    public boolean loginUser(String email, String password) {
        User user = userRepository.findByEmail(email).orElse(null);
        if (user != null && passwordEncoder.matches(password, user.getPassword())) {
            logger.info("User {} logged in successfully", email);
            return true;
        } else {
            logger.warn("Failed login attempt for user {}", email);
            return false;
        }
    }
}
