package com.serp.service;

/** bkz. PROGRESS Faz T / T6c - çek/senet KARŞILIKSIZ çıktı; vitrin siparişine bağlıysa {@link StoreChequeService} ilgili siparişi (sevk edilmediyse) iptal eder. */
public record CheckBouncedEvent(Long companyId, Long checkNoteId) {}
