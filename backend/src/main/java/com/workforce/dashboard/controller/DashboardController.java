package com.workforce.dashboard.controller;

import com.workforce.common.dto.ApiResponse;
import com.workforce.dashboard.dto.DashboardModels.Dashboard;
import com.workforce.dashboard.service.DashboardService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/dashboard")
@RequiredArgsConstructor
public class DashboardController {
    private final DashboardService dashboard;

    @GetMapping
    public ApiResponse<Dashboard> overview() {
        return ApiResponse.success("Dashboard retrieved", dashboard.overview());
    }
}