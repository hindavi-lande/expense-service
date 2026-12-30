package com.example.expense;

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
                .andExpect(status().isConflict());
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
                .andExpect(status().isForbidden());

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
                .andExpect(status().isConflict());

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
                .andExpect(jsonPath("$.fieldErrors.email").exists());

        mockMvc.perform(post("/api/expense-reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employeeId": "%s", "title": "Unknown employee"}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isNotFound());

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
                .andExpect(jsonPath("$.fieldErrors.amount").exists());

        mockMvc.perform(get("/api/expense-reports/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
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
                .andExpect(status().isUnprocessableEntity());

        // Cannot submit an empty report.
        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isUnprocessableEntity());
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
                .andExpect(status().isUnprocessableEntity());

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

    @Test
    void multiStageApprovalAdvancesOneStagePerAction() throws Exception {
        String owner = createEmployee("MSO");
        String firstApprover = createEmployee("MSA");
        String secondApprover = createEmployee("MSB");
        String outsider = createEmployee("MSX");
        String finance = createEmployee("MSF");
        String reportId = createReport(owner, "Two stage report");
        addItem(reportId, "MEALS", "Client lunch", "40.00");

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "actorId": "%s",
                                  "comment": "Submitting",
                                  "approverIds": ["%s", "%s"]
                                }
                                """.formatted(owner, firstApprover, secondApprover)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.approvalStages.length()").value(2))
                .andExpect(jsonPath("$.approvalStages[0].stageOrder").value(1))
                .andExpect(jsonPath("$.approvalStages[0].assignedApproverId").value(firstApprover))
                .andExpect(jsonPath("$.approvalStages[0].status").value("PENDING"))
                .andExpect(jsonPath("$.approvalStages[1].stageOrder").value(2))
                .andExpect(jsonPath("$.approvalStages[1].assignedApproverId").value(secondApprover))
                .andExpect(jsonPath("$.approvalStages[1].status").value("PENDING"));

        // Outsider, owner, and a later-stage approver cannot act on the current stage.
        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(outsider, "Not my stage")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, "Self approval")))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(secondApprover, "Out of order")))
                .andExpect(status().isForbidden());

        // Reimbursement is only allowed after final approval.
        mockMvc.perform(post("/api/expense-reports/{id}/reimburse", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(finance, "Too early")))
                .andExpect(status().isConflict());

        // First stage approval keeps the report SUBMITTED.
        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(firstApprover, "Stage 1 ok")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.decidedBy").doesNotExist())
                .andExpect(jsonPath("$.decidedAt").doesNotExist())
                .andExpect(jsonPath("$.approvalStages[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.approvalStages[0].actedBy").value(firstApprover))
                .andExpect(jsonPath("$.approvalStages[0].actedAt").exists())
                .andExpect(jsonPath("$.approvalStages[0].comment").value("Stage 1 ok"))
                .andExpect(jsonPath("$.approvalStages[1].status").value("PENDING"));

        // Second stage approval completes the chain.
        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(secondApprover, "Final ok")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value(secondApprover))
                .andExpect(jsonPath("$.decidedAt").exists())
                .andExpect(jsonPath("$.decisionComment").value("Final ok"))
                .andExpect(jsonPath("$.approvalStages[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.approvalStages[1].status").value("APPROVED"))
                .andExpect(jsonPath("$.approvalStages[1].actedBy").value(secondApprover));

        mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0].action").value("SUBMITTED"))
                .andExpect(jsonPath("$[0].stageOrder").doesNotExist())
                .andExpect(jsonPath("$[1].action").value("APPROVED"))
                .andExpect(jsonPath("$[1].stageOrder").value(1))
                .andExpect(jsonPath("$[1].fromStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[1].toStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[1].actorId").value(firstApprover))
                .andExpect(jsonPath("$[1].onBehalfOf").doesNotExist())
                .andExpect(jsonPath("$[2].action").value("APPROVED"))
                .andExpect(jsonPath("$[2].stageOrder").value(2))
                .andExpect(jsonPath("$[2].toStatus").value("APPROVED"))
                .andExpect(jsonPath("$[2].actorId").value(secondApprover));

        mockMvc.perform(post("/api/expense-reports/{id}/reimburse", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(finance, "Bank transfer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REIMBURSED"));
    }

    @Test
    void submitRejectsOwnerDuplicateAndUnknownApprovers() throws Exception {
        String owner = createEmployee("SVO");
        String approver = createEmployee("SVA");
        String reportId = createReport(owner, "Invalid approver report");
        addItem(reportId, "MEALS", "Coffee", "10.00");

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actorId": "%s", "approverIds": ["%s"]}
                                """.formatted(owner, owner)))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actorId": "%s", "approverIds": ["%s", "%s"]}
                                """.formatted(owner, approver, approver)))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actorId": "%s", "approverIds": ["%s", "%s"]}
                                """.formatted(owner, approver, UUID.randomUUID())))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/expense-reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.approvalStages.length()").value(0));
    }

    @Test
    void rejectionAtIntermediateStageAndResubmissionResetsChain() throws Exception {
        String owner = createEmployee("RSO");
        String firstApprover = createEmployee("RSA");
        String secondApprover = createEmployee("RSB");
        String reportId = createReport(owner, "Intermediate rejection report");
        String itemId = addItem(reportId, "LODGING", "Hotel", "150.00");

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actorId": "%s", "approverIds": ["%s", "%s"]}
                                """.formatted(owner, firstApprover, secondApprover)))
                .andExpect(status().isOk());

        // Later-stage approver cannot reject the current stage.
        mockMvc.perform(post("/api/expense-reports/{id}/reject", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(secondApprover, "Not my stage")))
                .andExpect(status().isForbidden());

        // Comment is still required.
        mockMvc.perform(post("/api/expense-reports/{id}/reject", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(firstApprover, "   ")))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(post("/api/expense-reports/{id}/reject", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(firstApprover, "Receipt missing")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.decidedBy").value(firstApprover))
                .andExpect(jsonPath("$.decisionComment").value("Receipt missing"))
                .andExpect(jsonPath("$.approvalStages[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.approvalStages[0].actedBy").value(firstApprover))
                .andExpect(jsonPath("$.approvalStages[0].comment").value("Receipt missing"))
                .andExpect(jsonPath("$.approvalStages[1].status").value("PENDING"));

        mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[1].action").value("REJECTED"))
                .andExpect(jsonPath("$[1].stageOrder").value(1))
                .andExpect(jsonPath("$[1].fromStatus").value("SUBMITTED"))
                .andExpect(jsonPath("$[1].toStatus").value("REJECTED"));

        // Fix the item and resubmit with a new chain.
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
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actorId": "%s", "comment": "Fixed", "approverIds": ["%s"]}
                                """.formatted(owner, secondApprover)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.decidedBy").doesNotExist())
                .andExpect(jsonPath("$.decidedAt").doesNotExist())
                .andExpect(jsonPath("$.decisionComment").doesNotExist())
                .andExpect(jsonPath("$.approvalStages.length()").value(1))
                .andExpect(jsonPath("$.approvalStages[0].stageOrder").value(1))
                .andExpect(jsonPath("$.approvalStages[0].assignedApproverId").value(secondApprover))
                .andExpect(jsonPath("$.approvalStages[0].status").value("PENDING"));

        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(secondApprover, "Looks good now")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value(secondApprover));
    }

    @Test
    void submitWithoutApproverIdsKeepsLegacyUnassignedStage() throws Exception {
        String owner = createEmployee("LGO");
        String approver = createEmployee("LGA");
        String reportId = createReport(owner, "Legacy single stage report");
        addItem(reportId, "SUPPLIES", "Paper", "20.00");

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.approvalStages.length()").value(1))
                .andExpect(jsonPath("$.approvalStages[0].stageOrder").value(1))
                .andExpect(jsonPath("$.approvalStages[0].assignedApproverId").doesNotExist())
                .andExpect(jsonPath("$.approvalStages[0].status").value("PENDING"));

        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approver, "Approved")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.decidedBy").value(approver))
                .andExpect(jsonPath("$.approvalStages[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.approvalStages[0].actedBy").value(approver))
                .andExpect(jsonPath("$.approvalStages[0].onBehalfOf").doesNotExist());
    }
}
