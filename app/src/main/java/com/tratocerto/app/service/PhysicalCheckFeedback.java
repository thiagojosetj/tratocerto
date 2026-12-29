package com.tratocerto.app.service;

/** Resultado de conferência física separando mensagem normal de aviso de inconsistência pendente. */
public record PhysicalCheckFeedback(String message, boolean warning) {}
