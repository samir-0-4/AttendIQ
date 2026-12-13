package com.attendiq.onboarding;

import com.attendiq.common.ApiResponse;
import com.attendiq.common.PageResponse;
import com.attendiq.onboarding.AccountAccessService.ActivationMethod;
import com.attendiq.onboarding.PeopleDtos.*;
import com.attendiq.security.Role;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.List;

@RestController
@RequestMapping("/api/v1/people")
@PreAuthorize("hasAnyRole('ADMIN', 'TEACHER')")
public class PeopleController {
    private final PeopleService people;
    private final StudentBulkImport imports;

    public PeopleController(PeopleService people, StudentBulkImport imports) {
        this.people = people;
        this.imports = imports;
    }

    @GetMapping("/capabilities")
    public ApiResponse<Capabilities> capabilities() {
        return ApiResponse.ok(people.capabilities());
    }

    @GetMapping
    public ApiResponse<PageResponse<Person>> list(@RequestParam(required = false) Role role,
            @RequestParam(required = false) String query, @RequestParam(required = false) Long departmentId,
            @RequestParam(required = false) Long sectionId, @RequestParam(defaultValue = "ALL") AccountStatus status,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "false") boolean newestFirst) {
        Sort sort = newestFirst ? Sort.by(Sort.Direction.DESC, "createdAt", "id") : Sort.by("fullName", "id");
        return ApiResponse.ok(PageResponse.from(people.list(role, query, departmentId, sectionId, status,
                PageRequest.of(Math.max(0, page), Math.max(1, Math.min(100, size)), sort))));
    }

    @PostMapping("/{role}")
    public ResponseEntity<ApiResponse<Result>> create(@PathVariable Role role, @Valid @RequestBody PersonRequest request) {
        return confidential(ApiResponse.ok("Account created", people.create(role, request)));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<Person> update(@PathVariable Long id, @Valid @RequestBody PersonRequest request) {
        return ApiResponse.ok("Account updated", people.update(id, request));
    }

    @PostMapping("/{id}/actions")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<Result>> action(@PathVariable Long id, @Valid @RequestBody ActionRequest request) {
        return confidential(ApiResponse.ok("Account access updated", people.action(id, request)));
    }

    @GetMapping("/student-import/template")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<byte[]> template(@RequestParam(defaultValue = "false") boolean excel) throws IOException {
        String extension = excel ? "xlsx" : "csv";
        String mime = excel ? "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" : "text/csv";
        return ResponseEntity.ok().contentType(MediaType.parseMediaType(mime))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=attendiq-student-import." + extension)
                .body(imports.template(excel));
    }

    @PostMapping("/student-import/preview")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<List<StudentBulkImport.PreviewRow>> preview(@RequestParam MultipartFile file,
            @RequestParam Long sectionId, @RequestParam ActivationMethod activationMethod) {
        return ApiResponse.ok(imports.preview(file, sectionId, activationMethod));
    }

    @PostMapping("/student-import/confirm")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<ApiResponse<StudentBulkImport.Confirmation>> confirm(@RequestParam MultipartFile file,
            @RequestParam Long sectionId, @RequestParam ActivationMethod activationMethod) {
        return confidential(ApiResponse.ok(imports.confirm(file, sectionId, activationMethod)));
    }

    private static <T> ResponseEntity<T> confidential(T response) {
        return ResponseEntity.ok().header(HttpHeaders.CACHE_CONTROL, "no-store").body(response);
    }
}
