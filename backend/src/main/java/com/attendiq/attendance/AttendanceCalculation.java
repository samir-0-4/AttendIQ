package com.attendiq.attendance;

import com.attendiq.institution.InstitutionSettings;
import com.attendiq.timetable.LectureSession;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.Set;

public final class AttendanceCalculation {
    private AttendanceCalculation() {}

    public record Counts(int total, int present, int late, int excused, int absent,
                         double weightedAttended, double percentage) {}

    public static Counts count(Collection<AttendanceRecord> records, InstitutionSettings settings) {
        int present = 0;
        int late = 0;
        int excused = 0;
        int absent = 0;
        for (AttendanceRecord record : records) {
            switch (record.getStatus()) {
                case PRESENT -> present++;
                case LATE -> late++;
                case EXCUSED -> excused++;
                case ABSENT -> absent++;
                case NOT_MARKED -> { }
            }
        }
        BigDecimal lateWeight = settings.isLateCountsAsPresent()
                ? settings.getLateWeight().max(BigDecimal.ZERO).min(BigDecimal.ONE) : BigDecimal.ZERO;
        int countWithFullCredit = present + (settings.isExcusedCountsAsPresent() ? excused : 0);
        double weighted = lateWeight.multiply(BigDecimal.valueOf(late))
                .add(BigDecimal.valueOf(countWithFullCredit)).doubleValue();
        int total = present + late + excused + absent;
        return new Counts(total, present, late, excused, absent, weighted, percentage(weighted, total));
    }

    public static boolean isConductedRecord(AttendanceRecord record, LocalDate today, Set<LocalDate> holidays) {
        LectureSession session = record.getLectureSession();
        return session.getStatus() == LectureSession.SessionStatus.CLOSED
                && !session.getSessionDate().isAfter(today)
                && !holidays.contains(session.getSessionDate())
                && record.getStatus() != AttendanceStatus.NOT_MARKED;
    }

    public static double percentage(double attended, long total) {
        if (total == 0) return 0;
        return Math.round(Math.clamp(attended * 100 / total, 0.0, 100.0) * 100.0) / 100.0;
    }
}
