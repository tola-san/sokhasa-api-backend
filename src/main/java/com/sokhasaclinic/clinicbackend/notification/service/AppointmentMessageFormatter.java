package com.sokhasaclinic.clinicbackend.notification.service;

import com.sokhasaclinic.clinicbackend.appointment.service.AppointmentSnapshot;
import com.sokhasaclinic.clinicbackend.common.time.ClinicTime;
import com.sokhasaclinic.clinicbackend.notification.repository.NotificationJobRepository.PackageSummary;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * The staff summary of a new booking, as Telegram HTML: the whole message in one block quote,
 * with bold labels, blank lines between groups, and the reference and phone in monospace so staff
 * can tap to copy them. Every value is escaped, so patient input cannot add formatting, links or
 * forged lines. The message never includes the patient's email or notes.
 */
@Component
public class AppointmentMessageFormatter {
    /** Messages that start with this are sent with Telegram's HTML parse mode; older queued jobs are plain text. */
    public static final String HTML_PREFIX = "<blockquote>";

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM uuuu", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter SUBMITTED = DateTimeFormatter
            .ofPattern("dd MMM uuuu, HH:mm", Locale.ENGLISH).withZone(ClinicTime.ZONE);

    public String created(AppointmentSnapshot appointment, String serviceName) {
        return created(appointment, serviceName, null);
    }

    /** {@code preferredDoctorName} is the patient's optional, non-binding choice (PD-07); null when none. */
    public String created(AppointmentSnapshot appointment, String serviceName, String preferredDoctorName) {
        StringBuilder message = start("New booking request", appointment)
                .append(field("Service", text(serviceName))).append('\n')
                .append(requested(appointment));
        if (preferredDoctorName != null && !preferredDoctorName.isBlank()) {
            message.append('\n').append(field("Preferred doctor", text(preferredDoctorName)));
        }
        return end(message, appointment);
    }

    /**
     * PK-07, PK-10: a package request says so in its title and label, with the price and visit
     * length, so reception does not take it for a service. Reception assigns the doctor (no preference).
     */
    public String createdPackage(AppointmentSnapshot appointment, PackageSummary pkg) {
        StringBuilder message = start("New package request", appointment)
                .append(field("Package", text(pkg.name() + " (" + price(pkg.priceUsd()) + " · "
                        + duration(pkg.durationMinutes()) + ")"))).append('\n')
                .append(requested(appointment)).append('\n')
                .append(field("Doctor", "Assign when confirming"));
        return end(message, appointment);
    }

    private static StringBuilder start(String title, AppointmentSnapshot appointment) {
        return new StringBuilder(HTML_PREFIX)
                .append("<b>").append(title).append("</b>\n\n")
                .append(field("Reference", code(appointment.reference()))).append("\n\n")
                .append(field("Patient", text(appointment.patientName()))).append('\n')
                .append(field("Phone", code(appointment.patientPhone()))).append("\n\n");
    }

    private static String requested(AppointmentSnapshot appointment) {
        String requestedTime = appointment.preferredStartTime() == null
                ? period(appointment.preferredPeriod()) : TIME.format(appointment.preferredStartTime());
        return field("Requested date", text(DATE.format(appointment.preferredDate()))) + '\n'
                + field("Requested time", text(requestedTime));
    }

    private static String end(StringBuilder message, AppointmentSnapshot appointment) {
        return message.append("\n\n")
                .append(field("Status", "Pending review")).append('\n')
                .append(field("Submitted", text(SUBMITTED.format(appointment.createdAt()) + " (Asia/Phnom_Penh)")))
                .append("</blockquote>")
                .toString();
    }

    /** MORNING → Morning; an unknown code is shown as it is. */
    static String period(String code) {
        if (code == null) return "";
        return switch (code) {
            case "MORNING" -> "Morning";
            case "AFTERNOON" -> "Afternoon";
            default -> code;
        };
    }

    /** $120 for whole dollars, $120.50 otherwise. */
    static String price(BigDecimal usd) {
        BigDecimal value = usd.stripTrailingZeros();
        return "$" + (value.scale() <= 0 ? value.toPlainString() : usd.setScale(2, RoundingMode.HALF_UP).toPlainString());
    }

    /** 45 min, 1 h, 1 h 30 min. */
    static String duration(int minutes) {
        int hours = minutes / 60;
        int rest = minutes % 60;
        if (hours == 0) return rest + " min";
        return rest == 0 ? hours + " h" : hours + " h " + rest + " min";
    }

    private static String field(String label, String value) {
        return "<b>" + label + ":</b>  " + value;
    }

    private static String code(String value) {
        return "<code>" + text(value) + "</code>";
    }

    /** One line of plain text: control and line-break characters become spaces, then HTML is escaped. */
    static String text(String value) {
        String line = value == null ? "" : value.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]", " ");
        return line.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
