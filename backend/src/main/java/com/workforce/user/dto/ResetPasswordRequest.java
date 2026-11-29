package com.workforce.user.dto;

public record ResetPasswordRequest(
        String password
) {
    @Override
    public String toString() {
        return "ResetPasswordRequest[password=REDACTED]";
    }
}