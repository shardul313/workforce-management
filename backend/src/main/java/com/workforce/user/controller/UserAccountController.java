package com.workforce.user.controller;

import com.workforce.common.dto.*;
import com.workforce.common.enums.RoleName;
import com.workforce.common.exception.BusinessException;
import com.workforce.user.dto.*;
import com.workforce.user.service.UserAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/admin/users")
@RequiredArgsConstructor
public class UserAccountController {
    private final UserAccountService service;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<UserAccountResponse> create(@Valid @RequestBody CreateUserRequest request) {
        return ApiResponse.success("User account created", service.create(request));
    }

    @GetMapping("/{id}")
    public ApiResponse<UserAccountResponse> get(@PathVariable Long id) {
        return ApiResponse.success("User account retrieved", service.get(id));
    }

    @GetMapping
    public ApiResponse<PageResponse<UserAccountResponse>> search(
            @RequestParam(defaultValue = "") String search, @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) RoleName role, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new BusinessException("Invalid pagination parameters");
        }
        return ApiResponse.success("User accounts retrieved",
                service.search(search, enabled, role, PageRequest.of(page, size)));
    }

    @PutMapping("/{id}/roles")
    public ApiResponse<UserAccountResponse> updateRoles(
            @PathVariable Long id, @Valid @RequestBody UpdateUserRolesRequest request) {
        return ApiResponse.success("User account roles updated", service.updateRoles(id, request.roles()));
    }

    @PatchMapping("/{id}/enable")
    public ApiResponse<UserAccountResponse> enable(@PathVariable Long id) {
        return ApiResponse.success("User account enabled", service.setEnabled(id, true));
    }

    @PatchMapping("/{id}/disable")
    public ApiResponse<UserAccountResponse> disable(@PathVariable Long id) {
        return ApiResponse.success("User account disabled", service.setEnabled(id, false));
    }

    @PatchMapping("/{id}/reset-password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetPassword(@PathVariable Long id, @Valid @RequestBody ResetPasswordRequest request) {
        service.resetPassword(id, request.password());
    }
}