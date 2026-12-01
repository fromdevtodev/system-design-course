package com.fromdevtodev.northside.patients.internal;

import com.fromdevtodev.northside.patients.PatientDetails;
import com.fromdevtodev.northside.patients.PatientDirectory;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/** Package-private: invisible to other modules. A real version would own the patients_* tables. */
@Component
class InMemoryPatientDirectory implements PatientDirectory {

    private final Map<Long, PatientDetails> patients = Map.of(
            1L, new PatientDetails(1L, "Ana Torres", "ana@example.com"),
            2L, new PatientDetails(2L, "Sam Okafor", "sam@example.com"));

    @Override
    public Optional<PatientDetails> find(long patientId) {
        return Optional.ofNullable(patients.get(patientId));
    }
}
