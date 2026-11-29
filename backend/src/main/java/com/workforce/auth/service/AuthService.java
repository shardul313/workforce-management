package com.workforce.auth.service;

import com.workforce.auth.dto.LoginRequest;
import com.workforce.auth.dto.LoginResponse;
import com.workforce.security.CustomUserDetails;
import com.workforce.security.JwtService;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final JdbcTemplate jdbcTemplate;

    public AuthService(
            AuthenticationManager authenticationManager,
            JwtService jwtService,
            JdbcTemplate jdbcTemplate
    ) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.jdbcTemplate = jdbcTemplate;
    }

    public LoginResponse login(LoginRequest request) {

        var authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(
                        request.username(),
                        request.password()
                )
        );

        CustomUserDetails user =
                (CustomUserDetails) authentication.getPrincipal();

        String token = jwtService.generateToken(user);

        jdbcTemplate.update(
                """
                UPDATE public.users
                SET last_login_at = NOW()
                WHERE id = ?
                """,
                user.userId()
        );

        return new LoginResponse(
                token,
                "Bearer",
                jwtService.getExpiration(),
                user.userId(),
                user.employeeId(),
                user.getUsername(),
                user.getAuthorities()
                        .stream()
                        .map(authority -> authority.getAuthority())
                        .toList()
        );
    }
}