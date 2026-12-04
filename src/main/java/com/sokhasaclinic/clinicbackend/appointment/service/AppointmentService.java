package com.sokhasaclinic.clinicbackend.appointment.service;

import com.sokhasaclinic.clinicbackend.appointment.exception.AppointmentException;
import com.sokhasaclinic.clinicbackend.appointment.model.Actor;
import com.sokhasaclinic.clinicbackend.appointment.model.Appointment;
import com.sokhasaclinic.clinicbackend.appointment.model.AppointmentStatus;
import com.sokhasaclinic.clinicbackend.appointment.model.AppointmentStatusHistory;
import com.sokhasaclinic.clinicbackend.appointment.model.BookingPeriod;
import com.sokhasaclinic.clinicbackend.appointment.repository.AppointmentRepository;
import com.sokhasaclinic.clinicbackend.appointment.repository.AppointmentStatusHistoryRepository;
import com.sokhasaclinic.clinicbackend.appointment.repository.BookingPeriodLock;
import com.sokhasaclinic.clinicbackend.appointment.repository.BookingPeriodRepository;
import com.sokhasaclinic.clinicbackend.clinicpackage.model.ClinicPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.service.PackageCatalogService;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ClinicService;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import com.sokhasaclinic.clinicbackend.clinicservice.repository.ClinicServiceRepository;
import com.sokhasaclinic.clinicbackend.common.time.ClinicTime;
import com.sokhasaclinic.clinicbackend.doctor.model.Doctor;
import com.sokhasaclinic.clinicbackend.doctor.repository.DoctorRepository;
import com.sokhasaclinic.clinicbackend.doctor.repository.ServiceDoctorLinks;
import com.sokhasaclinic.clinicbackend.doctor.service.DoctorProfileService;
import com.sokhasaclinic.clinicbackend.patient.model.Patient;
import com.sokhasaclinic.clinicbackend.patient.repository.PatientRepository;
import com.sokhasaclinic.clinicbackend.patient.service.PhoneNumbers;
import com.sokhasaclinic.clinicbackend.notification.service.NotificationService;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.regex.Pattern;
import com.sokhasaclinic.clinicbackend.appointment.model.PatientDetails;
import com.sokhasaclinic.clinicbackend.appointment.repository.BookingReferences;
import com.sokhasaclinic.clinicbackend.appointment.repository.BookingSettings;
import com.sokhasaclinic.clinicbackend.appointment.repository.IdempotencyKeys;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The booking workflow: guest requests start in {@code PENDING}; reception confirms (with doctor and
 * exact time) or rejects; the visit then moves {@code CONFIRMED ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ ARRIVED ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ IN_PROGRESS ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢
 * COMPLETED}. Implements the approved "Booking periods and service durations" contract (November 17,
 * 2026). Every change and its history row are written in one transaction.
 */
@Service
public class AppointmentService {

    static final int MIN_DURATION = 5;
    static final int MAX_DURATION = 480;
    static final int MAX_NAME_LENGTH = 120;
    static final int MAX_REASON_LENGTH = 500;
    static final int MAX_EMAIL_LENGTH = 254;
    static final int MAX_NOTES_LENGTH = 500;
    private static final Set<String> LANGUAGES = Set.of("km", "en", "zh");
    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    /** PostgreSQL SQLSTATE for an exclusion constraint violation. */
    private static final String EXCLUSION_VIOLATION = "23P01";
    private static final String DOCTOR_OVERLAP_CONSTRAINT = "appointment_doctor_no_overlap";

    private final AppointmentRepository appointments;
    private final AppointmentStatusHistoryRepository history;
    private final BookingPeriodRepository periods;
    private final BookingPeriodLock periodLock;
    private final ClinicServiceRepository services;
    private final DoctorRepository doctors;
    private final PatientRepository patients;
    private final BookingReferences references;
    private final BookingSettings settings;
    private final IdempotencyKeys idempotencyKeys;
    private final Clock clock;
    private final BookingSlotService slots;
    private final NotificationService notifications;
    private final DoctorProfileService doctorProfiles;
    private final ServiceDoctorLinks serviceDoctors;
    private final PackageCatalogService packageCatalog;

    @Autowired
    public AppointmentService(
            AppointmentRepository appointments,
            AppointmentStatusHistoryRepository history,
            BookingPeriodRepository periods,
            BookingPeriodLock periodLock,
            ClinicServiceRepository services,
            DoctorRepository doctors,
            PatientRepository patients,
            BookingReferences references,
            BookingSettings settings,
            IdempotencyKeys idempotencyKeys,
            BookingSlotService slots,
            NotificationService notifications,
            DoctorProfileService doctorProfiles,
            ServiceDoctorLinks serviceDoctors,
            PackageCatalogService packageCatalog) {
        this(appointments, history, periods, periodLock, services, doctors, patients, references, settings,
                idempotencyKeys, slots, notifications, doctorProfiles, serviceDoctors, packageCatalog,
                Clock.systemUTC());
    }

    AppointmentService(
            AppointmentRepository appointments,
            AppointmentStatusHistoryRepository history,
            BookingPeriodRepository periods,
            BookingPeriodLock periodLock,
            ClinicServiceRepository services,
            DoctorRepository doctors,
            PatientRepository patients,
            BookingReferences references,
            BookingSettings settings,
            IdempotencyKeys idempotencyKeys,
            BookingSlotService slots,
            NotificationService notifications,
            DoctorProfileService doctorProfiles,
            ServiceDoctorLinks serviceDoctors,
            PackageCatalogService packageCatalog,
            Clock clock) {
        this.packageCatalog = packageCatalog;
        this.appointments = appointments;
        this.history = history;
        this.periods = periods;
        this.periodLock = periodLock;
        this.services = services;
        this.doctors = doctors;
        this.patients = patients;
        this.references = references;
        this.settings = settings;
        this.idempotencyKeys = idempotencyKeys;
        this.clock = clock;
        this.slots = slots;
        this.notifications = notifications;
        this.doctorProfiles = doctorProfiles;
        this.serviceDoctors = serviceDoctors;
    }

    /** The result of a booking request; {@code replayed} when the Idempotency-Key was seen before. */
    public record BookingResult(AppointmentSnapshot appointment, boolean replayed) {
    }

    /**
     * Creates a {@code PENDING} request if the period still has room (capacity rule). The date and
     * period are locked while counting, so two requests for the last minutes cannot both succeed;
     * the loser gets {@code 409 PERIOD_FULL} and nothing is created.
     */
    @Transactional
    public AppointmentSnapshot request(BookingCommand command) {
        return request(command, UUID.randomUUID()).appointment();
    }

    /**
     * As {@link #request(BookingCommand)}, once per Idempotency-Key (AP-03). Requests with the same
     * key are serialised; a repeat with the same request returns the first appointment
     * ({@code replayed}), and a repeat with a different request fails with
     * {@code 409 IDEMPOTENCY_CONFLICT}. Failed requests are not stored, so a retry is checked again.
     */
    @Transactional
    public BookingResult request(BookingCommand command, UUID idempotencyKey) {
        PatientDetails details = validateDetails(command);
        LocalDate date = command.preferredDate();
        if (date == null) {
            throw AppointmentException.invalidField("preferredDate", "Choose a date.");
        }
        boolean exact = command.preferredStartTime() != null;
        if (exact == (command.preferredPeriod() != null)) {
            throw AppointmentException.invalidField("preferredStartTime",
                    "Send exactly one of preferredPeriod or preferredStartTime.");
        }
        // PK-07: exactly one of serviceId or packageId; a package is booked by period only, with no
        // preferred doctor (PD-02 links preferences to services).
        boolean isPackage = command.packageId() != null;
        if (isPackage == (command.serviceId() != null)) {
            throw AppointmentException.invalidField("packageId", "Send exactly one of serviceId or packageId.");
        }
        String preferredSlug = command.preferredDoctorSlug() == null || command.preferredDoctorSlug().isBlank()
                ? null : command.preferredDoctorSlug().strip();
        if (isPackage && exact) {
            throw AppointmentException.invalidField("preferredStartTime", "Packages are booked by period.");
        }
        if (isPackage && preferredSlug != null) {
            throw AppointmentException.invalidField("preferredDoctorSlug",
                    "A preferred doctor can be named only for a service.");
        }
        // Replay before mutable service/schedule/window checks: a successful booking must still
        // replay after midnight or a service-duration edit while its key is retained.
        String selector = exact ? "TIME:" + command.preferredStartTime() : command.preferredPeriod();
        // PD-09: the preference is part of the request. Requests without one keep their old hash.
        if (preferredSlug != null) selector += "\u001fDOCTOR:" + preferredSlug;
        if (isPackage) selector = "PACKAGE\u001f" + selector;
        String requestHash = RequestHash.of(isPackage ? command.packageId() : command.serviceId(), date, selector,
                details);
        idempotencyKeys.lock(idempotencyKey);
        Optional<IdempotencyKeys.StoredKey> stored = idempotencyKeys.find(idempotencyKey);
        if (stored.isPresent()) {
            if (!stored.get().requestHash().equals(requestHash)) {
                throw AppointmentException.idempotencyConflict();
            }
            Appointment first = appointments.findById(stored.get().appointmentId())
                    .orElseThrow(AppointmentException::appointmentNotFound);
            return new BookingResult(AppointmentSnapshot.of(first), true);
        }

        LocalDate today = LocalDate.now(clock.withZone(ClinicTime.ZONE));
        if (date.isBefore(today)) {
            throw AppointmentException.invalidField("preferredDate", "Choose today or a later date.");
        }
        int windowDays = settings.windowDays();
        if (date.isAfter(today.plusDays(windowDays))) {
            throw AppointmentException.invalidField("preferredDate",
                    "Choose a date within the next " + windowDays + " days.");
        }
        if (isPackage) {
            return requestPackage(command, idempotencyKey, requestHash, details, date);
        }
        ClinicService service = findBookableService(command.serviceId());
        UUID preferredDoctorId = preferredSlug == null ? null : preferredDoctor(preferredSlug, service.getId());
        BookingPeriod period = exact
                ? slots.period(command.preferredStartTime(), service.getDurationMinutes() + service.getBufferMinutes())
                : findPeriod(command.preferredPeriod());

        periodLock.lock(date, period.getCode());
        long used = appointments.minutesUsed(date, period.getCode());
        int needed = service.getDurationMinutes() + service.getBufferMinutes();
        if (used + needed > period.getCapacityMinutes()) {
            throw AppointmentException.periodFull();
        }

        Instant now = clock.instant();
        Patient patient = findOrCreatePatient(details.fullName(), details.phone(), now);
        Appointment appointment = Appointment.request(patient, service, references.next(date), details, date, period, now);
        if (preferredDoctorId != null) appointment.preferDoctor(preferredDoctorId);
        if (exact) {
            var window = slots.reserve(service.getId(), date, command.preferredStartTime(), needed, period.getCode(), now,
                    preferredDoctorId);
            appointment.reserve(window.id(), window.doctorId(), command.preferredStartTime(),
                    date.atTime(command.preferredStartTime()).atZone(ClinicTime.ZONE).toInstant());
        }
        try {
            appointments.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException e) {
            if (exact && isDoctorOverlap(e)) throw AppointmentException.slotUnavailable();
            throw e;
        }
        record(appointment, null, Actor.guest(), null, now);
        idempotencyKeys.save(idempotencyKey, requestHash, appointment.getId(), now);
        notifications.appointmentCreated(AppointmentSnapshot.of(appointment));
        return new BookingResult(AppointmentSnapshot.of(appointment), false);
    }

    /**
     * PK-07, PK-08: a package request by period. The capacity rule is the service one, with the
     * package's own duration and buffer; nothing else (booking windows, included services) is counted.
     */
    private BookingResult requestPackage(BookingCommand command, UUID idempotencyKey, String requestHash,
            PatientDetails details, LocalDate date) {
        ClinicPackage clinicPackage = packageCatalog.findBookable(command.packageId())
                .orElseThrow(AppointmentException::packageNotFound);
        BookingPeriod period = findPeriod(command.preferredPeriod());

        periodLock.lock(date, period.getCode());
        int needed = clinicPackage.getDurationMinutes() + clinicPackage.getBufferMinutes();
        if (appointments.minutesUsed(date, period.getCode()) + needed > period.getCapacityMinutes()) {
            throw AppointmentException.periodFull();
        }

        Instant now = clock.instant();
        Patient patient = findOrCreatePatient(details.fullName(), details.phone(), now);
        Appointment appointment = Appointment.requestPackage(patient, clinicPackage, references.next(date), details,
                date, period, now);
        appointments.saveAndFlush(appointment);
        record(appointment, null, Actor.guest(), null, now);
        idempotencyKeys.save(idempotencyKey, requestHash, appointment.getId(), now);
        notifications.appointmentCreated(AppointmentSnapshot.of(appointment));
        return new BookingResult(AppointmentSnapshot.of(appointment), false);
    }

    /** AP-04 and AP-05: trims, normalises and checks the patient's fields. */
    private static PatientDetails validateDetails(BookingCommand command) {
        String fullName = requireName(command.fullName());
        String phone = PhoneNumbers.normalize(command.phone())
                .orElseThrow(() -> AppointmentException.invalidField("phone", "Enter a valid phone number."));
        String language = command.languageCode();
        if (language == null || !LANGUAGES.contains(language)) {
            throw AppointmentException.invalidField("language", "Choose km, en or zh.");
        }
        String email = command.email() == null || command.email().isBlank() ? null : command.email().strip();
        if (email != null && (email.length() > MAX_EMAIL_LENGTH || !EMAIL.matcher(email).matches())) {
            throw AppointmentException.invalidField("email", "Enter a valid email address.");
        }
        String notes = command.notes() == null || command.notes().isBlank() ? null : command.notes().strip();
        if (notes != null && notes.length() > MAX_NOTES_LENGTH) {
            throw AppointmentException.invalidField("notes", "Notes can be up to " + MAX_NOTES_LENGTH + " characters.");
        }
        return new PatientDetails(fullName, phone, email, language, notes);
    }

    /**
     * {@code PENDING ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ CONFIRMED} with a doctor and exact time (confirm rules). The appointment,
     * buffer included, must fit inside one period. An overlap with the doctor's other active
     * appointments is rejected by the database exclusion constraint, so two receptionists confirming
     * at once cannot both succeed: the second gets {@code 409 DOCTOR_UNAVAILABLE}.
     */
    @Transactional
    public AppointmentSnapshot confirm(UUID id, Long expectedVersion, ConfirmCommand command, Actor actor) {
        Appointment appointment = lockForChange(id, expectedVersion, AppointmentStatus.CONFIRMED);

        if (command.date() == null) {
            throw AppointmentException.invalidField("date", "Choose the appointment date.");
        }
        if (command.startTime() == null) {
            throw AppointmentException.invalidField("startTime", "Choose the start time.");
        }
        int duration = command.durationMinutes() == null
                ? appointment.getDurationMinutes()
                : command.durationMinutes();
        if (duration < MIN_DURATION || duration > MAX_DURATION) {
            throw AppointmentException.invalidField("durationMinutes",
                    "Duration must be between " + MIN_DURATION + " and " + MAX_DURATION + " minutes.");
        }
        int total = duration + appointment.getBufferMinutes();
        BookingPeriod period = periods.findAllByOrderBySortOrderAscStartTimeAsc().stream()
                .filter(p -> p.contains(command.startTime(), total))
                .findFirst()
                .orElseThrow(() -> AppointmentException.invalidField("startTime",
                        "The appointment, including turnover time, must fit inside one booking period."));
        if (command.doctorId() == null) {
            throw AppointmentException.invalidField("doctorId", "Choose a doctor.");
        }

        // Keep the capacity count for the target period consistent with concurrent bookings.
        // Lock both source and target in a stable order when reception moves a request.
        var source = appointment.getPreferredDate() + ":" + appointment.getPreferredPeriod();
        var target = command.date() + ":" + period.getCode();
        if (source.compareTo(target) < 0) {
            periodLock.lock(appointment.getPreferredDate(), appointment.getPreferredPeriod());
            periodLock.lock(command.date(), period.getCode());
        } else {
            periodLock.lock(command.date(), period.getCode());
            if (!source.equals(target)) periodLock.lock(appointment.getPreferredDate(), appointment.getPreferredPeriod());
        }
        long used = appointments.minutesUsed(command.date(), period.getCode());
        if (source.equals(target)) used -= appointment.capacityMinutes();
        if (used + total > period.getCapacityMinutes()) throw AppointmentException.periodFull();
        Doctor doctor = doctors.findActiveForShare(command.doctorId())
                .orElseThrow(AppointmentException::doctorNotFound);
        // PK-09: package visits (and period requests) need no doctor booking window.
        if (appointment.getPreferredStartTime() != null && appointment.getService() != null) {
            slots.validateConfirmation(appointment.getService().getId(), doctor.getId(), command.date(), command.startTime(), total);
        }
        Instant now = clock.instant();
        Instant start = LocalDateTime.of(command.date(), command.startTime()).atZone(ClinicTime.ZONE).toInstant();
        appointment.confirm(doctor, start, duration, command.date(), period, now);
        try {
            appointments.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException e) {
            if (isDoctorOverlap(e)) {
                throw AppointmentException.doctorUnavailable();
            }
            throw e;
        }
        record(appointment, AppointmentStatus.PENDING, actor, null, now);
        notifications.appointmentConfirmed(appointment.getId());
        return AppointmentSnapshot.of(appointment);
    }

    /**
     * RB-01 to RB-11 (approved December 2, 2026): reception enters a booking for a phone or walk-in
     * patient, and entering it is the approval, so it is created {@code CONFIRMED} with the doctor
     * and time. It runs the guest booking and confirm checks in one transaction, taking locks in the
     * same order as they do (idempotency key, period, doctor, schedule), so a public booking and a
     * reception booking cannot both take the same doctor time or the last minutes of a period.
     * Once per Idempotency-Key (RB-07, as AP-03). No patient or staff Telegram message (RB-10).
     */
    @Transactional
    public BookingResult createByReception(ReceptionBookingCommand command, UUID idempotencyKey, Actor actor) {
        if (command.packageSent()) {
            throw AppointmentException.invalidField("packageId",
                    "Reception books one service; package bookings are not available yet.");
        }
        PatientDetails details = validateDetails(command.patientPart());
        if (command.serviceId() == null) {
            throw AppointmentException.invalidField("serviceId", "Choose a service.");
        }
        if (command.doctorId() == null) {
            throw AppointmentException.invalidField("doctorId", "Choose a doctor.");
        }
        LocalDate date = command.date();
        if (date == null) {
            throw AppointmentException.invalidField("date", "Choose the appointment date.");
        }
        LocalTime startTime = command.startTime();
        if (startTime == null || startTime.getSecond() != 0 || startTime.getNano() != 0) {
            throw AppointmentException.invalidField("startTime", "Choose the start time.");
        }
        Integer requestedDuration = command.durationMinutes();
        if (requestedDuration != null && (requestedDuration < MIN_DURATION || requestedDuration > MAX_DURATION)) {
            throw AppointmentException.invalidField("durationMinutes",
                    "Duration must be between " + MIN_DURATION + " and " + MAX_DURATION + " minutes.");
        }

        // Replay before the date, schedule and capacity checks, as for guest bookings.
        String selector = "RECEPTION:" + command.doctorId() + ":" + startTime
                + ":" + (requestedDuration == null ? "" : requestedDuration);
        String requestHash = RequestHash.of(command.serviceId(), date, selector, details);
        idempotencyKeys.lock(idempotencyKey);
        Optional<IdempotencyKeys.StoredKey> stored = idempotencyKeys.find(idempotencyKey);
        if (stored.isPresent()) {
            if (!stored.get().requestHash().equals(requestHash)) {
                throw AppointmentException.idempotencyConflict();
            }
            Appointment first = appointments.findById(stored.get().appointmentId())
                    .orElseThrow(AppointmentException::appointmentNotFound);
            return new BookingResult(AppointmentSnapshot.of(first), true);
        }

        Instant now = clock.instant();
        LocalDate today = LocalDate.now(clock.withZone(ClinicTime.ZONE));
        int windowDays = settings.windowDays();
        if (date.isBefore(today) || date.isAfter(today.plusDays(windowDays))) {
            throw AppointmentException.invalidField("date",
                    "Choose today or a date within the next " + windowDays + " days.");
        }
        Instant start = LocalDateTime.of(date, startTime).atZone(ClinicTime.ZONE).toInstant();
        if (!start.isAfter(now)) {
            throw AppointmentException.invalidField("startTime", "Choose a time that has not passed.");
        }

        ClinicService service = findBookableService(command.serviceId());
        int duration = requestedDuration == null ? service.getDurationMinutes() : requestedDuration;
        int total = duration + service.getBufferMinutes();
        BookingPeriod period = periods.findAllByOrderBySortOrderAscStartTimeAsc().stream()
                .filter(p -> p.contains(startTime, total))
                .findFirst()
                .orElseThrow(() -> AppointmentException.invalidField("startTime",
                        "The appointment, including turnover time, must fit inside one booking period."));

        periodLock.lock(date, period.getCode());
        Doctor doctor = doctors.findActiveForShare(command.doctorId())
                .orElseThrow(AppointmentException::doctorNotFound);
        if (appointments.minutesUsed(date, period.getCode()) + total > period.getCapacityMinutes()) {
            throw AppointmentException.periodFull();
        }
        var window = slots.verifiedWindow(service.getId(), doctor.getId(), date, startTime, total);

        Patient patient = findOrCreatePatient(details.fullName(), details.phone(), now);
        Appointment appointment = Appointment.request(patient, service, references.next(date), details, date, period, now);
        // RB-06: the requested start is recorded when the schema allows one (the 30-minute grid,
        // linked to the verified window); confirm then clears the reservation fields.
        if (startTime.getMinute() % 30 == 0) {
            appointment.reserve(window.id(), doctor.getId(), startTime, start);
        }
        appointment.confirm(doctor, start, duration, date, period, now);
        try {
            appointments.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException e) {
            if (isDoctorOverlap(e)) throw AppointmentException.doctorUnavailable();
            throw e;
        }
        record(appointment, null, actor, null, now);
        idempotencyKeys.save(idempotencyKey, requestHash, appointment.getId(), now);
        return new BookingResult(AppointmentSnapshot.of(appointment), false);
    }

    /** {@code PENDING ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ REJECTED}. The reason is required; the request's minutes become free again. */
    @Transactional
    public AppointmentSnapshot reject(UUID id, Long expectedVersion, String reason, Actor actor) {
        String trimmed = reason == null ? "" : reason.strip();
        // The body is checked after the appointment, version and transition, in contract order.
        AppointmentSnapshot rejected = change(id, expectedVersion, AppointmentStatus.REJECTED, actor, trimmed,
                (appointment, now) -> {
            if (trimmed.isEmpty() || trimmed.length() > MAX_REASON_LENGTH) {
                throw AppointmentException.invalidField("reason",
                        "Give a reason of 1 to " + MAX_REASON_LENGTH + " characters.");
            }
            appointment.reject(now);
        });
        // PT-05: the patient is told without the staff-only reason.
        notifications.appointmentRejected(rejected.id());
        return rejected;
    }

    /** {@code CONFIRMED ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ ARRIVED}: the patient has checked in. */
    @Transactional
    public AppointmentSnapshot arrive(UUID id, Long expectedVersion, Actor actor) {
        return change(id, expectedVersion, AppointmentStatus.ARRIVED, actor, null, Appointment::arrive);
    }

    /** {@code ARRIVED ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ IN_PROGRESS}: the patient is with the doctor. */
    @Transactional
    public AppointmentSnapshot start(UUID id, Long expectedVersion, Actor actor) {
        return change(id, expectedVersion, AppointmentStatus.IN_PROGRESS, actor, null, Appointment::start);
    }

    /** {@code IN_PROGRESS ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã‚Â ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬ÃƒÂ¢Ã¢â‚¬Å¾Ã‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â‚¬Å¡Ã‚Â¬Ãƒâ€¦Ã‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Â ÃƒÂ¢Ã¢â€šÂ¬Ã¢â€žÂ¢ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¡ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã†â€™Ãƒâ€ Ã¢â‚¬â„¢ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã†â€™Ãƒâ€šÃ‚Â¢ÃƒÆ’Ã‚Â¢ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡Ãƒâ€šÃ‚Â¬ÃƒÆ’Ã¢â‚¬Â¦Ãƒâ€šÃ‚Â¾ÃƒÆ’Ã†â€™ÃƒÂ¢Ã¢â€šÂ¬Ã…Â¡ÃƒÆ’Ã¢â‚¬Å¡Ãƒâ€šÃ‚Â¢ COMPLETED}: the visit is over. */
    @Transactional
    public AppointmentSnapshot complete(UUID id, Long expectedVersion, Actor actor) {
        return change(id, expectedVersion, AppointmentStatus.COMPLETED, actor, null, Appointment::complete);
    }

    @Transactional(readOnly = true)
    public AppointmentSnapshot get(UUID id) {
        return appointments.findById(id)
                .map(AppointmentSnapshot::of)
                .orElseThrow(AppointmentException::appointmentNotFound);
    }

    /** Status changes of one appointment, oldest first. */
    @Transactional(readOnly = true)
    public List<StatusChange> history(UUID id) {
        if (!appointments.existsById(id)) {
            throw AppointmentException.appointmentNotFound();
        }
        return history.findByAppointmentIdOrderByIdAsc(id).stream()
                .map(StatusChange::of)
                .toList();
    }

    private AppointmentSnapshot change(UUID id, Long expectedVersion, AppointmentStatus next, Actor actor,
            String reason, BiConsumer<Appointment, Instant> transition) {
        Appointment appointment = lockForChange(id, expectedVersion, next);
        AppointmentStatus from = appointment.getStatus();
        Instant now = clock.instant();
        transition.accept(appointment, now);
        appointments.saveAndFlush(appointment);
        record(appointment, from, actor, reason, now);
        return AppointmentSnapshot.of(appointment);
    }

    /**
     * Loads the appointment with a row lock and checks, in contract order, that it exists
     * ({@code 404}), that the caller sent the current version ({@code 428}, {@code 412}) and that the
     * step is allowed ({@code 409 INVALID_TRANSITION}). {@code expectedVersion} is null when
     * {@code If-Match} was missing.
     */
    private Appointment lockForChange(UUID id, Long expectedVersion, AppointmentStatus next) {
        Appointment appointment = appointments.findForUpdate(id)
                .orElseThrow(AppointmentException::appointmentNotFound);
        if (expectedVersion == null) {
            throw AppointmentException.versionRequired();
        }
        if (appointment.getVersion() != expectedVersion) {
            throw AppointmentException.versionMismatch();
        }
        if (!appointment.getStatus().canMoveTo(next)) {
            throw AppointmentException.invalidTransition(appointment.getStatus(), next);
        }
        return appointment;
    }

    private void record(Appointment appointment, AppointmentStatus from, Actor actor, String reason, Instant now) {
        history.save(new AppointmentStatusHistory(
                appointment.getId(), from, appointment.getStatus(), actor, reason, now));
    }

    private Patient findOrCreatePatient(String fullName, String phone, Instant now) {
        patients.insertIfAbsent(UUID.randomUUID(), fullName, phone, now);
        return patients.findByPhone(phone).orElseThrow();
    }

    private BookingPeriod findPeriod(String code) {
        return Optional.ofNullable(code)
                .flatMap(periods::findById)
                .orElseThrow(() -> AppointmentException.invalidField("preferredPeriod", "Choose a valid period."));
    }

    /**
     * PD-02: a preferred doctor must be public (PC-04), else {@code 404 DOCTOR_NOT_FOUND}, and linked
     * to the requested service (PC-06), else {@code 400} on {@code preferredDoctorSlug}.
     */
    private UUID preferredDoctor(String slug, UUID serviceId) {
        UUID doctorId = doctorProfiles.publicDoctorId(slug).orElseThrow(AppointmentException::doctorNotFound);
        if (!serviceDoctors.doctorIds(serviceId).contains(doctorId)) {
            throw AppointmentException.invalidField("preferredDoctorSlug",
                    "Choose a doctor who provides this service, or no preference.");
        }
        return doctorId;
    }

    private ClinicService findBookableService(UUID serviceId) {
        return Optional.ofNullable(serviceId)
                .flatMap(services::findById)
                .filter(s -> s.getStatus() == ServiceStatus.ACTIVE)
                .orElseThrow(AppointmentException::serviceNotFound);
    }

    private static String requireName(String raw) {
        String name = raw == null ? "" : raw.strip();
        if (name.isEmpty() || name.length() > MAX_NAME_LENGTH) {
            throw AppointmentException.invalidField("fullName",
                    "Enter a name of 1 to " + MAX_NAME_LENGTH + " characters.");
        }
        return name;
    }

    private static boolean isDoctorOverlap(Throwable e) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && EXCLUSION_VIOLATION.equals(sql.getSQLState())) {
                return true;
            }
            String message = cause.getMessage();
            if (message != null && message.contains(DOCTOR_OVERLAP_CONSTRAINT)) {
                return true;
            }
        }
        return false;
    }
}
