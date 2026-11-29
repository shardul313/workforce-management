package com.workforce.bulkimport.service;

import com.workforce.bulkimport.repository.ImportRepository;
import com.workforce.bulkimport.repository.ImportRepository.*;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.common.enums.ImportStatus;
import com.workforce.common.exception.*;
import com.workforce.employee.dto.EmployeeCreateRequest;
import com.workforce.employee.service.EmployeeService;
import com.workforce.reporting.repository.ReportingRepository;
import com.workforce.security.CustomUserDetails;
import com.workforce.security.CustomUserDetailsService;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Locale;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ImportProcessor {
    private final ImportRepository imports;
    private final EmployeeService employees;
    private final CustomUserDetailsService users;
    private final ReportingRepository reporting;
    private final ObjectMapper mapper;
    private final Validator validator;

    @Transactional
    public boolean advance() {
        var candidate = imports.claim();
        if (candidate.isEmpty()) {
            return false;
        }
        Claim job = candidate.orElseThrow();
        if (job.status() == ImportStatus.QUEUED) {
            stage(job.id());
            return true;
        }

        JobRow row = imports.nextRow(job.id()).orElse(null);
        if (row == null) {
            imports.failJob(job.id(), "No pending row is available for this import");
            return true;
        }

        reporting.lockOrganization();
        CustomUserDetails uploader = loadUploader(job.uploader());
        if (uploader == null) {
            imports.failJob(job.id(), "The uploader no longer has permission to import employees");
            return true;
        }
        process(job, row, uploader);
        return true;
    }

    @Transactional
    public void recordFailure(RejectedRow failure) {
        imports.recordFailure(failure.job, failure.row, failure.code, failure.getMessage());
    }

    private void stage(Long job) {
        try {
            byte[] source = imports.payload(job)
                    .orElseThrow(() -> new BusinessException("The uploaded CSV is unavailable"));
            var rows = EmployeeCsv.read(source).stream()
                    .map(row -> new Staged(row.number(), mapper.writeValueAsString(row)))
                    .toList();
            imports.stage(job, rows);
        } catch (BusinessException ex) {
            imports.failJob(job, ex.getMessage());
        }
    }

    private CustomUserDetails loadUploader(Long id) {
        try {
            var user = users.loadUserById(id);
            if (user.isEnabled() && user.getAuthorities().stream()
                    .anyMatch(authority -> "ROLE_HR_ADMIN".equals(authority.getAuthority()))) {
                return user;
            }
        } catch (UsernameNotFoundException ex) {
            return null;
        }
        return null;
    }

    private void process(Claim job, JobRow row, CustomUserDetails uploader) {
        var previous = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(new UsernamePasswordAuthenticationToken(uploader, null, uploader.getAuthorities()));
        SecurityContextHolder.setContext(context);
        try {
            EmployeeCreateRequest request = request(mapper.readTree(row.data()));
            var errors = validator.validate(request).stream()
                    .map(error -> error.getPropertyPath() + " " + error.getMessage())
                    .sorted().collect(Collectors.joining("; "));
            if (!errors.isEmpty()) {
                throw new BusinessException(errors);
            }
            imports.recordSuccess(job.id(), row.id(), employees.create(request).id());
        } catch (BusinessException | ResourceNotFoundException ex) {
            throw new RejectedRow(job.id(), row.id(), "INVALID_ROW", ex.getMessage());
        } catch (ConflictException | DataIntegrityViolationException ex) {
            String message = ex instanceof ConflictException ? ex.getMessage() : "Employee data conflicts with existing records";
            throw new RejectedRow(job.id(), row.id(), "CONFLICT", message);
        } finally {
            SecurityContextHolder.setContext(previous);
        }
    }

    private EmployeeCreateRequest request(JsonNode row) {
        if (row.path("wrongColumnCount").asBoolean()) {
            throw new BusinessException("Column count does not match the CSV header");
        }
        JsonNode data = row.path("values");
        return new EmployeeCreateRequest(text(data, "employeeId"), text(data, "firstName"), text(data, "lastName"),
                text(data, "email"), text(data, "phoneNumber"), text(data, "address"), date(data),
                number(data, "departmentId"), number(data, "positionId"), number(data, "managerId"), status(data));
    }

    private String text(JsonNode data, String field) {
        String value = data.path(field).asString("");
        return value.isBlank() ? null : value;
    }

    private Long number(JsonNode data, String field) {
        String value = text(data, field);
        try {
            return value == null ? null : Long.valueOf(value);
        } catch (NumberFormatException ex) {
            throw new BusinessException(field + " must be a whole number");
        }
    }

    private LocalDate date(JsonNode data) {
        String value = text(data, "dateOfJoining");
        try {
            return value == null ? null : LocalDate.parse(value);
        } catch (DateTimeParseException ex) {
            throw new BusinessException("dateOfJoining must be a valid date in YYYY-MM-DD format");
        }
    }

    private EmploymentStatus status(JsonNode data) {
        String value = text(data, "employmentStatus");
        try {
            return value == null ? EmploymentStatus.ACTIVE : EmploymentStatus.valueOf(value.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new BusinessException("employmentStatus must be ACTIVE or INACTIVE");
        }
    }

    public static final class RejectedRow extends RuntimeException {
        private final Long job;
        private final Long row;
        private final String code;

        private RejectedRow(Long job, Long row, String code, String message) {
            super(message);
            this.job = job;
            this.row = row;
            this.code = code;
        }
    }
}