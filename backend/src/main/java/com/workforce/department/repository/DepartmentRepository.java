package com.workforce.department.repository;

import com.workforce.department.entity.Department;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;

import java.util.List;

public interface DepartmentRepository
        extends JpaRepository<Department, Long> {

    boolean existsByDepartmentCodeIgnoreCase(
            String departmentCode
    );

    boolean existsByParentDepartment_IdAndActiveTrue(
            Long parentDepartmentId
    );

    @Query("""
        SELECT d FROM Department d
        WHERE (
            :search = ''
            OR LOWER(d.departmentCode)
                LIKE LOWER(CONCAT('%', :search, '%'))
            OR LOWER(d.departmentName)
                LIKE LOWER(CONCAT('%', :search, '%'))
        )
        AND (
            :active IS NULL
            OR d.active = :active
        )
        """)
    Page<Department> searchDepartments(
            @Param("search") String search,
            @Param("active") Boolean active,
            Pageable pageable
    );

    @Query(
        value = """
            SELECT EXISTS (
                SELECT 1
                FROM public.employees
                WHERE department_id = :departmentId
                AND employment_status = 'ACTIVE'
            )
            """,
        nativeQuery = true
    )
    boolean hasActiveEmployees(
            @Param("departmentId") Long departmentId
    );

    @Query(
        value = """
            SELECT EXISTS (
                SELECT 1
                FROM public.positions
                WHERE department_id = :departmentId
                AND is_active = TRUE
            )
            """,
        nativeQuery = true
    )
    boolean hasActivePositions(
            @Param("departmentId") Long departmentId
    );

    @Query(
        value = """
            WITH RECURSIVE descendants AS (
                SELECT id
                FROM public.departments
                WHERE parent_department_id = :departmentId

                UNION

                SELECT d.id
                FROM public.departments d
                JOIN descendants ds
                    ON d.parent_department_id = ds.id
            )
            SELECT EXISTS (
                SELECT 1
                FROM descendants
                WHERE id = :parentId
            )
            """,
        nativeQuery = true
    )
    boolean wouldCreateCycle(
            @Param("departmentId") Long departmentId,
            @Param("parentId") Long parentId
    );

    List<Department> findAllByOrderByDepartmentNameAsc();
}