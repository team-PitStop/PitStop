package com.pitstop.backend.auth;

import com.pitstop.backend.guest.GuestService;
import jakarta.servlet.http.HttpServletRequest;

import com.pitstop.backend.user.User;
import com.pitstop.backend.user.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/auth")
@CrossOrigin(origins = "http://localhost:5173")
public class AuthController {

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private JwtService jwtService;

    private final BCryptPasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    @Autowired
    private GuestService guestService;

    /** specs/001-guest-garage: a private sample garage with no account. */
    @PostMapping("/guest")
    public ResponseEntity<?> guest(HttpServletRequest http) {
        if (guestService.throttled(clientIp(http))) {
            return ResponseEntity.status(429).body(Map.of("error", "Too many guest garages from this network. Try again later or sign up."));
        }
        guestService.maybePurge();
        User guest = guestService.createGuestWithSampleCar();
        return ResponseEntity.ok(Map.of(
            "token", jwtService.generateToken(guest.getEmail()),
            "guest", true
        ));
    }

    /** Heroku's router appends the real client address as the last X-Forwarded-For entry. */
    private static String clientIp(HttpServletRequest http) {
        String fwd = http.getHeader("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) {
            String[] parts = fwd.split(",");
            return parts[parts.length - 1].trim();
        }
        return http.getRemoteAddr();
    }

    @PostMapping("/register")
    public ResponseEntity<?> register(@RequestBody Map<String, String> request, Authentication authentication) {
        String email = request.get("email");
        String password = request.get("password");

        if (email == null || email.isBlank() || email.trim().toLowerCase().endsWith("@" + GuestService.EMAIL_DOMAIN)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please enter a valid email"));
        }

        if (userRepository.existsByEmail(email)) {
            return ResponseEntity.badRequest().body(Map.of("error", "Email already in use"));
        }

        if (password == null || password.length() < 8) {
            return ResponseEntity.badRequest().body(Map.of("error", "Password must be at least 8 characters"));
        }

        String hashedPassword = passwordEncoder.encode(password);
        User newUser;
        Optional<User> guest = guestService.isGuest(authentication)
                ? userRepository.findByEmail(authentication.getName()).filter(User::isGuest)
                : Optional.empty();
        if (guest.isPresent()) {
            // Convert in place: same id, so the guest's garage stays.
            newUser = guestService.convert(guest.get(), email, hashedPassword);
        } else {
            newUser = new User(email, hashedPassword);
            userRepository.save(newUser);
        }

        // --- US-1b: Generate token immediately on signup ---
        String token = jwtService.generateToken(newUser.getEmail());
        return ResponseEntity.ok(Map.of(
            "message", "User registered successfully!",
            "token", token,
            "email", newUser.getEmail()
        ));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody Map<String, String> request) {
        String email = request.get("email");
        String password = request.get("password");

        guestService.maybePurge();
        Optional<User> user = email == null ? Optional.empty() : userRepository.findByEmail(email);
        if (user.isEmpty() || password == null
                || !passwordEncoder.matches(password, user.get().getPasswordHash())) {
            return ResponseEntity.status(401).body(Map.of("error", "Invalid email or password"));
        }

        String token = jwtService.generateToken(user.get().getEmail());
        return ResponseEntity.ok(Map.of("token", token, "email", user.get().getEmail()));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(Authentication authentication) {
        return ResponseEntity.ok(Map.of("email", authentication.getName(),
                "guest", guestService.isGuest(authentication)));
    }
}