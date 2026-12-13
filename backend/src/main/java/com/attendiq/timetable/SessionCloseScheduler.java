package com.attendiq.timetable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneOffset;

@Component
class SessionCloseScheduler {
    private static final Logger LOG = LoggerFactory.getLogger(SessionCloseScheduler.class);

    private final LectureSessionRepository sessions;
    private final TimetableService timetable;

    SessionCloseScheduler(LectureSessionRepository sessions, TimetableService timetable) {
        this.sessions = sessions;
        this.timetable = timetable;
    }

    @Scheduled(initialDelay = 60_000, fixedDelay = 60_000)
    void closeEndedSessions() {
        var candidates = sessions.findAutoCloseCandidates(
                LectureSession.SessionStatus.OPEN, LocalDate.now(ZoneOffset.UTC).plusDays(1));
        for (var candidate : candidates) {
            try {
                timetable.autoClose(candidate.getSessionId(), candidate.getInstitutionId());
            } catch (RuntimeException error) {
                LOG.warn("Could not automatically close lecture session {}", candidate.getSessionId(), error);
            }
        }
    }
}
