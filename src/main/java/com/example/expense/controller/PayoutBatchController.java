package com.example.expense.controller;

import com.example.expense.dto.CreatePayoutBatchRequest;
import com.example.expense.dto.PayoutBatchResponse;
import com.example.expense.dto.WorkflowActionRequest;
import com.example.expense.service.PayoutBatchService;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

@RestController
@RequestMapping("/api/payout-batches")
public class PayoutBatchController {

    private final PayoutBatchService payoutBatchService;

    public PayoutBatchController(PayoutBatchService payoutBatchService) {
        this.payoutBatchService = payoutBatchService;
    }

    @PostMapping
    public ResponseEntity<PayoutBatchResponse> create(
            @RequestHeader("Idempotency-Key") String idempotencyKey,
            @Valid @RequestBody CreatePayoutBatchRequest request) {
        PayoutBatchService.CreateResult result = payoutBatchService.create(idempotencyKey, request);
        HttpStatus status = result.replayed() ? HttpStatus.OK : HttpStatus.CREATED;
        return ResponseEntity.status(status).body(result.batch());
    }

    @PostMapping("/{id}/pay")
    public PayoutBatchResponse pay(@PathVariable UUID id,
                                   @Valid @RequestBody WorkflowActionRequest request) {
        return payoutBatchService.pay(id, request);
    }

    @GetMapping("/{id}/export")
    public ResponseEntity<byte[]> export(@PathVariable UUID id) {
        PayoutBatchService.CsvExport export = payoutBatchService.exportCsv(id);
        byte[] body = export.content().getBytes(StandardCharsets.UTF_8);
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"" + export.filename() + "\"")
                .body(body);
    }
}
