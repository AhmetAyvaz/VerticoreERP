package com.serp.web.dto;

public record LoginResponse(String token, Long userId, Long companyId, String username, String role) {}
