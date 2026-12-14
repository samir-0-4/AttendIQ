package com.attendiq.timetable;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface TimetableRepository extends JpaRepository<Timetable, Long> {

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    List<Timetable> findByInstitutionIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(Long institutionId);

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    List<Timetable> findByInstitutionIdAndDayOfWeekAndActiveTrue(Long institutionId, int dayOfWeek);

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    List<Timetable> findByTeacherIdAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(Long teacherId);

    @EntityGraph(attributePaths = {"classSection", "subject", "teacher", "teacher.user", "classroom"})
    List<Timetable> findByClassSectionIdInAndActiveTrueOrderByDayOfWeekAscStartTimeAsc(List<Long> sectionIds);

    Optional<Timetable> findByIdAndInstitutionId(Long id, Long institutionId);
}
