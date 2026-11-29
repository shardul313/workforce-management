package com.workforce.bulkimport.service;

import com.workforce.bulkimport.dto.ImportModels.*;
import com.workforce.bulkimport.repository.ImportRepository;
import com.workforce.common.dto.PageResponse;
import com.workforce.common.exception.BusinessException;
import com.workforce.common.exception.ResourceNotFoundException;
import com.workforce.common.util.SecurityUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@PreAuthorize("hasRole('HR_ADMIN')")
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class ImportService {
    private static final int MAX_BYTES = 1024 * 1024;
    private final ImportRepository imports;

    @Transactional
    public Job upload(MultipartFile file) {
        String filename = file.getOriginalFilename();
        if (filename == null || filename.isBlank() || filename.length() > 255
                || !filename.toLowerCase(Locale.ROOT).endsWith(".csv")
                || filename.chars().anyMatch(ch -> Character.isISOControl(ch) || ch == '/' || ch == '\\')) {
            throw new BusinessException("Choose a CSV file with a valid filename");
        }
        if (file.isEmpty() || file.getSize() > MAX_BYTES) {
            throw new BusinessException("The CSV file must be between 1 byte and 1 MB");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException ex) {
            throw new BusinessException("Unable to read the uploaded CSV");
        }
        Long uploader = SecurityUtils.getCurrentUserId();
        return imports.find(uploader, imports.enqueue(uploader, filename, content)).orElseThrow();
    }

    public Job get(Long id) {
        return imports.find(SecurityUtils.getCurrentUserId(), id)
                .orElseThrow(() -> new ResourceNotFoundException("Import job not found: " + id));
    }

    public PageResponse<Job> list(Pageable page) {
        return PageResponse.from(imports.list(SecurityUtils.getCurrentUserId(), page));
    }

    public PageResponse<RowError> errors(Long id, Pageable page) {
        get(id);
        return PageResponse.from(imports.errors(id, page));
    }

    public String template() {
        return String.join(",", EmployeeCsv.COLUMNS) + "\r\n";
    }
}