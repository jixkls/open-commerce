package org.opencommerce.notification.controller;

import io.swagger.v3.oas.annotations.Hidden;
import org.opencommerce.notification.error.InvalidWebhookSignatureException;
import org.opencommerce.notification.error.MalformedWebhookException;
import org.opencommerce.notification.service.ResendWebhookService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Hidden
@RestController
@RequestMapping("/api/webhooks/resend")
public class ResendWebhookController {

    private final ResendWebhookService resendWebhookService;

    public ResendWebhookController(ResendWebhookService resendWebhookService) {
        this.resendWebhookService = resendWebhookService;
    }

    @PostMapping
    ResponseEntity<Void> receive(
            @RequestHeader(value = "svix-id", required = false) String messageId,
            @RequestHeader(value = "svix-timestamp", required = false) String timestampSeconds,
            @RequestHeader(value = "svix-signature", required = false) String signatureHeader,
            @RequestBody String rawBody) {
        resendWebhookService.receive(messageId, timestampSeconds, signatureHeader, rawBody);
        return ResponseEntity.ok().build();
    }

    @ExceptionHandler(InvalidWebhookSignatureException.class)
    ResponseEntity<ProblemDetail> handleInvalidSignature(InvalidWebhookSignatureException exception) {
        return problem(HttpStatus.UNAUTHORIZED, "Invalid webhook signature");
    }

    @ExceptionHandler(MalformedWebhookException.class)
    ResponseEntity<ProblemDetail> handleMalformedPayload(MalformedWebhookException exception) {
        return problem(HttpStatus.BAD_REQUEST, "Malformed webhook payload");
    }

    private static ResponseEntity<ProblemDetail> problem(HttpStatus status, String title) {
        ProblemDetail problemDetail = ProblemDetail.forStatus(status);
        problemDetail.setTitle(title);
        return ResponseEntity.status(status).body(problemDetail);
    }
}
