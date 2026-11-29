package com.workforce.department.entity;

import com.workforce.common.entity.BaseEntity;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "departments", schema = "public")
public class Department extends BaseEntity {

    @Column(
        name = "department_code",
        nullable = false,
        unique = true,
        length = 30
    )
    private String departmentCode;

    @Column(
        name = "department_name",
        nullable = false,
        length = 150
    )
    private String departmentName;

    @Column(
        name = "description",
        columnDefinition = "text"
    )
    private String description;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "parent_department_id")
    private Department parentDepartment;

    @Column(name = "is_active", nullable = false)
    private boolean active = true;
}