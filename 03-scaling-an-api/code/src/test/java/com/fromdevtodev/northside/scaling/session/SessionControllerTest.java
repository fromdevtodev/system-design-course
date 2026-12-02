package com.fromdevtodev.northside.scaling.session;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

/** Reproduces the lost session without a network: two instances, each with its own memory. */
class SessionControllerTest {

    private static String sid(ResponseEntity<SessionController.Reply> login) {
        String header = login.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertNotNull(header);
        return header.substring((SessionController.COOKIE + "=").length(), header.indexOf(';'));
    }

    @Test
    void theSameInstanceRemembersThePatient() {
        SessionController one = new SessionController(new InMemorySessionStore(), "instance-1");
        String id = sid(one.login("alex"));

        ResponseEntity<SessionController.Reply> reply = one.whoami(id);

        assertEquals(HttpStatus.OK, reply.getStatusCode());
        assertEquals("alex", reply.getBody().patient());
    }

    @Test
    void anotherInstanceWithLocalMemoryLosesTheSession() {
        SessionController one = new SessionController(new InMemorySessionStore(), "instance-1");
        SessionController two = new SessionController(new InMemorySessionStore(), "instance-2");
        String id = sid(one.login("alex"));

        ResponseEntity<SessionController.Reply> reply = two.whoami(id);

        assertEquals(HttpStatus.UNAUTHORIZED, reply.getStatusCode());
        assertTrue(reply.getBody().note().contains("log in again"));
    }

    @Test
    void instancesSharingOneStoreAreInterchangeable() {
        SessionStore shared = new InMemorySessionStore(); // stands in for Redis: one store, many instances
        SessionController one = new SessionController(shared, "instance-1");
        SessionController two = new SessionController(shared, "instance-2");
        String id = sid(one.login("alex"));
        one.addToCart(id, "2026-12-03T09:00");

        ResponseEntity<SessionController.Reply> reply = two.cart(id);

        assertEquals(HttpStatus.OK, reply.getStatusCode());
        assertEquals("instance-2", reply.getBody().instance());
        assertEquals(1, reply.getBody().cart().size());
    }

    @Test
    void aMissingCookieIsAnUnknownSession() {
        SessionController one = new SessionController(new InMemorySessionStore(), "instance-1");
        assertEquals(HttpStatus.UNAUTHORIZED, one.cart(null).getStatusCode());
    }
}
