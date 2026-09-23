package com.serp.web.dto;

/** {@code permissionKey}: ekranın izin anahtarı (madde 242 adım 4) - kullanıcının görüntüleme izni yoksa {@code enabled=false}. */
public record MenuItemDto(String route, String label, String module, boolean enabled, String permissionKey) {}
