package com.fromdevtodev.northside.bookings;

public class PatientNotFoundException extends RuntimeException {
    public PatientNotFoundException(long patientId) {
        super("patient " + patientId + " does not exist");
    }
}
