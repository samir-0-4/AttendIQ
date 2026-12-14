package com.attendiq;

import com.attendiq.attendance.AttendanceCalculation;
import com.attendiq.attendance.AttendanceRecord;
import com.attendiq.attendance.AttendanceStatus;
import com.attendiq.attendance.CalculatorService;
import com.attendiq.institution.InstitutionSettings;
import com.attendiq.timetable.LectureSession;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class AttendanceCalculationUnitTest {
    @Test
    void appliesInstitutionWeightsOverEligibleRecords() {
        var settings = new InstitutionSettings();
        settings.setLateWeight(new BigDecimal("0.50"));
        settings.setExcusedCountsAsPresent(false);
        var records = List.of(record(AttendanceStatus.PRESENT), record(AttendanceStatus.LATE),
                record(AttendanceStatus.EXCUSED), record(AttendanceStatus.ABSENT),
                record(AttendanceStatus.NOT_MARKED));

        var counts = AttendanceCalculation.count(records, settings);
        assertEquals(4, counts.total());
        assertEquals(1.5, counts.weightedAttended());
        assertEquals(37.5, counts.percentage());
        assertEquals(0, AttendanceCalculation.count(List.of(), settings).percentage());
        var recovery = new CalculatorService().calculate(counts.total(), counts.weightedAttended(), 75, 6);
        assertEquals(37.5, recovery.currentPercentage());
        assertEquals(6, recovery.consecutiveRequiredToReachTarget());
        assertTrue(recovery.achievable());

        settings.setLateCountsAsPresent(false);
        settings.setExcusedCountsAsPresent(true);
        assertEquals(50, AttendanceCalculation.count(records, settings).percentage());
    }

    @Test
    void excludesHolidaysFutureCancelledAndUnfinishedLectures() {
        LocalDate today = LocalDate.of(2026, 9, 14);
        LectureSession session = new LectureSession();
        session.setSessionDate(today);
        session.setStatus(LectureSession.SessionStatus.CLOSED);
        AttendanceRecord record = record(AttendanceStatus.PRESENT);
        record.setLectureSession(session);

        assertTrue(AttendanceCalculation.isConductedRecord(record, today, Set.of()));
        assertFalse(AttendanceCalculation.isConductedRecord(record, today, Set.of(today)));
        assertFalse(AttendanceCalculation.isConductedRecord(record, today.minusDays(1), Set.of()));
        for (var status : List.of(LectureSession.SessionStatus.CANCELLED, LectureSession.SessionStatus.SCHEDULED,
                LectureSession.SessionStatus.OPEN, LectureSession.SessionStatus.RESCHEDULED)) {
            session.setStatus(status);
            assertFalse(AttendanceCalculation.isConductedRecord(record, today, Set.of()));
        }
        session.setStatus(LectureSession.SessionStatus.CLOSED);
        record.setStatus(AttendanceStatus.NOT_MARKED);
        assertFalse(AttendanceCalculation.isConductedRecord(record, today, Set.of()));
    }

    @Test
    void precisionAndNoRemainingLecturesDoNotOverstateRecovery() {
        var calculator = new CalculatorService();
        var justBelow = calculator.calculate(10_000, 7_499.5, 75, 1);
        assertEquals(75, justBelow.currentPercentage());
        assertFalse(justBelow.targetMet());
        assertFalse(justBelow.achievable());
        assertEquals(2, justBelow.consecutiveRequiredToReachTarget());
        assertEquals(0, calculator.calculate(20, 20, 75, 0).maxCanMissWhileStayingAboveTarget());
    }

    private static AttendanceRecord record(AttendanceStatus status) {
        AttendanceRecord record = new AttendanceRecord();
        record.setStatus(status);
        return record;
    }
}
