package com.workforce.employee.entity;

import com.workforce.common.entity.BaseEntity;
import com.workforce.common.enums.EmploymentStatus;
import com.workforce.department.entity.Department;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Entity
@Table(name = "employees", schema = "public")
@Getter
@Setter
@NoArgsConstructor
public class Employee extends BaseEntity {

    @Column(name = "employee_id",
            nullable = false,
            unique = true,
            length = 30,
            updatable = false)
    private String employeeId;

    @Column(name = "first_name",
            nullable = false,
            length = 100)
    private String firstName;

    @Column(name = "last_name",
            nullable = false,
            length = 100)
    private String lastName;

    @Column(name = "email",
            nullable = false,
            length = 255)
    private String email;

    @Column(name = "phone_number", length = 20)
    private String phoneNumber;

    @Column(name = "address", columnDefinition = "text")
    private String address;

    @Column(name = "date_of_joining", nullable = false)
    private LocalDate dateOfJoining;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "department_id", nullable = false)
    private Department department;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "manager_id")
    private Employee manager;

    @Enumerated(EnumType.STRING)
    @Column(name = "employment_status",
            nullable = false,
            length = 20)
    private EmploymentStatus employmentStatus =
            EmploymentStatus.ACTIVE;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;
}