package com.example.expense.service;

import com.example.expense.entity.PayoutBatch;
import com.example.expense.entity.PayoutBatchItem;
import org.springframework.stereotype.Component;

import java.math.RoundingMode;
import java.time.format.DateTimeFormatter;
import java.util.Comparator;
import java.util.List;

@Component
public class PayoutBatchCsvExporter {

    public static final String HEADER = "batchReference,reportId,employeeCode,employeeName,department,"
            + "reportTitle,amount,status,reimbursedAt";

    private static final DateTimeFormatter TIMESTAMP_FORMAT = DateTimeFormatter.ISO_INSTANT;

    public String export(PayoutBatch batch) {
        List<PayoutBatchItem> items = batch.getItems().stream()
                .sorted(Comparator.comparing(PayoutBatchItem::getEmployeeCode)
                        .thenComparing(item -> item.getReport().getId()))
                .toList();

        StringBuilder csv = new StringBuilder();
        csv.append(HEADER).append('\n');
        for (PayoutBatchItem item : items) {
            csv.append(field(batch.getReference())).append(',')
                    .append(field(item.getReport().getId().toString())).append(',')
                    .append(field(item.getEmployeeCode())).append(',')
                    .append(field(item.getEmployeeName())).append(',')
                    .append(field(item.getDepartment())).append(',')
                    .append(field(item.getReportTitle())).append(',')
                    .append(field(item.getAmount().setScale(2, RoundingMode.HALF_UP).toPlainString())).append(',')
                    .append(field(item.getReport().getStatus().name())).append(',')
                    .append(item.getReimbursedAt() == null
                            ? ""
                            : field(TIMESTAMP_FORMAT.format(item.getReimbursedAt())))
                    .append('\n');
        }
        return csv.toString();
    }

    private String field(String value) {
        if (value == null) {
            return "";
        }
        String sanitized = neutralizeFormula(value);
        if (needsQuoting(sanitized)) {
            return '"' + sanitized.replace("\"", "\"\"") + '"';
        }
        return sanitized;
    }

    private boolean needsQuoting(String value) {
        return value.indexOf(',') >= 0
                || value.indexOf('"') >= 0
                || value.indexOf('\n') >= 0
                || value.indexOf('\r') >= 0;
    }

    private String neutralizeFormula(String value) {
        if (value.isEmpty()) {
            return value;
        }
        char first = value.charAt(0);
        if (first == '=' || first == '+' || first == '-' || first == '@'
                || first == '\t' || first == '\r') {
            return "'" + value;
        }
        return value;
    }
}
