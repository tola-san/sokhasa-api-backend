package com.sokhasaclinic.clinicbackend.appointment.service;

import static org.junit.jupiter.api.Assertions.*;

import com.sokhasaclinic.clinicbackend.appointment.exception.AppointmentException;
import com.sokhasaclinic.clinicbackend.appointment.model.Actor;
import com.sokhasaclinic.clinicbackend.appointment.model.ActorType;
import com.sokhasaclinic.clinicbackend.appointment.model.AppointmentStatus;
import com.sokhasaclinic.clinicbackend.cms.service.storage.MediaStorage;
import com.sokhasaclinic.clinicbackend.common.time.ClinicTime;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

/**
 * Reception-entered booking (RB-01 to RB-11, approved December 2, 2026) against PostgreSQL: the
 * booking starts CONFIRMED, keeps every schedule rule, and is told apart in the history by its
 * staff actor. The race with a public booking is in {@link AppointmentConcurrencyPostgresTests}.
 * Enabled by CLINIC_TEST_DATABASE_URL.
 */
@SpringBootTest(properties = "scheduling.enabled=false")
@EnabledIfEnvironmentVariable(named = "CLINIC_TEST_DATABASE_URL", matches = "jdbc:postgresql:.+")
@Transactional
class ReceptionBookingPostgresTests {
    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("CLINIC_TEST_DATABASE_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("CLINIC_TEST_DATABASE_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("CLINIC_TEST_DATABASE_PASSWORD"));
    }

    private static final Actor RECEPTION = Actor.staff("kc-reception-1", "Reception One");

    @MockitoBean MediaStorage mediaStorage;
    @Autowired AppointmentService appointments;
    @Autowired AppointmentQueryService queries;
    @Autowired BookingSlotService slots;
    @Autowired JdbcTemplate jdbc;
    UUID service;
    UUID doctor;
    LocalDate date;

    @BeforeEach
    void setUp() {
        service = UUID.randomUUID();
        doctor = UUID.randomUUID();
        date = LocalDate.now(ClinicTime.ZONE).plusDays(10);
        jdbc.update("""
                insert into clinic.service(id, slug, category_id, duration_minutes, buffer_minutes, status)
                select ?, ?, id, 30, 10, 'ACTIVE' from clinic.service_category order by sort_order limit 1
                """, service, "desk-" + service);
        jdbc.update("insert into clinic.doctor(id, full_name) values (?, 'Dr. Desk')", doctor);
    }

    void window(String start, String end) {
        jdbc.update("""
                insert into clinic.doctor_booking_window(id, doctor_id, service_id, day, start_time, end_time)
                values (?, ?, ?, ?, cast(? as time), cast(? as time))
                """, UUID.randomUUID(), doctor, service, date, start, end);
    }

    ReceptionBookingCommand desk(String time) {
        return desk(time, "012 345 678");
    }

    ReceptionBookingCommand desk(String time, String phone) {
        return new ReceptionBookingCommand(service, doctor, date, LocalTime.parse(time), null, "km", "Sok Dara",
                phone, null, "Walk-in", false);
    }

    AppointmentSnapshot book(ReceptionBookingCommand command) {
        return appointments.createByReception(command, UUID.randomUUID(), RECEPTION).appointment();
    }

    String error(Runnable call) {
        return assertThrows(AppointmentException.class, call::run).getType();
    }

    List<String> times() {
        return slots.availability(date, service).slots().stream().map(s -> s.startAt().toLocalTime().toString()).toList();
    }

    @Test
    void bookingStartsConfirmedWithOneStaffHistoryRow() {
        window("14:00", "17:00");
        AppointmentSnapshot booked = book(desk("14:00"));

        assertEquals(AppointmentStatus.CONFIRMED, booked.status());
        assertEquals(doctor, booked.doctorId());
        assertEquals(date.atTime(14, 0).atZone(ClinicTime.ZONE).toInstant(), booked.startAt());
        assertEquals(LocalTime.of(14, 0), booked.preferredStartTime()); // RB-06
        assertEquals("AFTERNOON", booked.preferredPeriod());
        assertTrue(booked.reference().startsWith("SK-"));
        List<StatusChange> history = appointments.history(booked.id());
        assertEquals(1, history.size());
        assertNull(history.getFirst().fromStatus());
        assertEquals(AppointmentStatus.CONFIRMED, history.getFirst().toStatus());
        assertEquals(ActorType.STAFF, history.getFirst().actorType());
        assertEquals("Reception One", history.getFirst().actorName());
        assertFalse(times().contains("14:00"));
        assertEquals("Walk-in", queries.detail(booked.id()).data().notes());
    }

    @Test
    void offGridStartIsBookedWithoutARequestedStart() {
        window("14:00", "17:00");
        AppointmentSnapshot booked = book(desk("14:10"));
        assertEquals(AppointmentStatus.CONFIRMED, booked.status());
        assertNull(booked.preferredStartTime());
    }

    @Test
    void confirmedVisitMovesOnLikeAnyOther() {
        window("14:00", "17:00");
        AppointmentSnapshot booked = book(desk("14:00"));
        AppointmentSnapshot arrived = appointments.arrive(booked.id(), booked.version(), RECEPTION);
        assertEquals(AppointmentStatus.ARRIVED, arrived.status());
    }

    @Test
    void overlappingVisitForTheDoctorIsRefused() {
        window("14:00", "17:00");
        book(desk("14:00"));
        assertEquals("DOCTOR_UNAVAILABLE", error(() -> book(desk("14:30", "012 345 679"))));
    }

    @Test
    void noVerifiedWindowIsSlotUnavailable() {
        assertEquals("SLOT_UNAVAILABLE", error(() -> book(desk("14:00"))));
        window("14:00", "15:00");
        assertEquals("SLOT_UNAVAILABLE", error(() -> book(desk("14:30")))); // 30 + 10 runs past 15:00
    }

    @Test
    void fullPeriodIsRefused() {
        window("08:00", "12:00");
        jdbc.update("update clinic.booking_period set capacity_minutes = 40 where code = 'MORNING'");
        book(desk("08:00"));
        assertEquals("PERIOD_FULL", error(() -> book(desk("09:00", "012 345 679"))));
    }

    @Test
    void bodyDateTimeAndPackageAreValidated() {
        window("14:00", "17:00");
        assertEquals("VALIDATION_ERROR", error(() -> book(new ReceptionBookingCommand(service, doctor, date,
                LocalTime.of(14, 0), null, "km", "Sok Dara", "012 345 678", null, null, true))));
        assertEquals("VALIDATION_ERROR", error(() -> book(new ReceptionBookingCommand(service, doctor,
                date.plusDays(61), LocalTime.of(14, 0), null, "km", "Sok Dara", "012 345 678", null, null, false))));
        assertEquals("VALIDATION_ERROR", error(() -> book(new ReceptionBookingCommand(service, doctor,
                LocalDate.now(ClinicTime.ZONE).minusDays(1), LocalTime.of(14, 0), null, "km", "Sok Dara",
                "012 345 678", null, null, false))));
        assertEquals("VALIDATION_ERROR", error(() -> book(desk("16:50")))); // past the afternoon period
        assertEquals("VALIDATION_ERROR", error(() -> book(desk("14:00", "not a phone"))));
    }

    @Test
    void unknownServiceOrDoctorIs404() {
        assertEquals("SERVICE_NOT_FOUND", error(() -> book(new ReceptionBookingCommand(UUID.randomUUID(), doctor,
                date, LocalTime.of(14, 0), null, "km", "Sok Dara", "012 345 678", null, null, false))));
        assertEquals("DOCTOR_NOT_FOUND", error(() -> book(new ReceptionBookingCommand(service, UUID.randomUUID(),
                date, LocalTime.of(14, 0), null, "km", "Sok Dara", "012 345 678", null, null, false))));
    }

    @Test
    void sameKeyReplaysAndADifferentBodyConflicts() {
        window("14:00", "17:00");
        UUID key = UUID.randomUUID();
        var first = appointments.createByReception(desk("14:00"), key, RECEPTION);
        var again = appointments.createByReception(desk("14:00"), key, RECEPTION);
        assertFalse(first.replayed());
        assertTrue(again.replayed());
        assertEquals(first.appointment().id(), again.appointment().id());
        assertEquals("IDEMPOTENCY_CONFLICT", error(() -> appointments.createByReception(desk("15:00"), key, RECEPTION)));
        assertEquals(1, jdbc.queryForObject("select count(*) from clinic.appointment where service_id = ?",
                Integer.class, service));
    }

    /** RB-08: the desk is not held to the public limit of 5 requests per 10 minutes. */
    @Test
    void manyDeskBookingsInARowAreAccepted() {
        window("08:00", "12:00");
        window("13:30", "17:00");
        String[] starts = {"08:00", "08:40", "09:20", "10:00", "10:40", "13:30", "14:10", "14:50", "15:30", "16:10"};
        for (int i = 0; i < starts.length; i++) {
            book(desk(starts[i], "012 345 6" + String.format("%02d", i)));
        }
        assertEquals(10, jdbc.queryForObject("select count(*) from clinic.appointment where service_id = ?",
                Integer.class, service));
    }
}
