package com.fromdevtodev.northside.scaling.session;

import java.util.List;

/** What the application remembers about a logged-in patient between requests. */
public record PatientSession(String patient, List<String> cart) {

    public PatientSession {
        cart = List.copyOf(cart);
    }
}
