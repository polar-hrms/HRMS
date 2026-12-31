package com.polar.hrms.auth.service;

import com.polar.hrms.exception.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.util.regex.Pattern;

/**
 * Same password policy used by tenant registration and password reset.
 */
@Component
public class PasswordPolicy {

    private static final int MIN_LENGTH = 12;
    private static final int MAX_LENGTH = 72;
    private static final Pattern COMPLEXITY =
            Pattern.compile("^(?=.*[A-Za-z])(?=.*\\d)(?=.*[^A-Za-z0-9]).{12,}$");

    public void validate(String password) {
        if (password == null
                || password.length() < MIN_LENGTH
                || password.length() > MAX_LENGTH
                || !COMPLEXITY.matcher(password).matches()) {
            throw new BusinessException(
                    HttpStatus.BAD_REQUEST,
                    "WEAK_PASSWORD",
                    "Password must be between 12 and 72 characters and contain at least one letter, one number, and one symbol");
        }
    }
}
