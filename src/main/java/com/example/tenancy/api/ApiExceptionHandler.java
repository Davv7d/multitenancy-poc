package com.example.tenancy.api;

import java.sql.SQLException;

import com.example.tenancy.multitenancy.UnknownTenantException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
class ApiExceptionHandler {

    /** SQLSTATE 42501 = insufficient_privilege: konto bazodanowe tenanta nie ma prawa do tej operacji. */
    private static final String PERMISSION_DENIED = "42501";

    @ExceptionHandler(UnknownTenantException.class)
    ProblemDetail unknownTenant(UnknownTenantException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail constraintViolation(DataIntegrityViolationException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMostSpecificCause().getMessage());
    }

    /** Odmowa PostgreSQL ("permission denied for ...") -> 403. Pozostałe błędy bazy -> 500. */
    @ExceptionHandler(DataAccessException.class)
    ProblemDetail databaseError(DataAccessException ex) {
        boolean permissionDenied = ex.getMostSpecificCause() instanceof SQLException sql
                && PERMISSION_DENIED.equals(sql.getSQLState());
        HttpStatus status = permissionDenied ? HttpStatus.FORBIDDEN : HttpStatus.INTERNAL_SERVER_ERROR;
        return ProblemDetail.forStatusAndDetail(status, ex.getMostSpecificCause().getMessage());
    }
}
