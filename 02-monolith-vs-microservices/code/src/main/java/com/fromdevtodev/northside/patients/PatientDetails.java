package com.fromdevtodev.northside.patients;

/** What other modules are allowed to know about a patient. */
public record PatientDetails(long id, String name, String email) {}
