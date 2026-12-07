package com.winwin.auth.security;

import java.io.IOException;
import java.util.List;
import java.util.UUID;

import com.winwin.auth.error.HttpErrors;
import com.winwin.auth.user.UserRepository;

import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import com.fasterxml.jackson.databind.ObjectMapper;

import io.jsonwebtoken.JwtException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

public class JwtAuthFilter extends OncePerRequestFilter {

    static final String INVALID_TOKEN = "invalid or expired token";

    private static final String PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final UserRepository users;
    private final ObjectMapper objectMapper;

    public JwtAuthFilter(JwtService jwtService, UserRepository users, ObjectMapper objectMapper) {
        this.jwtService = jwtService;
        this.users = users;
        this.objectMapper = objectMapper;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        String header = request.getHeader("Authorization");
        if (header == null || header.isBlank()) {
            chain.doFilter(request, response);
            return;
        }
        if (!header.startsWith(PREFIX) || header.substring(PREFIX.length()).isBlank()) {
            HttpErrors.write(objectMapper, response, HttpStatus.UNAUTHORIZED, INVALID_TOKEN);
            return;
        }

        try {
            UUID userId = jwtService.parseUserId(header.substring(PREFIX.length()).trim());
            if (users.findById(userId).isEmpty()) {
                HttpErrors.write(objectMapper, response, HttpStatus.UNAUTHORIZED, INVALID_TOKEN);
                return;
            }
            UsernamePasswordAuthenticationToken authentication =
                    new UsernamePasswordAuthenticationToken(userId, null, List.of());
            SecurityContext context = SecurityContextHolder.createEmptyContext();
            context.setAuthentication(authentication);
            SecurityContextHolder.setContext(context);
            chain.doFilter(request, response);
        } catch (JwtException exception) {
            SecurityContextHolder.clearContext();
            HttpErrors.write(objectMapper, response, HttpStatus.UNAUTHORIZED, INVALID_TOKEN);
        }
    }
}
