package com.attendiq.notification;

import org.springframework.data.jpa.repository.JpaRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface HolidayRepository extends JpaRepository<Holiday, Long> {
    List<Holiday> findByInstitutionIdOrderByHolidayDateDesc(Long institutionId);
    Optional<Holiday> findByIdAndInstitutionId(Long id, Long institutionId);
    boolean existsByInstitutionIdAndHolidayDate(Long institutionId, LocalDate date);
    List<Holiday> findByInstitutionIdAndHolidayDateBetween(Long institutionId, LocalDate start, LocalDate end);
}
