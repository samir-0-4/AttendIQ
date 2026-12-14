package com.attendiq.attendance;

import com.attendiq.common.BusinessException;
import com.attendiq.security.SecurityUtils;
import com.attendiq.timetable.LectureSession;
import com.attendiq.timetable.LectureSessionAccess;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class AttendanceWorkbookService {
    private static final int MAX_ROWS = 2_000;
    private static final long MAX_BYTES = 2 * 1024 * 1024;

    private final AttendanceService attendance;
    private final LectureSessionAccess access;

    public AttendanceWorkbookService(AttendanceService attendance, LectureSessionAccess access) {
        this.attendance = attendance;
        this.access = access;
    }

    public record ImportRow(int rowNumber, String identifier, String studentName,
                            AttendanceStatus status, String remarks, String error) {}

    private record RowForStudent(ImportRow result, Long studentId) {}

    public record Preview(List<ImportRow> rows, long validCount, long invalidCount) {}

    public record ImportResult(int processed, long skipped, List<ImportRow> rows) {}

    @Transactional(readOnly = true)
    public byte[] template(Long sessionId) throws IOException {
        var roster = attendance.getSessionRosterAttendance(sessionId);
        try (var workbook = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var sheet = workbook.createSheet("Attendance");
            var headers = sheet.createRow(0);
            headers.createCell(0).setCellValue("Roll Number");
            headers.createCell(1).setCellValue("Student Name");
            headers.createCell(2).setCellValue("Status");
            headers.createCell(3).setCellValue("Remarks");
            int rowNumber = 1;
            for (var student : roster) {
                var row = sheet.createRow(rowNumber++);
                row.createCell(0).setCellValue(student.rollNumber());
                row.createCell(1).setCellValue(student.studentName());
            }
            sheet.createFreezePane(0, 1);
            sheet.setColumnWidth(0, 24 * 256);
            sheet.setColumnWidth(1, 40 * 256);
            sheet.setColumnWidth(2, 18 * 256);
            sheet.setColumnWidth(3, 40 * 256);
            workbook.write(output);
            return output.toByteArray();
        }
    }

    @Transactional(readOnly = true)
    public Preview preview(Long sessionId, MultipartFile file) {
        var rows = parse(sessionId, file).stream().map(RowForStudent::result).toList();
        long invalid = rows.stream().filter(row -> row.error() != null).count();
        return new Preview(rows, rows.size() - invalid, invalid);
    }

    @Transactional
    public ImportResult importWorkbook(Long sessionId, MultipartFile file) {
        LectureSession session = access.lockSession(sessionId, SecurityUtils.currentInstitutionId());
        access.requireStaff(session);
        if (session.getStatus() != LectureSession.SessionStatus.OPEN || access.isHoliday(session)) {
            throw new BusinessException("Open the lecture before importing attendance.");
        }
        var parsed = parse(sessionId, file);
        var valid = parsed.stream().filter(row -> row.result().error() == null)
                .map(row -> new AttendanceService.BulkMarkItem(row.studentId(), row.result().status(), row.result().remarks()))
                .toList();
        if (!valid.isEmpty()) attendance.markBulk(sessionId, valid, AttendanceMethod.EXCEL, false);
        return new ImportResult(valid.size(), parsed.size() - valid.size(),
                parsed.stream().map(RowForStudent::result).toList());
    }

    private List<RowForStudent> parse(Long sessionId, MultipartFile file) {
        String filename = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        if (file.isEmpty() || file.getSize() > MAX_BYTES || !filename.endsWith(".xlsx")) {
            throw new BusinessException("Upload a non-empty .xlsx workbook of at most 2 MB.");
        }

        var roster = attendance.getSessionRosterAttendance(sessionId).stream()
                .collect(Collectors.toMap(row -> normalize(row.rollNumber()), Function.identity()));
        try (var source = file.getInputStream(); var workbook = new XSSFWorkbook(source)) {
            if (workbook.getNumberOfSheets() == 0) throw new BusinessException("The workbook has no attendance sheet.");
            var sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS) throw new BusinessException("An import can contain at most 2,000 rows.");
            var formatter = new DataFormatter(Locale.ROOT);
            var header = sheet.getRow(0);
            if (header == null || !normalize(cell(header, 0, formatter)).contains("roll")) {
                throw new BusinessException("Use the attendance template with a Roll Number column.");
            }
            int statusColumn = normalize(cell(header, 1, formatter)).equals("student name") ? 2 : 1;
            if (!normalize(cell(header, statusColumn, formatter)).equals("status")) {
                throw new BusinessException("Use the attendance template with a Status column.");
            }
            List<RowForStudent> results = new ArrayList<>();
            Map<String, Integer> identifierCounts = new HashMap<>();
            for (Row row : sheet) {
                if (row.getRowNum() == 0) continue;
                String identifier = cell(row, 0, formatter);
                String rawStatus = cell(row, statusColumn, formatter);
                String rawRemarks = cell(row, statusColumn + 1, formatter);
                if (identifier.isBlank() && rawStatus.isBlank() && rawRemarks.isBlank()) continue;
                identifierCounts.merge(normalize(identifier), 1, Integer::sum);
                var student = roster.get(normalize(identifier));
                var status = importStatus(rawStatus);
                String error = null;
                if (student == null) error = "Roll number is missing or outside this lecture roster.";
                else if (status == null) error = "Use PRESENT, ABSENT, LATE, or EXCUSED.";
                else if (rawRemarks.length() > 500) error = "Remarks must contain at most 500 characters.";
                else if (student.status() != AttendanceStatus.NOT_MARKED && student.status() != status) {
                    error = "This student already has a different attendance status. Review it in the roster.";
                }
                results.add(new RowForStudent(new ImportRow(row.getRowNum() + 1, identifier,
                        student == null ? null : student.studentName(), status,
                        rawRemarks.isBlank() ? null : rawRemarks, error), student == null ? null : student.studentId()));
            }
            return results.stream().map(row -> {
                var result = row.result();
                if (!result.identifier().isBlank() && identifierCounts.get(normalize(result.identifier())) > 1) {
                    return new RowForStudent(new ImportRow(result.rowNumber(), result.identifier(), result.studentName(),
                            result.status(), result.remarks(), "Duplicate roll number in the workbook."), row.studentId());
                }
                return row;
            }).toList();
        } catch (IOException | IllegalArgumentException error) {
            throw new BusinessException("The workbook could not be read. Save it as an .xlsx file and try again.");
        }
    }

    private static String cell(Row row, int index, DataFormatter formatter) {
        var cell = row.getCell(index);
        if (cell != null && cell.getCellType() == CellType.FORMULA) {
            return "[formula]";
        }
        return formatter.formatCellValue(cell).strip();
    }

    private static String normalize(String value) {
        return value.strip().toLowerCase(Locale.ROOT);
    }

    private static AttendanceStatus importStatus(String value) {
        return switch (value.strip().toUpperCase(Locale.ROOT)) {
            case "PRESENT" -> AttendanceStatus.PRESENT;
            case "ABSENT" -> AttendanceStatus.ABSENT;
            case "LATE" -> AttendanceStatus.LATE;
            case "EXCUSED" -> AttendanceStatus.EXCUSED;
            default -> null;
        };
    }
}
