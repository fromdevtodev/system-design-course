package com.fromdevtodev.northside.scaling.session;

import java.util.List;
import java.util.Optional;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseCookie;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.CookieValue;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * A tiny booking-flavoured API whose only job is to make session state visible:
 * every reply says which instance answered.
 */
@RestController
public class SessionController {

    static final String COOKIE = "SID";

    public record Reply(String instance, String patient, List<String> cart, String note) {}

    private final SessionStore sessions;
    private final String instance;

    public SessionController(SessionStore sessions, @Value("${instance.id}") String instance) {
        this.sessions = sessions;
        this.instance = instance;
    }

    @PostMapping("/login")
    public ResponseEntity<Reply> login(@RequestParam String patient) {
        String id = sessions.create(patient);
        ResponseCookie cookie = ResponseCookie.from(COOKIE, id).httpOnly(true).path("/").maxAge(1800).build();
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookie.toString())
                .body(new Reply(instance, patient, List.of(), "logged in"));
    }

    @GetMapping("/whoami")
    public ResponseEntity<Reply> whoami(@CookieValue(name = COOKIE, required = false) String id) {
        return reply(id, "session found");
    }

    @PostMapping("/cart")
    public ResponseEntity<Reply> addToCart(@CookieValue(name = COOKIE, required = false) String id,
                                           @RequestParam String slot) {
        if (id == null || !sessions.addToCart(id, slot)) {
            return unknown();
        }
        return reply(id, "slot added");
    }

    @GetMapping("/cart")
    public ResponseEntity<Reply> cart(@CookieValue(name = COOKIE, required = false) String id) {
        return reply(id, "cart read");
    }

    private ResponseEntity<Reply> reply(String id, String note) {
        Optional<PatientSession> session = id == null ? Optional.empty() : sessions.find(id);
        return session
                .map(s -> ResponseEntity.ok(new Reply(instance, s.patient(), s.cart(), note)))
                .orElseGet(this::unknown);
    }

    private ResponseEntity<Reply> unknown() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(new Reply(instance, null, List.of(), "this instance has no session for you: please log in again"));
    }
}
