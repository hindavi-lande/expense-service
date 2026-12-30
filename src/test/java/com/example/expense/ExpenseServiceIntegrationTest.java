package com.example.expense;

import com.example.expense.entity.ExpenseCategory;
import com.example.expense.entity.ExpenseItem;
import com.example.expense.entity.ExpenseReport;
import com.example.expense.repository.ExpenseReportRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.notNullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ExpenseServiceIntegrationTest {

    private static final AtomicInteger SEQUENCE = new AtomicInteger(1000);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ExpenseReportRepository expenseReportRepository;

    @Autowired
    private TransactionTemplate transactionTemplate;

    private String createEmployee(String codePrefix) throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String body = """
                {
                  "employeeCode": "%s-%d",
                  "fullName": "Employee %d",
                  "email": "employee%d@example.com",
                  "department": "Engineering"
                }
                """.formatted(codePrefix, n, n, n);
        MvcResult result = mockMvc.perform(post("/api/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private String createReport(String employeeId, String title) throws Exception {
        String body = """
                {"employeeId": "%s", "title": "%s"}
                """.formatted(employeeId, title);
        MvcResult result = mockMvc.perform(post("/api/expense-reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private String addItem(String reportId, String category, String description, String amount) throws Exception {
        String body = """
                {
                  "category": "%s",
                  "description": "%s",
                  "amount": %s,
                  "expenseDate": "2026-12-15",
                  "receiptReference": "RCPT-1"
                }
                """.formatted(category, description, amount);
        MvcResult result = mockMvc.perform(post("/api/expense-reports/{id}/items", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private JsonNode readTree(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private void addItemsBypassingPolicy(String reportId, ExpenseItem... items) {
        transactionTemplate.executeWithoutResult(status -> {
            ExpenseReport report = expenseReportRepository.findById(UUID.fromString(reportId))
                    .orElseThrow();
            for (ExpenseItem item : items) {
                report.addItem(item);
            }
            expenseReportRepository.saveAndFlush(report);
        });
    }

    private String actionBody(String actorId, String comment) {
        if (comment == null) {
            return """
                    {"actorId": "%s"}
                    """.formatted(actorId);
        }
        return """
                {"actorId": "%s", "comment": "%s"}
                """.formatted(actorId, comment);
    }

    @Test
    void fullLifecycleWithPolicyAndHistory() throws Exception {
        String owner = createEmployee("OWN");
        String approver = createEmployee("APP");
        String finance = createEmployee("FIN");
        String reportId = createReport(owner, "Client visit expenses");

        addItem(reportId, "MEALS", "Team lunch", "45.50");
        addItem(reportId, "TRANSPORT", "Airport taxi", "30.00");

        mockMvc.perform(get("/api/expense-reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.items.length()").value(2))
                .andExpect(jsonPath("$.totalAmount").value(75.50));

        mockMvc.perform(put("/api/expense-reports/{id}", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Client visit - December\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Client visit - December"));

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        // Editing is blocked after submission.
        mockMvc.perform(put("/api/expense-reports/{id}", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\": \"Edited after submit\"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.violations").isEmpty());
        mockMvc.perform(post("/api/expense-reports/{id}/items", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "SUPPLIES",
                                  "description": "Notebook",
                                  "amount": 5.00,
                                  "expenseDate": "2026-12-15"
                                }
                                """))
                .andExpect(status().isConflict());

        // Owner cannot approve their own report.
        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, "self approval")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.violations").isEmpty());

        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approver, "Looks good")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value(approver))
                .andExpect(jsonPath("$.decisionComment").value("Looks good"));

        mockMvc.perform(post("/api/expense-reports/{id}/reimburse", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/expense-reports/{id}/reimburse", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(finance, "Bank transfer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REIMBURSED"))
                .andExpect(jsonPath("$.reimbursedBy").value(finance));

        mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].action").value("SUBMITTED"))
                .andExpect(jsonPath("$[1].action").value("APPROVED"))
                .andExpect(jsonPath("$[2].action").value("REIMBURSED"));
    }

    @Test
    void validationDuplicatesAndNotFound() throws Exception {
        String owner = createEmployee("DUP");
        String employeeBody = mockMvc.perform(get("/api/employees/{id}", owner))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        JsonNode employee = objectMapper.readTree(employeeBody);

        mockMvc.perform(post("/api/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "employeeCode": "%s",
                                  "fullName": "Duplicate Code",
                                  "email": "new-%d@example.com"
                                }
                                """.formatted(employee.get("employeeCode").asText(), SEQUENCE.incrementAndGet())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.violations").isEmpty());

        mockMvc.perform(post("/api/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "employeeCode": "NEW-%d",
                                  "fullName": "Duplicate Email",
                                  "email": "%s"
                                }
                                """.formatted(SEQUENCE.incrementAndGet(), employee.get("email").asText())))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "employeeCode": "bad code",
                                  "fullName": "",
                                  "email": "not-an-email"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.employeeCode").exists())
                .andExpect(jsonPath("$.fieldErrors.fullName").exists())
                .andExpect(jsonPath("$.fieldErrors.email").exists())
                .andExpect(jsonPath("$.violations").isEmpty());

        mockMvc.perform(post("/api/expense-reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employeeId": "%s", "title": "Unknown employee"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.violations").isEmpty());

        String reportId = createReport(owner, "Validation report");
        mockMvc.perform(post("/api/expense-reports/{id}/items", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "MEALS",
                                  "description": "",
                                  "amount": -5,
                                  "expenseDate": "2026-12-15"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.description").exists())
                .andExpect(jsonPath("$.fieldErrors.amount").exists())
                .andExpect(jsonPath("$.violations").isEmpty());

        mockMvc.perform(get("/api/expense-reports/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.violations").isEmpty());
    }

    @Test
    void policyAndBusinessRulesAreEnforced() throws Exception {
        String owner = createEmployee("POL");
        String reportId = createReport(owner, "Policy report");

        // MEALS per-item policy limit is 100.00.
        mockMvc.perform(post("/api/expense-reports/{id}/items", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "MEALS",
                                  "description": "Expensive dinner",
                                  "amount": 120.00,
                                  "expenseDate": "2026-12-15"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("Unprocessable Entity"))
                .andExpect(jsonPath("$.message", containsString("120.00")))
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(jsonPath("$.violations.length()").value(1))
                .andExpect(jsonPath("$.violations[0].code").value("PER_ITEM_LIMIT_EXCEEDED"))
                .andExpect(jsonPath("$.violations[0].message", containsString("MEALS")))
                .andExpect(jsonPath("$.violations[0].itemId").doesNotExist())
                .andExpect(jsonPath("$.violations[0].category").value("MEALS"))
                .andExpect(jsonPath("$.violations[0].field").value("amount"))
                .andExpect(jsonPath("$.violations[0].actualValue").value(120.00))
                .andExpect(jsonPath("$.violations[0].limitValue").value(100.00))
                .andExpect(jsonPath("$.timestamp").exists());

        // Cannot submit an empty report.
        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.violations.length()").value(1))
                .andExpect(jsonPath("$.violations[0].code").value("EMPTY_REPORT"))
                .andExpect(jsonPath("$.violations[0].field").value("items"));
    }

    @Test
    void submitAggregatesAllPolicyViolationsInOneResponse() throws Exception {
        String owner = createEmployee("MULT");
        String reportId = createReport(owner, "Aggregated violations");
        addItemsBypassingPolicy(reportId,
                new ExpenseItem(ExpenseCategory.MEALS, "Expensive dinner", new BigDecimal("120.00"),
                        LocalDate.of(2026, 12, 15), "RCPT-1"),
                new ExpenseItem(ExpenseCategory.TRANSPORT, "Airport transfer", new BigDecimal("350.00"),
                        LocalDate.of(2026, 12, 15), "RCPT-2"));

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.status").value(422))
                .andExpect(jsonPath("$.error").value("Unprocessable Entity"))
                .andExpect(jsonPath("$.message").isNotEmpty())
                .andExpect(jsonPath("$.fieldErrors").isEmpty())
                .andExpect(jsonPath("$.violations.length()").value(2))
                .andExpect(jsonPath("$.violations[*].code",
                        containsInAnyOrder("PER_ITEM_LIMIT_EXCEEDED", "PER_ITEM_LIMIT_EXCEEDED")))
                .andExpect(jsonPath("$.violations[*].category",
                        containsInAnyOrder("MEALS", "TRANSPORT")))
                .andExpect(jsonPath("$.violations[*].itemId", everyItem(notNullValue())))
                .andExpect(jsonPath("$.timestamp").exists());

        mockMvc.perform(get("/api/expense-reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"));
    }

    @Test
    void rejectionRequiresCommentAndAllowsResubmission() throws Exception {
        String owner = createEmployee("REJ");
        String approver = createEmployee("REV");
        String reportId = createReport(owner, "Rejected report");
        String itemId = addItem(reportId, "LODGING", "Hotel", "150.00");

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/expense-reports/{id}/reject", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approver, "   ")))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.violations").isEmpty());

        mockMvc.perform(post("/api/expense-reports/{id}/reject", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approver, "Receipt missing")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decisionComment").value("Receipt missing"));

        // Rejected reports can be corrected and resubmitted.
        mockMvc.perform(put("/api/expense-reports/{id}/items/{itemId}", reportId, itemId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "LODGING",
                                  "description": "Hotel - with receipt",
                                  "amount": 150.00,
                                  "expenseDate": "2026-12-15",
                                  "receiptReference": "RCPT-2"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.description").value("Hotel - with receipt"));

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, "Receipt attached")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.decisionComment").doesNotExist());

        mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3));
    }

    @Test
    void deleteRulesAndListFiltering() throws Exception {
        String owner = createEmployee("DEL");
        String draftId = createReport(owner, "Draft to delete");
        String removedItemId = addItem(draftId, "OTHER", "Temporary item", "10.00");
        mockMvc.perform(delete("/api/expense-reports/{id}/items/{itemId}", draftId, removedItemId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/expense-reports/{id}", draftId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        String submittedId = createReport(owner, "Submitted to keep");
        addItem(submittedId, "SUPPLIES", "Paper", "20.00");
        mockMvc.perform(post("/api/expense-reports/{id}/submit", submittedId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk());

        mockMvc.perform(delete("/api/expense-reports/{id}", draftId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/expense-reports/{id}", draftId))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/expense-reports/{id}", submittedId))
                .andExpect(status().isConflict());

        mockMvc.perform(get("/api/expense-reports")
                        .param("employeeId", owner)
                        .param("status", "SUBMITTED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(submittedId));
    }
}
