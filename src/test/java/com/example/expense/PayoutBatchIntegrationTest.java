package com.example.expense;

import com.example.expense.repository.PayoutBatchItemRepository;
import com.example.expense.repository.PayoutBatchRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class PayoutBatchIntegrationTest {

    private static final AtomicInteger SEQUENCE = new AtomicInteger(5000);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private PayoutBatchRepository payoutBatchRepository;

    @Autowired
    private PayoutBatchItemRepository payoutBatchItemRepository;

    private String createEmployee(String codePrefix, String fullName, String department) throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String body = """
                {
                  "employeeCode": "%s-%d",
                  "fullName": "%s",
                  "email": "payout%d@example.com",
                  "department": "%s"
                }
                """.formatted(codePrefix, n, escapeJson(fullName), n, escapeJson(department));
        MvcResult result = mockMvc.perform(post("/api/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private String createEmployee(String codePrefix) throws Exception {
        int n = SEQUENCE.incrementAndGet();
        return createEmployee(codePrefix, "Payout Employee " + n, "Engineering");
    }

    private String escapeJson(String value) {
        return value == null ? "" : value.replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String createReport(String employeeId, String title) throws Exception {
        String body = """
                {"employeeId": "%s", "title": "%s"}
                """.formatted(employeeId, escapeJson(title));
        MvcResult result = mockMvc.perform(post("/api/expense-reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private void addItem(String reportId, String category, String description, String amount) throws Exception {
        String body = """
                {
                  "category": "%s",
                  "description": "%s",
                  "amount": %s,
                  "expenseDate": "2026-12-15",
                  "receiptReference": "RCPT-1"
                }
                """.formatted(category, escapeJson(description), amount);
        mockMvc.perform(post("/api/expense-reports/{id}/items", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated());
    }

    private String actionBody(String actorId, String comment) {
        if (comment == null) {
            return """
                    {"actorId": "%s"}
                    """.formatted(actorId);
        }
        return """
                {"actorId": "%s", "comment": "%s"}
                """.formatted(actorId, escapeJson(comment));
    }

    private String approvedReport(String ownerId, String approverId, String title,
                                  String category, String amount) throws Exception {
        String reportId = createReport(ownerId, title);
        addItem(reportId, category, "Expense for " + title, amount);
        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(ownerId, null)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approverId, "Approved")))
                .andExpect(status().isOk());
        return reportId;
    }

    private String batchBody(String actorId, String... reportIds) {
        StringBuilder ids = new StringBuilder();
        for (int i = 0; i < reportIds.length; i++) {
            if (i > 0) {
                ids.append(", ");
            }
            ids.append('"').append(reportIds[i]).append('"');
        }
        return """
                {"actorId": "%s", "reportIds": [%s]}
                """.formatted(actorId, ids);
    }

    private JsonNode readTree(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private MvcResult createBatch(String idempotencyKey, String body, int expectedStatus) throws Exception {
        return mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", idempotencyKey)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().is(expectedStatus))
                .andReturn();
    }

    @Test
    void createBatchSnapshotsApprovedReportsAndReplaysIdempotently() throws Exception {
        String owner = createEmployee("PBO");
        String approver = createEmployee("PBA");
        String finance = createEmployee("PBF");
        String reportOne = approvedReport(owner, approver, "Trip one", "MEALS", "45.50");
        String reportTwo = approvedReport(owner, approver, "Trip two", "TRANSPORT", "30.00");
        String extraReport = approvedReport(owner, approver, "Trip three", "SUPPLIES", "20.00");

        String key = "pb-create-" + UUID.randomUUID();
        String body = batchBody(finance, reportOne, reportTwo);

        long batchesBefore = payoutBatchRepository.count();
        long itemsBefore = payoutBatchItemRepository.count();

        MvcResult first = createBatch(key, body, 201);
        JsonNode firstNode = readTree(first);
        assertThat(firstNode.get("id").asText()).isNotBlank();
        assertThat(firstNode.get("status").asText()).isEqualTo("CREATED");
        assertThat(firstNode.get("reference").asText()).startsWith("PB-");
        assertThat(firstNode.get("createdBy").asText()).isEqualTo(finance);
        assertThat(firstNode.get("itemCount").asInt()).isEqualTo(2);
        assertThat(firstNode.get("totalAmount").decimalValue()).isEqualByComparingTo("75.50");
        assertThat(firstNode.get("items").size()).isEqualTo(2);
        assertThat(firstNode.get("paidBy").isNull()).isTrue();
        assertThat(firstNode.get("paidAt").isNull()).isTrue();

        assertThat(payoutBatchRepository.count()).isEqualTo(batchesBefore + 1);
        assertThat(payoutBatchItemRepository.count()).isEqualTo(itemsBefore + 2);

        // Replaying the same key and payload returns the same batch and identical body.
        MvcResult replay = createBatch(key, body, 200);
        assertThat(readTree(replay)).isEqualTo(firstNode);
        assertThat(payoutBatchRepository.count()).isEqualTo(batchesBefore + 1);
        assertThat(payoutBatchItemRepository.count()).isEqualTo(itemsBefore + 2);

        // Same key with a different payload is a conflict.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(finance, extraReport)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));

        // Same key with a different actor is a conflict.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", key)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(approver, reportOne, reportTwo)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        // A report already in a batch cannot be added to another batch.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", "pb-create-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(finance, reportOne)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        assertThat(payoutBatchRepository.count()).isEqualTo(batchesBefore + 1);
        assertThat(payoutBatchItemRepository.count()).isEqualTo(itemsBefore + 2);
    }

    @Test
    void createBatchValidatesHeaderPayloadAndReportState() throws Exception {
        String owner = createEmployee("PBV");
        String approver = createEmployee("PBVA");
        String finance = createEmployee("PBVF");
        String draftReport = createReport(owner, "Draft report");
        addItem(draftReport, "SUPPLIES", "Notebook", "12.00");
        String approved = approvedReport(owner, approver, "Approved report", "MEALS", "15.00");

        // Missing Idempotency-Key header.
        mockMvc.perform(post("/api/payout-batches")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(finance, approved)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"));

        // Blank Idempotency-Key header.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", "   ")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(finance, approved)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));

        // Empty report list.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", "pb-empty-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(finance)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.fieldErrors.reportIds").exists());

        // Unknown report id.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", "pb-unknown-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(finance, UUID.randomUUID().toString())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));

        // Non-approved report.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", "pb-draft-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(finance, draftReport)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422));

        // Unknown actor.
        mockMvc.perform(post("/api/payout-batches")
                        .header("Idempotency-Key", "pb-actor-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(batchBody(UUID.randomUUID().toString(), approved)))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    @Test
    void payBatchMarksReportsReimbursedAndBlocksDuplicateReimbursement() throws Exception {
        String owner = createEmployee("PYP");
        String approver = createEmployee("PYA");
        String finance = createEmployee("PYF");
        String reportOne = approvedReport(owner, approver, "Pay report one", "MEALS", "25.00");
        String reportTwo = approvedReport(owner, approver, "Pay report two", "TRANSPORT", "35.00");

        String key = "pb-pay-" + UUID.randomUUID();
        MvcResult created = createBatch(key, batchBody(finance, reportOne, reportTwo), 201);
        String batchId = readTree(created).get("id").asText();

        // Owner of a report in the batch cannot confirm payment.
        mockMvc.perform(post("/api/payout-batches/{id}/pay", batchId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, "self pay")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // A batched report cannot be reimbursed through the individual endpoint.
        mockMvc.perform(post("/api/expense-reports/{id}/reimburse", reportOne)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(finance, "manual")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));

        MvcResult paid = mockMvc.perform(post("/api/payout-batches/{id}/pay", batchId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(finance, "Batch paid")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paidBy").value(finance))
                .andExpect(jsonPath("$.paidAt").isNotEmpty())
                .andReturn();
        String paidAt = readTree(paid).get("paidAt").asText();

        for (String reportId : new String[]{reportOne, reportTwo}) {
            mockMvc.perform(get("/api/expense-reports/{id}", reportId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("REIMBURSED"))
                    .andExpect(jsonPath("$.reimbursedBy").value(finance))
                    .andExpect(jsonPath("$.reimbursedAt").isNotEmpty());
            mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.length()").value(3))
                    .andExpect(jsonPath("$[0].action").value("SUBMITTED"))
                    .andExpect(jsonPath("$[1].action").value("APPROVED"))
                    .andExpect(jsonPath("$[2].action").value("REIMBURSED"))
                    .andExpect(jsonPath("$[2].actorId").value(finance));
        }

        // Repeating the pay call returns the batch unchanged without new history rows.
        mockMvc.perform(post("/api/payout-batches/{id}/pay", batchId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approver, "repeat")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paidBy").value(finance))
                .andExpect(jsonPath("$.paidAt").value(paidAt));
        mockMvc.perform(get("/api/expense-reports/{id}/history", reportOne))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));

        // After payment the individual reimburse endpoint still rejects the batched report.
        mockMvc.perform(post("/api/expense-reports/{id}/reimburse", reportTwo)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(finance, "again")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409));
    }

    @Test
    void exportCsvEscapesFieldsNeutralizesFormulasAndOrdersRows() throws Exception {
        String approver = createEmployee("CSVA");
        String finance = createEmployee("CSVF");
        String ownerB = createEmployee("CSVB", "Doe, \"Johnny\"", "=SUM(A1:A2)");
        String ownerA = createEmployee("CSVA1", "Alice Plain", "Engineering");

        String reportA = approvedReport(ownerA, approver, "Plain title", "MEALS", "10.00");
        String reportB = approvedReport(ownerB, approver, "+Trip, \"Q1\"", "TRANSPORT", "20.50");

        MvcResult created = createBatch("pb-csv-" + UUID.randomUUID(),
                batchBody(finance, reportB, reportA), 201);
        JsonNode batch = readTree(created);
        String batchId = batch.get("id").asText();
        String reference = batch.get("reference").asText();

        MvcResult export = mockMvc.perform(get("/api/payout-batches/{id}/export", batchId))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith("text/csv"))
                .andExpect(header().string("Content-Disposition",
                        "attachment; filename=\"payout-batch-" + reference + ".csv\""))
                .andReturn();
        assertThat(export.getResponse().getContentType()).contains("text/csv");
        assertThat(export.getResponse().getContentType()).containsIgnoringCase("charset=UTF-8");

        String csv = export.getResponse().getContentAsString();
        String[] lines = csv.split("\n");
        assertThat(lines).hasSize(3);
        assertThat(lines[0]).isEqualTo("batchReference,reportId,employeeCode,employeeName,"
                + "department,reportTitle,amount,status,reimbursedAt");

        // Rows are ordered by employeeCode then reportId.
        JsonNode items = batch.get("items");
        String firstCode = items.get(0).get("employeeCode").asText();
        String secondCode = items.get(1).get("employeeCode").asText();
        assertThat(firstCode.compareTo(secondCode)).isLessThan(0);
        String firstReportId = items.get(0).get("reportId").asText();

        // First row belongs to the employee with the lower employee code.
        assertThat(lines[1]).contains(firstReportId);
        assertThat(lines[1]).contains(",10.00,APPROVED,");

        // Crafted employee with comma, quote, and formula-leading department/title.
        String craftedRow = lines[2];
        assertThat(craftedRow).contains("\"Doe, \"\"Johnny\"\"\"");
        assertThat(craftedRow).contains(",'=SUM(A1:A2),");
        assertThat(craftedRow).contains("\"'+Trip, \"\"Q1\"\"\"");
        assertThat(craftedRow).contains(",20.50,APPROVED,");
        assertThat(craftedRow).contains(reference);

        // Unknown batch id returns the standard error body.
        mockMvc.perform(get("/api/payout-batches/{id}/export", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.error").value("Not Found"));
    }
}
