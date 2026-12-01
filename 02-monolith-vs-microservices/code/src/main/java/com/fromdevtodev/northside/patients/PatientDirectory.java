package com.fromdevtodev.northside.patients;

import java.util.Optional;

/**
 * The public interface of the Patients module.
 * Other modules use this and nothing else: no tables, no internals.
 */
public interface PatientDirectory {
    Optional<PatientDetails> find(long patientId);
}
