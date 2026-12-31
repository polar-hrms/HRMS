package com.polar.hrms.exception;

public record ErrorResponse(
    String code,
    String message,
    String correlationId
) {
    public static ErrorResponse of(String code, String message, String correlationId) {
        return new ErrorResponse(code, message, correlationId);
    }
}
