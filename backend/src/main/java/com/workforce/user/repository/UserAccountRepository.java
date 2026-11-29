package com.workforce.user.repository;

import com.workforce.common.enums.RoleName;
import com.workforce.user.dto.UserAccountResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.*;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.*;

@Repository
@RequiredArgsConstructor
public class UserAccountRepository {
    private static final String FROM = """
            FROM users u JOIN employees e ON e.id = u.employee_id
            """;
    private static final String SELECT = """
            SELECT u.id, u.employee_id, e.employee_id AS employee_code,
                   e.first_name || ' ' || e.last_name AS employee_name,
                   u.username, u.is_enabled, u.last_login_at, u.created_at, u.updated_at,
                   ARRAY(SELECT r.role_name FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                         WHERE ur.user_id = u.id ORDER BY r.role_name) AS account_roles
            """;
    private static final RowMapper<UserAccountResponse> MAPPER = (rs, row) -> {
        var lastLogin = rs.getTimestamp("last_login_at");
        List<RoleName> roles = Arrays.stream((String[]) rs.getArray("account_roles").getArray())
                .map(RoleName::valueOf).toList();
        return new UserAccountResponse(rs.getLong("id"), rs.getLong("employee_id"), rs.getString("employee_code"),
                rs.getString("employee_name"), rs.getString("username"), rs.getBoolean("is_enabled"), roles,
                lastLogin == null ? null : lastLogin.toInstant(),
                rs.getObject("created_at", java.time.OffsetDateTime.class).toInstant(),
                rs.getObject("updated_at", java.time.OffsetDateTime.class).toInstant());
    };
    private final NamedParameterJdbcTemplate jdbc;

    public Optional<UserAccountResponse> find(Long id) {
        return jdbc.query(SELECT + FROM + " WHERE u.id = :id", Map.of("id", id), MAPPER).stream().findFirst();
    }

    public Page<UserAccountResponse> search(String search, Boolean enabled, RoleName role, Pageable page) {
        StringBuilder where = new StringBuilder("""
                WHERE (strpos(lower(u.username), :query) > 0 OR strpos(lower(e.employee_id), :query) > 0
                       OR strpos(lower(e.first_name || ' ' || e.last_name), :query) > 0)
                """);
        var parameters = new MapSqlParameterSource("query", search.strip().toLowerCase(Locale.ROOT));
        if (enabled != null) {
            where.append(" AND u.is_enabled = :enabled");
            parameters.addValue("enabled", enabled);
        }
        if (role != null) {
            where.append("""
                     AND EXISTS (SELECT 1 FROM user_roles ur JOIN roles r ON r.id = ur.role_id
                                 WHERE ur.user_id = u.id AND r.role_name = :role)
                    """);
            parameters.addValue("role", role.name());
        }
        long count = Objects.requireNonNull(jdbc.queryForObject("SELECT count(*) " + FROM + where, parameters, Long.class));
        parameters.addValue("size", page.getPageSize()).addValue("offset", page.getOffset());
        var accounts = jdbc.query(SELECT + FROM + where + " ORDER BY lower(u.username), u.id LIMIT :size OFFSET :offset",
                parameters, MAPPER);
        return new PageImpl<>(accounts, page, count);
    }

    public Long insert(Long employeeId, String username, String hash) {
        return jdbc.getJdbcTemplate().queryForObject("""
                INSERT INTO users(employee_id, username, password_hash)
                VALUES (?, ?, ?) RETURNING id
                """, Long.class, employeeId, username, hash);
    }

    public void replaceRoles(Long id, Set<RoleName> roles) {
        var parameters = new MapSqlParameterSource("id", id)
                .addValue("roles", roles.stream().map(role -> Objects.requireNonNull(role).name()).toList());
        jdbc.update("DELETE FROM user_roles WHERE user_id = :id", parameters);
        int inserted = jdbc.update("""
                INSERT INTO user_roles(user_id, role_id)
                SELECT :id, id FROM roles WHERE role_name IN (:roles)
                """, parameters);
        if (inserted != roles.size()) {
            throw new IllegalStateException("One or more role definitions are missing");
        }
    }

    public void touch(Long id) {
        jdbc.getJdbcTemplate().update("UPDATE users SET updated_at = now() WHERE id = ?", id);
    }

    public void setEnabled(Long id, boolean enabled) {
        jdbc.getJdbcTemplate().update("""
                UPDATE users SET is_enabled = ?, updated_at = now(),
                    token_version = token_version + CASE WHEN is_enabled THEN 1 ELSE 0 END
                WHERE id = ? AND is_enabled <> ?
                """, enabled, id, enabled);
    }

    public void resetPassword(Long id, String hash) {
        jdbc.getJdbcTemplate().update("""
                UPDATE users SET password_hash = ?, token_version = token_version + 1, updated_at = now()
                WHERE id = ?
                """, hash, id);
    }
}