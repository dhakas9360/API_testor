package com.pulsewatch.payment;

import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.ErrorResponseException;

/** Its message is shown to the customer. */
class PaymentException extends ErrorResponseException {

    PaymentException(HttpStatus status, String message) {
        this(status, message, null);
    }

    PaymentException(HttpStatus status, String message, Throwable cause) {
        super(status, ProblemDetail.forStatusAndDetail(status, message), cause);
    }
}
