package com.workforce.employee.dto;

import jakarta.validation.constraints.Size;

public record SelfServiceUpdateRequest(

        @Size(max = 20)
        String phoneNumber,

        @Size(max = 2000)
        String address
) {}