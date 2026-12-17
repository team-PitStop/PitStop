package com.pitstop.backend.guest;

import com.pitstop.backend.user.User;
import com.pitstop.backend.user.UserRepository;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HexFormat;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * specs/001-guest-garage: lets a visitor try Pit Stop with their own private
 * garage and no account. Guests are ordinary users rows with a placeholder
 * email, so every existing query keeps working, and registering converts the
 * same row in place. Clean-up runs lazily from login and guest start, at most
 * once an hour, never on a timer, so Neon can still scale to zero.
 */
@Service
public class GuestService {

    public static final String EMAIL_DOMAIN = "guest.pitstop.invalid";
    /** Matches the JWT lifetime plus a day; a guest has no password, so once the token lapses the garage can't be reopened. */
    static final Duration TTL = Duration.ofDays(2);
    public static final int MAX_VEHICLES = 2;
    public static final int MAX_ENTRIES = 30;
    static final int STARTS_PER_IP_PER_HOUR = 5;

    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Deque<Instant>> startsByIp = new ConcurrentHashMap<>();
    private volatile Instant lastPurge = Instant.EPOCH;

    public GuestService(UserRepository users, JdbcTemplate jdbc) {
        this.users = users;
        this.jdbc = jdbc;
    }

    /** True when this IP has already started its hourly share of guest garages. */
    public synchronized boolean throttled(String ip) {
        Instant now = Instant.now();
        Deque<Instant> hits = startsByIp.computeIfAbsent(ip, k -> new ArrayDeque<>());
        while (!hits.isEmpty() && hits.peekFirst().isBefore(now.minus(Duration.ofHours(1)))) {
            hits.pollFirst();
        }
        if (hits.size() >= STARTS_PER_IP_PER_HOUR) {
            return true;
        }
        hits.addLast(now);
        return false;
    }

    void resetLimits() {
        startsByIp.clear();
        lastPurge = Instant.EPOCH;
    }

    @Transactional
    public User createGuestWithSampleCar() {
        byte[] id = new byte[8];
        random.nextBytes(id);
        byte[] secret = new byte[24];
        random.nextBytes(secret);
        User guest = new User("guest-" + HexFormat.of().formatHex(id) + "@" + EMAIL_DOMAIN,
                encoder.encode(HexFormat.of().formatHex(secret)));
        guest.setGuest(true);
        guest.setGuestExpiresAt(OffsetDateTime.now(ZoneOffset.UTC).plus(TTL));
        users.save(guest);
        seedSampleCar(guest.getId());
        return guest;
    }

    private void seedSampleCar(long userId) {
        LocalDate today = LocalDate.now(ZoneOffset.UTC);
        Long vehicleId = jdbc.queryForObject(
                "INSERT INTO vehicles (make, model, year, mileage, nickname, user_id) "
                        + "VALUES ('Honda', 'Civic', 2018, 52300, 'Sample car', ?) RETURNING id",
                Long.class, userId);
        jdbc.update("INSERT INTO service_entries (vehicle_id, service_type, service_date, mileage, cost, notes, created_by) "
                        + "VALUES (?, 'OIL_CHANGE', ?, 49500, 59.99, 'Synthetic 0W-20', ?)",
                vehicleId, today.minusMonths(4), userId);
        jdbc.update("INSERT INTO service_entries (vehicle_id, service_type, service_date, mileage, cost, notes, created_by) "
                        + "VALUES (?, 'TIRE_ROTATION', ?, 46200, 25.00, NULL, ?)",
                vehicleId, today.minusMonths(8), userId);
        jdbc.update("INSERT INTO upcoming_maintenance (vehicle_id, service_type, due_date, due_mileage, notes) "
                        + "VALUES (?, 'OIL_CHANGE', ?, 54500, 'Every 5,000 miles or 6 months')",
                vehicleId, today.plusMonths(2));
        jdbc.update("INSERT INTO upcoming_maintenance (vehicle_id, service_type, due_date, due_mileage, notes) "
                        + "VALUES (?, 'TIRE_ROTATION', ?, 53700, NULL)",
                vehicleId, today.plusWeeks(3));
    }

    /** Turns the signed-in guest into a real account. Same id, so the garage stays. */
    @Transactional
    public User convert(User guest, String email, String passwordHash) {
        guest.setEmail(email);
        guest.setPasswordHash(passwordHash);
        guest.setGuest(false);
        guest.setGuestExpiresAt(null);
        return users.save(guest);
    }

    public boolean isGuest(Authentication authentication) {
        return authentication != null
                && authentication.getName() != null
                && authentication.getName().endsWith("@" + EMAIL_DOMAIN);
    }

    /** Throws 403 needs_account when a guest tries an account-only feature. */
    public void requireAccount(Authentication authentication) {
        if (isGuest(authentication)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "needs_account");
        }
    }

    public void checkVehicleLimit(Authentication authentication, long userId) {
        if (!isGuest(authentication)) return;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM vehicles WHERE user_id = ?", Integer.class, userId);
        if (n != null && n >= MAX_VEHICLES) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "needs_account");
        }
    }

    public void checkEntryLimit(Authentication authentication, long userId) {
        if (!isGuest(authentication)) return;
        Integer n = jdbc.queryForObject("SELECT COUNT(*) FROM service_entries WHERE created_by = ?", Integer.class, userId);
        if (n != null && n >= MAX_ENTRIES) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "needs_account");
        }
    }

    /** Lazy hourly clean-up; call from request paths that already touch the database. */
    public void maybePurge() {
        Instant now = Instant.now();
        if (Duration.between(lastPurge, now).compareTo(Duration.ofHours(1)) < 0) return;
        lastPurge = now;
        purgeExpired();
    }

    @Transactional
    public int purgeExpired() {
        String expired = "SELECT id FROM users WHERE guest AND guest_expires_at < now()";
        // Vehicles cascade to their service entries, upcoming maintenance and shares.
        jdbc.update("DELETE FROM service_entries WHERE created_by IN (" + expired + ")");
        jdbc.update("DELETE FROM vehicle_shares WHERE user_id IN (" + expired + ")");
        jdbc.update("DELETE FROM vehicles WHERE user_id IN (" + expired + ")");
        return jdbc.update("DELETE FROM users WHERE guest AND guest_expires_at < now()");
    }
}
