package com.polar.hrms.auth.exception;

import com.polar.hrms.exception.BusinessException;
import org.springframework.http.HttpStatus;

public class InvalidTokenException extends BusinessException {

    public InvalidTokenException() {
        super(HttpStatus.BAD_REQUEST, "INVALID_TOKEN", "Invalid or expired token");
    }
}
