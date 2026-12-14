package com.attendiq.onboarding;

import com.attendiq.common.BusinessException;
import com.attendiq.onboarding.AccountAccessService.ActivationMethod;
import com.attendiq.onboarding.PeopleDtos.PersonRequest;
import com.attendiq.onboarding.PeopleDtos.Result;
import com.attendiq.security.Role;
import jakarta.validation.Validator;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

@Service
public class StudentBulkImport {
    private static final int MAX_ROWS = 50;
    private static final List<String> HEADER = List.of("fullName", "email", "rollNumber", "admissionNumber", "admissionDate", "phone");

    public record PreviewRow(int row, String fullName, String email, String rollNumber, String error) {}
    public record Confirmation(List<PreviewRow> failed, List<Result> created) {}
    private record ImportRow(int row, PersonRequest request, PreviewRow preview) {}

    private final PeopleService people;
    private final Validator validator;

    public StudentBulkImport(PeopleService people, Validator validator) {
        this.people = people;
        this.validator = validator;
    }

    public List<PreviewRow> preview(MultipartFile file, Long sectionId, ActivationMethod method) {
        return parse(file, sectionId, method).stream().map(ImportRow::preview).toList();
    }

    public Confirmation confirm(MultipartFile file, Long sectionId, ActivationMethod method) {
        List<PreviewRow> failed = new ArrayList<>();
        List<Result> created = new ArrayList<>();
        for (ImportRow row : parse(file, sectionId, method)) {
            PreviewRow preview = row.preview();
            if (preview.error() != null) {
                failed.add(preview);
                continue;
            }
            try {
                created.add(people.create(Role.STUDENT, row.request()));
            } catch (BusinessException ex) {
                failed.add(error(preview, ex.getMessage()));
            } catch (DataIntegrityViolationException ex) {
                failed.add(error(preview, "This record conflicts with another recently saved account."));
            }
        }
        return new Confirmation(failed, created);
    }

    public byte[] template(boolean excel) throws IOException {
        if (!excel) return (String.join(",", HEADER) + "\r\n").getBytes(StandardCharsets.UTF_8);
        try (var book = new XSSFWorkbook(); var output = new java.io.ByteArrayOutputStream()) {
            Row header = book.createSheet("Students").createRow(0);
            for (int index = 0; index < HEADER.size(); index++) header.createCell(index).setCellValue(HEADER.get(index));
            book.write(output);
            return output.toByteArray();
        }
    }

    private List<ImportRow> parse(MultipartFile file, Long sectionId, ActivationMethod method) {
        if (file.isEmpty() || file.getSize() > 2_000_000) throw new BusinessException("Upload a nonempty file smaller than 2 MB.");
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase(Locale.ROOT);
        List<List<String>> rows;
        try {
            if (name.endsWith(".csv")) rows = csv(new String(file.getBytes(), StandardCharsets.UTF_8).replaceFirst("^\uFEFF", ""));
            else if (name.endsWith(".xlsx")) rows = excel(file);
            else throw new BusinessException("Upload a CSV or XLSX student template.");
        } catch (BusinessException ex) {
            throw ex;
        } catch (IOException | RuntimeException ex) {
            throw new BusinessException("The uploaded file could not be read.");
        }
        if (rows.isEmpty() || !rows.getFirst().equals(HEADER)) {
            throw new BusinessException("The file must use the columns from the student import template.");
        }
        if (rows.size() - 1 > MAX_ROWS) throw new BusinessException("Upload at most 50 students per file.");
        List<ImportRow> preview = new ArrayList<>();
        Set<String> seenEmails = new HashSet<>();
        Set<String> seenRolls = new HashSet<>();
        Set<String> seenAdmissionNumbers = new HashSet<>();
        for (int index = 1; index < rows.size(); index++) {
            List<String> fields = rows.get(index);
            if (fields.stream().allMatch(String::isBlank)) continue;
            String nameValue = value(fields, 0);
            String email = value(fields, 1);
            String roll = value(fields, 2);
            String admission = value(fields, 3);
            PreviewRow line = new PreviewRow(index + 1, nameValue, email, roll, null);
            if (fields.size() > HEADER.size()) {
                preview.add(new ImportRow(index + 1, null, error(line, "Extra columns found.")));
                continue;
            }
            LocalDate date;
            try {
                date = LocalDate.parse(value(fields, 4));
            } catch (DateTimeParseException ex) {
                preview.add(new ImportRow(index + 1, null, error(line, "Use YYYY-MM-DD for the admission date.")));
                continue;
            }
            var request = new PersonRequest(nameValue, email, value(fields, 5), roll, null, null, null, null,
                    sectionId, admission, date, null, null, method);
            String message = validator.validate(request).stream().findFirst()
                    .map(v -> v.getPropertyPath() + " " + v.getMessage()).orElse(null);
            if (message == null && (!seenEmails.add(email.toLowerCase(Locale.ROOT))
                    || !seenRolls.add(roll.toUpperCase(Locale.ROOT))
                    || !seenAdmissionNumbers.add(admission.toUpperCase(Locale.ROOT)))) {
                message = "Duplicate email, roll number, or admission number in this file.";
            }
            if (message == null) message = people.validateStudentImport(request);
            preview.add(new ImportRow(index + 1, request, message == null ? line : error(line, message)));
        }
        if (preview.isEmpty()) throw new BusinessException("The import does not contain any student rows.");
        return preview;
    }

    private static PreviewRow error(PreviewRow row, String message) {
        return new PreviewRow(row.row(), row.fullName(), row.email(), row.rollNumber(), message);
    }

    private static String value(List<String> values, int index) {
        return index < values.size() ? values.get(index).trim() : "";
    }

    private static List<List<String>> excel(MultipartFile file) throws IOException {
        try (var input = file.getInputStream(); var workbook = new XSSFWorkbook(input)) {
            var sheet = workbook.getSheetAt(0);
            if (sheet.getLastRowNum() > MAX_ROWS) throw new BusinessException("Upload at most 50 students per file.");
            var formatter = new DataFormatter(Locale.ROOT);
            List<List<String>> rows = new ArrayList<>();
            for (int index = 0; index <= sheet.getLastRowNum(); index++) {
                Row row = sheet.getRow(index);
                List<String> cells = new ArrayList<>();
                if (row != null) {
                    for (int column = 0; column < Math.min(HEADER.size() + 1, row.getLastCellNum()); column++) {
                        Cell cell = row.getCell(column);
                        if (cell != null && cell.getCellType() == CellType.FORMULA) {
                            throw new BusinessException("Replace spreadsheet formulas with their values before importing.");
                        }
                        cells.add(column == 4 && index > 0 && cell != null && cell.getCellType() == CellType.NUMERIC
                                && DateUtil.isCellDateFormatted(cell) ? cell.getLocalDateTimeCellValue().toLocalDate().toString()
                                : formatter.formatCellValue(cell).trim());
                    }
                    while (cells.size() > HEADER.size() && cells.getLast().isBlank()) cells.removeLast();
                }
                rows.add(cells);
            }
            return rows;
        }
    }

    private static List<List<String>> csv(String content) {
        List<List<String>> rows = new ArrayList<>();
        List<String> row = new ArrayList<>();
        StringBuilder cell = new StringBuilder();
        boolean quoted = false;
        boolean closedQuote = false;
        for (int index = 0; index < content.length(); index++) {
            char character = content.charAt(index);
            if (quoted) {
                if (character == '"') {
                    if (index + 1 < content.length() && content.charAt(index + 1) == '"') {
                        cell.append('"');
                        index++;
                    } else {
                        quoted = false;
                        closedQuote = true;
                    }
                } else cell.append(character);
            } else if (character == ',' || character == '\r' || character == '\n') {
                row.add(cell.toString().trim());
                cell.setLength(0);
                closedQuote = false;
                if (character != ',') {
                    rows.add(row);
                    if (rows.size() > MAX_ROWS + 1) throw new BusinessException("Upload at most 50 students per file.");
                    row = new ArrayList<>();
                    if (character == '\r' && index + 1 < content.length() && content.charAt(index + 1) == '\n') index++;
                }
            } else if (character == '"' && cell.isEmpty() && !closedQuote) quoted = true;
            else if (closedQuote || character == '"') throw new BusinessException("Invalid CSV quoting.");
            else cell.append(character);
        }
        if (quoted) throw new BusinessException("A quoted CSV cell is not closed.");
        if (!row.isEmpty() || !cell.isEmpty() || closedQuote) {
            row.add(cell.toString().trim());
            rows.add(row);
        }
        return rows;
    }
}
