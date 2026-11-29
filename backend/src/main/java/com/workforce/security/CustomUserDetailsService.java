package com.workforce.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class CustomUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbcTemplate;

    public CustomUserDetailsService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public UserDetails loadUserByUsername(String username) {

        return loadUser(
                "LOWER(u.username) = LOWER(?)",
                username
        );
    }

    public CustomUserDetails loadUserById(Long userId) {

        return loadUser("u.id = ?", userId);
    }

    private CustomUserDetails loadUser(
            String condition,
            Object value
    ) {

        String sql = """
                SELECT
                    u.id,
                    u.employee_id,
                    u.username,
                    u.password_hash,
                    u.is_enabled,
                    u.token_version,
                    e.employment_status
                FROM public.users u
                JOIN public.employees e
                    ON e.id = u.employee_id
                WHERE
                """ + " " + condition;

        var users = jdbcTemplate.query(
                sql,
                (rs, rowNum) -> new AccountData(
                        rs.getLong("id"),
                        rs.getLong("employee_id"),
                        rs.getString("username"),
                        rs.getString("password_hash"),
                        rs.getLong("token_version"),
                        rs.getBoolean("is_enabled")
                                && "ACTIVE".equals(
                                rs.getString("employment_status")
                        )
                ),
                value
        );

        if (users.isEmpty()) {
            throw new UsernameNotFoundException(
                    "User not found"
            );
        }

        AccountData user = users.get(0);

        String roleSql = """
                SELECT r.role_name
                FROM public.roles r
                JOIN public.user_roles ur
                    ON ur.role_id = r.id
                WHERE ur.user_id = ?
                """;

        var authorities = jdbcTemplate.queryForList(
                        roleSql,
                        String.class,
                        user.userId()
                )
                .stream()
                .map(role -> new SimpleGrantedAuthority(
                        "ROLE_" + role
                ))
                .toList();

        return new CustomUserDetails(
                user.userId(),
                user.employeeId(),
                user.username(),
                user.passwordHash(),
                user.enabled(),
                user.tokenVersion(),
                authorities
        );
    }

    private record AccountData(
            Long userId,
            Long employeeId,
            String username,
            String passwordHash,
            long tokenVersion,
            boolean enabled
    ) {
    }
}