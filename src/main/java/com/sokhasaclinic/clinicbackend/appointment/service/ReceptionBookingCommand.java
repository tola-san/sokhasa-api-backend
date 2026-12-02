package com.sokhasaclinic.clinicbackend.appointment.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

/**
 * A booking that reception enters for a phone or walk-in patient (RB-04, approved December 2,
 * 2026): the patient's details as for a guest booking (AP-05) and the confirm fields. {@code date}
 * and {@code startTime} are local clinic time; {@code durationMinutes} is optional and defaults to
 * the service duration. {@code packageSent} is true when the body named a package, which RB-03 does
 * not allow yet. {@link AppointmentService#createByReception} validates it.
 */
public record ReceptionBookingCommand(
        UUID serviceId,
        UUID doctorId,
        LocalDate date,
        LocalTime startTime,
        Integer durationMinutes,
        String languageCode,
        String fullName,
        String phone,
        String email,
        String notes,
        boolean packageSent) {

    /** The patient part, in the shape the guest booking validation reads. */
    BookingCommand patientPart() {
        return new BookingCommand(serviceId, date, null, languageCode, fullName, phone, email, notes);
    }
}
