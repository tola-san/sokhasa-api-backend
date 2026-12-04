package com.sokhasaclinic.clinicbackend.clinicpackage;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sokhasaclinic.clinicbackend.appointment.dto.AppointmentDtos.AppointmentListItem;
import com.sokhasaclinic.clinicbackend.appointment.exception.AppointmentException;
import com.sokhasaclinic.clinicbackend.appointment.model.Actor;
import com.sokhasaclinic.clinicbackend.appointment.model.AppointmentStatus;
import com.sokhasaclinic.clinicbackend.appointment.service.AppointmentQueryService;
import com.sokhasaclinic.clinicbackend.appointment.service.AppointmentQueryService.ListFilter;
import com.sokhasaclinic.clinicbackend.appointment.service.AppointmentService;
import com.sokhasaclinic.clinicbackend.appointment.service.AppointmentSnapshot;
import com.sokhasaclinic.clinicbackend.appointment.service.BookingCommand;
import com.sokhasaclinic.clinicbackend.appointment.service.ConfirmCommand;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.AdminPackageText;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.AdminPackageWrite;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.PublicPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.PublicPackageDetail;
import com.sokhasaclinic.clinicbackend.clinicpackage.dto.PackageDtos.VersionedPackage;
import com.sokhasaclinic.clinicbackend.clinicpackage.service.PackageAdminService;
import com.sokhasaclinic.clinicbackend.clinicpackage.service.PackageCatalogService;
import com.sokhasaclinic.clinicbackend.clinicservice.model.ServiceStatus;
import com.sokhasaclinic.clinicbackend.cms.exception.CmsException;
import com.sokhasaclinic.clinicbackend.cms.service.storage.MediaStorage;
import com.sokhasaclinic.clinicbackend.common.i18n.Language;
import com.sokhasaclinic.clinicbackend.common.time.ClinicTime;
import java.math.BigDecimal;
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
 * The "Packages and package booking" acceptance cases (PK-01 to PK-13, approved December 2, 2026)
 * against a real PostgreSQL database. Set CLINIC_TEST_DATABASE_URL (and _USERNAME / _PASSWORD) to a
 * disposable database to enable it. Each test rolls back.
 */
@SpringBootTest(properties = "scheduling.enabled=false")
@EnabledIfEnvironmentVariable(named = "CLINIC_TEST_DATABASE_URL", matches = "jdbc:postgresql:.+")
@Transactional
class PackagePostgresTests {

    @DynamicPropertySource
    static void database(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", () -> System.getenv("CLINIC_TEST_DATABASE_URL"));
        registry.add("spring.datasource.username", () -> System.getenv("CLINIC_TEST_DATABASE_USERNAME"));
        registry.add("spring.datasource.password", () -> System.getenv("CLINIC_TEST_DATABASE_PASSWORD"));
    }

    private static final Actor RECEPTION = Actor.staff("reception-1");

    @MockitoBean
    MediaStorage mediaStorage;

    @Autowired
    PackageAdminService admin;

    @Autowired
    PackageCatalogService catalog;

    @Autowired
    AppointmentService appointments;

    @Autowired
    AppointmentQueryService queries;

    @Autowired
    JdbcTemplate jdbc;

    /** Two seeded, active services. */
    private UUID bloodTest;
    private UUID ultrasound;
    private LocalDate date;
    private int phoneCounter;

    @BeforeEach
    void setUp() {
        bloodTest = jdbc.queryForObject(
                "select id from clinic.service where slug = 'chronic-disease-management'", UUID.class);
        ultrasound = jdbc.queryForObject(
                "select id from clinic.service where slug = 'high-resolution-ultrasound'", UUID.class);
        jdbc.update("update clinic.service set status = 'ACTIVE' where id in (?, ?)", bloodTest, ultrasound);
        jdbc.update("update clinic.service set duration_minutes = 50, buffer_minutes = 0 where id = ?", ultrasound);
        date = LocalDate.now(ClinicTime.ZONE).plusDays(14);
    }

    @Test
    void newPackageStartsInactiveAndIsNotPublic() {
        VersionedPackage created = admin.createPackage(write("annual-check", 120, 15, List.of(text("en"))));

        assertEquals(0, created.version());
        assertEquals("INACTIVE", created.data().status());
        assertEquals(List.of("km", "zh"), created.data().missingLanguages());
        assertEquals(List.of(bloodTest, ultrasound), created.data().includedServiceIds());
        assertTrue(catalog.listPublic(Language.EN).stream().noneMatch(p -> p.slug().equals("annual-check")));
    }

    @Test
    void activationNeedsEveryLanguage() {
        VersionedPackage created = admin.createPackage(write("annual-check", 120, 15, List.of(text("en"))));

        CmsException missing = assertThrows(CmsException.class, () -> admin.changeStatus(
                created.data().id().toString(), etag(created.version()), ServiceStatus.ACTIVE));

        assertEquals("TRANSLATION_MISSING", missing.getType());
    }

    @Test
    void activationNeedsAnActiveIncludedService() {
        jdbc.update("update clinic.service set status = 'INACTIVE' where id in (?, ?)", bloodTest, ultrasound);
        VersionedPackage created = admin.createPackage(write("annual-check", 120, 15, allTexts()));

        CmsException inactive = assertThrows(CmsException.class, () -> admin.changeStatus(
                created.data().id().toString(), etag(created.version()), ServiceStatus.ACTIVE));

        assertEquals("PACKAGE_SERVICES_INACTIVE", inactive.getType());
    }

    @Test
    void activePackageIsPublicWithPriceAndActiveServicesOnly() {
        activePackage("annual-check", 120, 15);
        jdbc.update("update clinic.service set status = 'INACTIVE' where id = ?", ultrasound);

        PublicPackage card = catalog.listPublic(Language.KM).stream()
                .filter(p -> p.slug().equals("annual-check")).findFirst().orElseThrow();
        assertEquals(new BigDecimal("120.00"), card.priceUsd());
        assertEquals(new BigDecimal("150.00"), card.originalPriceUsd());
        assertEquals("Package km", card.name());
        assertNull(card.imageUrl());

        PublicPackageDetail detail = catalog.detail("annual-check", Language.KM);
        assertEquals(1, detail.includedServices().size());
        assertEquals(detail.includedServiceSlugs(),
                detail.includedServices().stream().map(s -> s.slug()).toList());
        assertEquals(List.of("Medication"), detail.exclusions());
        assertEquals("Fast for 8 hours.", detail.preparation());
    }

    @Test
    void inactivePackageSlugIsNotFound() {
        admin.createPackage(write("annual-check", 120, 15, allTexts()));

        assertEquals("PACKAGE_NOT_FOUND", assertThrows(CmsException.class,
                () -> catalog.detail("annual-check", Language.EN)).getType());
    }

    @Test
    void slugsAreUnique() {
        admin.createPackage(write("annual-check", 120, 15, List.of()));

        assertEquals("PACKAGE_SLUG_TAKEN", assertThrows(CmsException.class,
                () -> admin.createPackage(write("annual-check", 60, 0, List.of()))).getType());
    }

    @Test
    void packageLongerThanTheShortestPeriodCannotBeSaved() {
        // The seeded afternoon (13:30-17:00) is the shortest period: 210 minutes.
        CmsException tooLong = assertThrows(CmsException.class,
                () -> admin.createPackage(write("long-check", 200, 15, List.of())));

        assertEquals("VALIDATION_ERROR", tooLong.getType());
        assertEquals("durationMinutes", tooLong.getErrors().getFirst().get("field"));
    }

    @Test
    void bookingAPackageCopiesItsDurationAndBuffer() {
        UUID packageId = activePackage("annual-check", 120, 15);

        AppointmentSnapshot booked = bookPackage(packageId, "MORNING");

        assertEquals(AppointmentStatus.PENDING, booked.status());
        assertEquals(packageId, booked.packageId());
        assertNull(booked.serviceId());
        assertEquals(120, booked.durationMinutes());
        assertEquals(15, booked.bufferMinutes());
    }

    @Test
    void editingAPackageDoesNotChangeExistingBookings() {
        UUID packageId = activePackage("annual-check", 120, 15);
        AppointmentSnapshot booked = bookPackage(packageId, "MORNING");
        VersionedPackage current = admin.getPackage(packageId.toString());

        admin.updatePackage(packageId.toString(), etag(current.version()), write("annual-check", 90, 0, List.of()));

        assertEquals(120, appointments.get(booked.id()).durationMinutes());
    }

    @Test
    void bothOrNeitherSelectorIsAValidationError() {
        UUID packageId = activePackage("annual-check", 120, 15);

        AppointmentException both = assertThrows(AppointmentException.class, () -> appointments.request(
                new BookingCommand(bloodTest, date, "MORNING", "en", "Sok Dara", "+85512000001", null, null, null,
                        null, packageId)));
        AppointmentException neither = assertThrows(AppointmentException.class, () -> appointments.request(
                BookingCommand.forPackage(null, date, "MORNING", "en", "Sok Dara", "+85512000001", null, null)));

        assertEquals("VALIDATION_ERROR", both.getType());
        assertEquals("VALIDATION_ERROR", neither.getType());
    }

    @Test
    void packagesAreBookedByPeriodOnly() {
        UUID packageId = activePackage("annual-check", 120, 15);

        AppointmentException exact = assertThrows(AppointmentException.class, () -> appointments.request(
                new BookingCommand(null, date, null, "en", "Sok Dara", "+85512000001", null, null,
                        LocalTime.of(9, 0), null, packageId)));

        assertEquals("VALIDATION_ERROR", exact.getType());
        assertEquals("preferredStartTime", exact.getErrors().getFirst().get("field"));
    }

    @Test
    void anInactivePackageCannotBeBooked() {
        VersionedPackage created = admin.createPackage(write("annual-check", 120, 15, allTexts()));

        assertEquals("PACKAGE_NOT_FOUND", assertThrows(AppointmentException.class,
                () -> bookPackage(created.data().id(), "MORNING")).getType());
    }

    @Test
    void packageCapacityUsesItsOwnDurationAndBuffer() {
        UUID packageId = activePackage("annual-check", 120, 15);
        for (int i = 0; i < 8; i++) {
            phoneCounter++;
            appointments.request(new BookingCommand(ultrasound, date, "MORNING", "Patient " + phoneCounter,
                    String.format("+8551%07d", phoneCounter)));
        }

        // 400 of 480 minutes used; 120 + 15 does not fit.
        assertEquals("PERIOD_FULL", assertThrows(AppointmentException.class,
                () -> bookPackage(packageId, "MORNING")).getType());
        assertTrue(queries.periodAvailability(date, null, packageId).stream()
                .filter(p -> p.code().equals("MORNING")).noneMatch(p -> p.available()));
    }

    @Test
    void receptionConfirmsAPackageWithoutABookingWindow() {
        UUID packageId = activePackage("annual-check", 120, 15);
        UUID doctor = UUID.randomUUID();
        jdbc.update("insert into clinic.doctor (id, full_name, status) values (?, 'Dr. Package', 'ACTIVE')", doctor);
        AppointmentSnapshot booked = bookPackage(packageId, "MORNING");

        AppointmentSnapshot confirmed = appointments.confirm(booked.id(), booked.version(),
                new ConfirmCommand(doctor, date, LocalTime.of(8, 30), null), RECEPTION);

        assertEquals(AppointmentStatus.CONFIRMED, confirmed.status());
        assertEquals(doctor, confirmed.doctorId());
    }

    @Test
    void receptionListShowsThePackage() {
        UUID packageId = activePackage("annual-check", 120, 15);
        AppointmentSnapshot booked = bookPackage(packageId, "MORNING");

        AppointmentListItem item = queries.list(new ListFilter(null, date, null, null, booked.reference()), 0, 10)
                .data().getFirst();

        assertEquals("PACKAGE", item.bookingType());
        assertEquals(packageId, item.packageId());
        assertEquals("Package en", item.packageName());
        assertNull(item.serviceName());
        assertEquals("PACKAGE", queries.detail(booked.id()).data().bookingType());
    }

    private UUID activePackage(String slug, int duration, int buffer) {
        VersionedPackage created = admin.createPackage(write(slug, duration, buffer, allTexts()));
        return admin.changeStatus(created.data().id().toString(), etag(created.version()), ServiceStatus.ACTIVE)
                .data().id();
    }

    private AppointmentSnapshot bookPackage(UUID packageId, String period) {
        phoneCounter++;
        return appointments.request(BookingCommand.forPackage(packageId, date, period, "en",
                "Patient " + phoneCounter, String.format("+8552%07d", phoneCounter), null, null));
    }

    private AdminPackageWrite write(String slug, int duration, int buffer, List<AdminPackageText> texts) {
        return new AdminPackageWrite(slug, new BigDecimal("120"), new BigDecimal("150"), duration, buffer, 10,
                List.of(bloodTest, ultrasound), texts);
    }

    private static List<AdminPackageText> allTexts() {
        return List.of(text("km"), text("en"), text("zh"));
    }

    private static AdminPackageText text(String language) {
        return new AdminPackageText(language, "Package " + language, "Short " + language, "Description " + language,
                "Fast for 8 hours.", List.of("Medication"));
    }

    private static String etag(long version) {
        return "\"" + version + "\"";
    }
}
