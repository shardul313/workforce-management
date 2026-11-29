package com.workforce.bulkimport.controller;

import com.workforce.bulkimport.dto.ImportModels.*;
import com.workforce.bulkimport.service.ImportService;
import com.workforce.common.dto.*;
import com.workforce.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/imports")
@RequiredArgsConstructor
public class ImportController {
    private final ImportService imports;

    @PostMapping(value = "/employees", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<Job>> upload(@RequestParam MultipartFile file) {
        Job job = imports.upload(file);
        return ResponseEntity.accepted().location(URI.create("/api/v1/imports/jobs/" + job.id()))
                .body(ApiResponse.success("Employee import queued", job));
    }

    @GetMapping("/employees/template")
    public ResponseEntity<String> template() {
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=employee-import-template.csv")
                .body(imports.template());
    }

    @GetMapping("/jobs")
    public ApiResponse<PageResponse<Job>> list(@RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        return ApiResponse.success("Import jobs retrieved", imports.list(page(page, size)));
    }

    @GetMapping("/jobs/{id}")
    public ApiResponse<Job> get(@PathVariable Long id) {
        return ApiResponse.success("Import job retrieved", imports.get(id));
    }

    @GetMapping("/jobs/{id}/errors")
    public ApiResponse<PageResponse<RowError>> errors(@PathVariable Long id, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ApiResponse.success("Import errors retrieved", imports.errors(id, page(page, size)));
    }

    private PageRequest page(int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid pagination parameters");
        }
        return PageRequest.of(page, size);
    }
}