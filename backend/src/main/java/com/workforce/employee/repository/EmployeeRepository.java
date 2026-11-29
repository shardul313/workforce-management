package com.workforce.employee.repository;

import com.workforce.employee.entity.Employee;
import com.workforce.common.enums.EmploymentStatus;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.Optional;

public interface EmployeeRepository
        extends JpaRepository<Employee, Long> {

    Optional<Employee> findByEmployeeIdIgnoreCase(
            String employeeId
    );

    boolean existsByEmployeeIdIgnoreCase(
            String employeeId
    );

    boolean existsByEmailIgnoreCase(
            String email
    );

    boolean existsByEmailIgnoreCaseAndIdNot(
            String email,
            Long id
    );

    boolean existsByManager_IdAndEmploymentStatus(
            Long managerId,
            EmploymentStatus employmentStatus
    );

    @Query(value = """
        WITH RECURSIVE team(id) AS (
            SELECT id
            FROM employees
            WHERE manager_id = :managerId

            UNION

            SELECT e.id
            FROM employees e
            JOIN team t ON e.manager_id = t.id
        )
        SELECT id FROM team
        """, nativeQuery = true)
    List<Long> findAllReportIds(
            @Param("managerId") Long managerId
    );

    @Query(value = """
        WITH RECURSIVE ancestors(id, manager_id) AS (
            SELECT id, manager_id
            FROM employees
            WHERE id = :managerId

            UNION

            SELECT e.id, e.manager_id
            FROM employees e
            JOIN ancestors a ON e.id = a.manager_id
        )
        SELECT EXISTS (
            SELECT 1
            FROM ancestors
            WHERE id = :employeeId
        )
        """, nativeQuery = true)
    boolean wouldCreateCycle(
            @Param("employeeId") Long employeeId,
            @Param("managerId") Long managerId
    );

    @Query("""
        SELECT e FROM Employee e
        WHERE (
            :search = ''
            OR LOWER(e.employeeId)
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(e.firstName)
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(e.lastName)
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(CONCAT(e.firstName, ' ', e.lastName))
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(e.email)
                LIKE LOWER(CONCAT('%', :search, '%'))
        )
        AND (
            :departmentId IS NULL
            OR e.department.id = :departmentId
        )
        AND (
            :status IS NULL
            OR e.employmentStatus = :status
        )
        """)
    Page<Employee> searchAll(
            @Param("search") String search,
            @Param("departmentId") Long departmentId,
            @Param("status") EmploymentStatus status,
            Pageable pageable
    );

    @Query("""
        SELECT e FROM Employee e
        WHERE e.id IN :allowedIds
        AND (
            :search = ''
            OR LOWER(e.employeeId)
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(e.firstName)
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(e.lastName)
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(CONCAT(e.firstName, ' ', e.lastName))
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(e.email)
                LIKE LOWER(CONCAT('%', :search, '%'))
        )
        AND (
            :departmentId IS NULL
            OR e.department.id = :departmentId
        )
        AND (
            :status IS NULL
            OR e.employmentStatus = :status
        )
        """)
    Page<Employee> searchScoped(
            @Param("allowedIds") List<Long> allowedIds,
            @Param("search") String search,
            @Param("departmentId") Long departmentId,
            @Param("status") EmploymentStatus status,
            Pageable pageable
    );
}