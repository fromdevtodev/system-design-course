package com.fromdevtodev.northside.scaling.session;

import java.util.Optional;

/**
 * Where session state lives. The controller does not know which implementation it uses,
 * and that is the whole point: moving the state out of the instance changes this one class.
 */
public interface SessionStore {

    /** Creates a session for the patient and returns its id. */
    String create(String patient);

    /** Finds a session by id. Empty when this store has never heard of it. */
    Optional<PatientSession> find(String id);

    /** Adds a slot to the cart. Returns false when the session is unknown. */
    boolean addToCart(String id, String slot);
}
