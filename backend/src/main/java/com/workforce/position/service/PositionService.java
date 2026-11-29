package com.workforce.position.service;

import com.workforce.common.dto.PageResponse;
import com.workforce.position.dto.*;
import org.springframework.data.domain.Pageable;

import java.util.List;

public interface PositionService {
    PositionResponse create(PositionCreateRequest request);
    PositionResponse update(Long id, PositionUpdateRequest request);
    PositionResponse get(Long id);
    PageResponse<PositionResponse> search(String search, Long department, Boolean active, Boolean vacant, Pageable page);
    PageResponse<PositionResponse> vacancies(Long department, Pageable page);
    PositionResponse setActive(Long id, boolean active);
    PositionAssignmentResponse assign(Long id, PositionAssignmentRequest request);
    PositionAssignmentResponse end(Long id, EndAssignmentRequest request);
    List<PositionAssignmentResponse> positionHistory(Long id);
    List<PositionAssignmentResponse> employeeHistory(Long id);
    PositionAssignmentResponse current(Long id);
}