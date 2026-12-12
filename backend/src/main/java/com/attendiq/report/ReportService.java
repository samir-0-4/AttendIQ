package com.attendiq.report;

import com.attendiq.attendance.AttendanceRecord;
import com.attendiq.attendance.AttendanceRecordRepository;
import com.attendiq.attendance.AttendanceStatus;
import com.attendiq.audit.AuditService;
import com.attendiq.common.PageResponse;
import com.attendiq.parent.ParentStudentLinkRepository;
import com.attendiq.security.Role;
import com.attendiq.security.SecurityUtils;
import com.attendiq.student.Student;
import com.attendiq.student.StudentRepository;
import com.lowagie.text.Document;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
public class ReportService {

    private final AttendanceRecordRepository attendanceRepository;
    private final StudentRepository studentRepository;
    private final ParentStudentLinkRepository parentLinkRepository;
    private final AuditService auditService;

    public ReportService(AttendanceRecordRepository attendanceRepository,
                         StudentRepository studentRepository,
                         ParentStudentLinkRepository parentLinkRepository,
                         AuditService auditService) {
        this.attendanceRepository = attendanceRepository;
        this.studentRepository = studentRepository;
        this.parentLinkRepository = parentLinkRepository;
        this.auditService = auditService;
    }

    public record ReportRowDto(
            Long recordId,
            LocalDate sessionDate,
            String studentName,
            String rollNumber,
            String departmentName,
            String classSectionName,
            String subjectCode,
            String subjectName,
            String teacherName,
            String status,
            String method
    ) {}

    @Transactional(readOnly = true)
    public List<ReportRowDto> queryRows(LocalDate from, LocalDate to, Long departmentId, Long subjectId,
                                        Long sectionId, Long studentId, AttendanceStatus status, String search) {
        var principal = SecurityUtils.currentUser();
        LocalDate start = from != null ? from : LocalDate.now().minusDays(30);
        LocalDate end = to != null ? to : LocalDate.now();

        Set<Long> allowedStudentIds = resolveAllowedStudentIds(principal.getRole(), principal.getId());

        return attendanceRepository
                .findByInstitutionIdAndLectureSessionSessionDateBetween(principal.getInstitutionId(), start, end)
                .stream()
                .filter(r -> {
                    if (principal.getRole() == Role.TEACHER) {
                        return r.getLectureSession().getTeacher().getUser().getId().equals(principal.getId());
                    }
                    if (allowedStudentIds != null) {
                        return allowedStudentIds.contains(r.getStudent().getId());
                    }
                    return true;
                })
                .filter(r -> departmentId == null || r.getLectureSession().getClassSection().getDepartment().getId().equals(departmentId))
                .filter(r -> subjectId == null || r.getLectureSession().getSubject().getId().equals(subjectId))
                .filter(r -> sectionId == null || r.getLectureSession().getClassSection().getId().equals(sectionId))
                .filter(r -> studentId == null || r.getStudent().getId().equals(studentId))
                .filter(r -> status == null || r.getStatus() == status)
                .filter(r -> {
                    if (search == null || search.isBlank()) return true;
                    String q = search.trim().toLowerCase();
                    return r.getStudent().getUser().getFullName().toLowerCase().contains(q)
                            || r.getStudent().getRollNumber().toLowerCase().contains(q)
                            || r.getLectureSession().getSubject().getCode().toLowerCase().contains(q)
                            || r.getLectureSession().getSubject().getName().toLowerCase().contains(q);
                })
                .sorted(Comparator.comparing((AttendanceRecord r) -> r.getLectureSession().getSessionDate()).reversed())
                .map(r -> new ReportRowDto(
                        r.getId(),
                        r.getLectureSession().getSessionDate(),
                        r.getStudent().getUser().getFullName(),
                        r.getStudent().getRollNumber(),
                        r.getLectureSession().getClassSection().getDepartment().getName(),
                        r.getLectureSession().getClassSection().getName(),
                        r.getLectureSession().getSubject().getCode(),
                        r.getLectureSession().getSubject().getName(),
                        r.getLectureSession().getTeacher().getUser().getFullName(),
                        r.getStatus().name(),
                        r.getMethod().name()
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<ReportRowDto> queryPaged(LocalDate from, LocalDate to, Long departmentId, Long subjectId,
                                                 Long sectionId, Long studentId, AttendanceStatus status, String search,
                                                 int page, int size) {
        List<ReportRowDto> all = queryRows(from, to, departmentId, subjectId, sectionId, studentId, status, search);
        int safeSize = Math.min(100, Math.max(1, size));
        int safePage = Math.max(0, page);
        int startIdx = Math.min(all.size(), safePage * safeSize);
        int endIdx = Math.min(all.size(), startIdx + safeSize);
        int totalPages = (int) Math.ceil((double) all.size() / safeSize);
        return new PageResponse<>(
                all.subList(startIdx, endIdx),
                safePage,
                safeSize,
                all.size(),
                totalPages,
                endIdx >= all.size()
        );
    }

    public byte[] exportCsv(List<ReportRowDto> rows) {
        StringBuilder sb = new StringBuilder();
        sb.append("Date,Roll Number,Student Name,Department,Section,Subject Code,Subject Name,Teacher,Status,Method\n");
        for (ReportRowDto r : rows) {
            sb.append(csvCell(String.valueOf(r.sessionDate()))).append(',')
              .append(csvCell(r.rollNumber())).append(',')
              .append(csvCell(r.studentName())).append(',')
              .append(csvCell(r.departmentName())).append(',')
              .append(csvCell(r.classSectionName())).append(',')
              .append(csvCell(r.subjectCode())).append(',')
              .append(csvCell(r.subjectName())).append(',')
              .append(csvCell(r.teacherName())).append(',')
              .append(csvCell(r.status())).append(',')
              .append(csvCell(r.method())).append('\n');
        }
        auditService.log("REPORT_EXPORT_CSV", "REPORT", null, "SUCCESS", "Rows=" + rows.size());
        return sb.toString().getBytes(StandardCharsets.UTF_8);
    }

    public byte[] exportExcel(List<ReportRowDto> rows) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("Attendance Report");
            String[] headers = {"Date", "Roll Number", "Student Name", "Department", "Section", "Subject Code", "Subject Name", "Teacher", "Status", "Method"};
            Row headerRow = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                headerRow.createCell(i).setCellValue(headers[i]);
            }
            int rowIdx = 1;
            for (ReportRowDto r : rows) {
                Row row = sheet.createRow(rowIdx++);
                row.createCell(0).setCellValue(sanitizeFormula(String.valueOf(r.sessionDate())));
                row.createCell(1).setCellValue(sanitizeFormula(r.rollNumber()));
                row.createCell(2).setCellValue(sanitizeFormula(r.studentName()));
                row.createCell(3).setCellValue(sanitizeFormula(r.departmentName()));
                row.createCell(4).setCellValue(sanitizeFormula(r.classSectionName()));
                row.createCell(5).setCellValue(sanitizeFormula(r.subjectCode()));
                row.createCell(6).setCellValue(sanitizeFormula(r.subjectName()));
                row.createCell(7).setCellValue(sanitizeFormula(r.teacherName()));
                row.createCell(8).setCellValue(sanitizeFormula(r.status()));
                row.createCell(9).setCellValue(sanitizeFormula(r.method()));
            }
            wb.write(out);
            auditService.log("REPORT_EXPORT_EXCEL", "REPORT", null, "SUCCESS", "Rows=" + rows.size());
            return out.toByteArray();
        }
    }

    public byte[] exportPdf(List<ReportRowDto> rows) throws Exception {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Document doc = new Document(PageSize.A4.rotate(), 24, 24, 24, 24);
            PdfWriter.getInstance(doc, out);
            doc.open();
            doc.add(new Paragraph("AttendIQ — Attendance Report", FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16)));
            doc.add(new Paragraph("Generated on " + LocalDate.now() + " | Total records: " + rows.size(),
                    FontFactory.getFont(FontFactory.HELVETICA, 10)));
            doc.add(new Paragraph(" "));

            PdfPTable table = new PdfPTable(7);
            table.setWidthPercentage(100);
            String[] headers = {"Date", "Roll No", "Student", "Section", "Subject", "Status", "Method"};
            for (String h : headers) {
                PdfPCell cell = new PdfPCell(new Phrase(h, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 9)));
                cell.setPadding(5);
                table.addCell(cell);
            }
            for (ReportRowDto r : rows) {
                table.addCell(new Phrase(String.valueOf(r.sessionDate()), FontFactory.getFont(FontFactory.HELVETICA, 8)));
                table.addCell(new Phrase(r.rollNumber(), FontFactory.getFont(FontFactory.HELVETICA, 8)));
                table.addCell(new Phrase(r.studentName(), FontFactory.getFont(FontFactory.HELVETICA, 8)));
                table.addCell(new Phrase(r.classSectionName(), FontFactory.getFont(FontFactory.HELVETICA, 8)));
                table.addCell(new Phrase(r.subjectCode(), FontFactory.getFont(FontFactory.HELVETICA, 8)));
                table.addCell(new Phrase(r.status(), FontFactory.getFont(FontFactory.HELVETICA, 8)));
                table.addCell(new Phrase(r.method(), FontFactory.getFont(FontFactory.HELVETICA, 8)));
            }
            doc.add(table);
            doc.close();
            auditService.log("REPORT_EXPORT_PDF", "REPORT", null, "SUCCESS", "Rows=" + rows.size());
            return out.toByteArray();
        }
    }

    private Set<Long> resolveAllowedStudentIds(Role role, Long userId) {
        if (role == Role.STUDENT) {
            return studentRepository.findByUserId(userId).map(s -> Set.of(s.getId())).orElse(Set.of());
        }
        if (role == Role.PARENT) {
            return parentLinkRepository.findAll().stream()
                    .filter(l -> l.isAuthorized() && l.isConsentGrantedByStudent()
                            && l.getParent().getUser().getId().equals(userId))
                    .map(l -> l.getStudent().getId())
                    .collect(Collectors.toSet());
        }
        return null;
    }

    public static String sanitizeFormula(String value) {
        if (value == null) return "";
        String trimmed = value;
        if (!trimmed.isEmpty()) {
            char first = trimmed.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                trimmed = "'" + trimmed;
            }
        }
        return trimmed;
    }

    private static String csvCell(String value) {
        String safe = sanitizeFormula(value);
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }
}
