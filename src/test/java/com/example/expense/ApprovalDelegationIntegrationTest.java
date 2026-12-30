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

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ApprovalDelegationIntegrationTest {

    private static final AtomicInteger SEQUENCE = new AtomicInteger(5000);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private String createEmployee() throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String body = """
                {
                  "employeeCode": "DLG-%d",
                  "fullName": "Delegation Employee %d",
                  "email": "delegation%d@example.com",
                  "department": "Finance"
                }
                """.formatted(n, n, n);
        MvcResult result = mockMvc.perform(post("/api/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private String createReportWithItem(String ownerId) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/expense-reports")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employeeId": "%s", "title": "Delegation report"}
                                """.formatted(ownerId)))
                .andExpect(status().isCreated())
                .andReturn();
        String reportId = readTree(result).get("id").asText();
        mockMvc.perform(post("/api/expense-reports/{id}/items", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "MEALS",
                                  "description": "Team dinner",
                                  "amount": 50.00,
                                  "expenseDate": "2026-12-15"
                                }
                                """))
                .andExpect(status().isCreated());
        return reportId;
    }

    private void submitWithApprover(String reportId, String ownerId, String approverId) throws Exception {
        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"actorId": "%s", "approverIds": ["%s"]}
                                """.formatted(ownerId, approverId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));
    }

    private String createDelegation(String delegatorId, String delegateId,
                                    LocalDate from, LocalDate to) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegatorId, delegateId, from, to)))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private String delegationBody(String delegatorId, String delegateId, LocalDate from, LocalDate to) {
        return """
                {
                  "delegatorId": "%s",
                  "delegateId": "%s",
                  "effectiveFrom": "%s",
                  "effectiveTo": "%s"
                }
                """.formatted(delegatorId, delegateId, from, to);
    }

    private JsonNode readTree(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String actionBody(String actorId, String comment) {
        return """
                {"actorId": "%s", "comment": "%s"}
                """.formatted(actorId, comment);
    }

    @Test
    void delegationCrudFilteringValidationAndSoftRevocation() throws Exception {
        String delegator = createEmployee();
        String delegate = createEmployee();
        String other = createEmployee();
        LocalDate today = LocalDate.now();

        // Create
        MvcResult created = mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegator, delegate, today, today.plusDays(10))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.delegatorId").value(delegator))
                .andExpect(jsonPath("$.delegateId").value(delegate))
                .andExpect(jsonPath("$.effectiveFrom").value(today.toString()))
                .andExpect(jsonPath("$.effectiveTo").value(today.plusDays(10).toString()))
                .andExpect(jsonPath("$.deletedAt").doesNotExist())
                .andReturn();
        String firstId = readTree(created).get("id").asText();

        // Adjacent, non-overlapping range is allowed.
        MvcResult adjacent = mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegator, other, today.plusDays(11), today.plusDays(15))))
                .andExpect(status().isCreated())
                .andReturn();
        String secondId = readTree(adjacent).get("id").asText();

        // Overlap rejection
        mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegator, other, today.plusDays(5), today.plusDays(20))))
                .andExpect(status().isUnprocessableEntity());

        // Self-delegation
        mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegate, delegate, today, today.plusDays(2))))
                .andExpect(status().isUnprocessableEntity());

        // Inverted date range
        mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegate, other, today.plusDays(10), today)))
                .andExpect(status().isUnprocessableEntity());

        // Unknown employees
        mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(UUID.randomUUID().toString(), delegate, today, today.plusDays(1))))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegator, UUID.randomUUID().toString(), today, today.plusDays(1))))
                .andExpect(status().isNotFound());

        // Bean validation
        mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.delegatorId").exists())
                .andExpect(jsonPath("$.fieldErrors.delegateId").exists())
                .andExpect(jsonPath("$.fieldErrors.effectiveFrom").exists())
                .andExpect(jsonPath("$.fieldErrors.effectiveTo").exists());

        // Filtering
        mockMvc.perform(get("/api/approval-delegations").param("delegatorId", delegator))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));
        mockMvc.perform(get("/api/approval-delegations")
                        .param("delegatorId", delegator)
                        .param("delegateId", delegate))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstId));
        mockMvc.perform(get("/api/approval-delegations")
                        .param("delegatorId", delegator)
                        .param("effectiveOn", today.plusDays(7).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(firstId));
        mockMvc.perform(get("/api/approval-delegations")
                        .param("delegatorId", delegator)
                        .param("effectiveOn", today.plusDays(12).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(secondId));
        mockMvc.perform(get("/api/approval-delegations")
                        .param("delegatorId", delegator)
                        .param("effectiveOn", today.plusDays(30).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Read by id
        mockMvc.perform(get("/api/approval-delegations/{id}", firstId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(firstId));

        // Soft revoke
        mockMvc.perform(delete("/api/approval-delegations/{id}", firstId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/approval-delegations/{id}", firstId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deletedAt").exists());
        mockMvc.perform(get("/api/approval-delegations")
                        .param("delegatorId", delegator)
                        .param("effectiveOn", today.plusDays(7).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        // Revoked delegation no longer blocks a new overlapping range.
        mockMvc.perform(post("/api/approval-delegations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(delegationBody(delegator, delegate, today, today.plusDays(10))))
                .andExpect(status().isCreated());

        mockMvc.perform(delete("/api/approval-delegations/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
        mockMvc.perform(get("/api/approval-delegations/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());
    }

    @Test
    void activeDelegateCanApproveOnBehalfOfApprover() throws Exception {
        String owner = createEmployee();
        String approver = createEmployee();
        String delegate = createEmployee();
        String reportId = createReportWithItem(owner);
        submitWithApprover(reportId, owner, approver);

        LocalDate today = LocalDate.now();
        createDelegation(approver, delegate, today.minusDays(1), today.plusDays(3));

        mockMvc.perform(post("/api/expense-reports/{id}/approve", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(delegate, "Approved on behalf")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.approvalStages[0].status").value("APPROVED"))
                .andExpect(jsonPath("$.approvalStages[0].actedBy").value(delegate))
                .andExpect(jsonPath("$.approvalStages[0].onBehalfOf").value(approver))
                .andExpect(jsonPath("$.approvalStages[0].comment").value("Approved on behalf"));

        mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].action").value("APPROVED"))
                .andExpect(jsonPath("$[1].actorId").value(delegate))
                .andExpect(jsonPath("$[1].onBehalfOf").value(approver))
                .andExpect(jsonPath("$[1].stageOrder").value(1))
                .andExpect(jsonPath("$[1].toStatus").value("APPROVED"));
    }

    @Test
    void delegateCanRejectOnBehalfOfApprover() throws Exception {
        String owner = createEmployee();
        String approver = createEmployee();
        String delegate = createEmployee();
        String reportId = createReportWithItem(owner);
        submitWithApprover(reportId, owner, approver);

        LocalDate today = LocalDate.now();
        createDelegation(approver, delegate, today, today.plusDays(1));

        mockMvc.perform(post("/api/expense-reports/{id}/reject", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(delegate, "Missing receipt")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"))
                .andExpect(jsonPath("$.approvalStages[0].status").value("REJECTED"))
                .andExpect(jsonPath("$.approvalStages[0].actedBy").value(delegate))
                .andExpect(jsonPath("$.approvalStages[0].onBehalfOf").value(approver));

        mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[1].action").value("REJECTED"))
                .andExpect(jsonPath("$[1].onBehalfOf").value(approver))
                .andExpect(jsonPath("$[1].stageOrder").value(1));
    }

    @Test
    void expiredRevokedAndChainedDelegationsAreRejected() throws Exception {
        String owner = createEmployee();
        String approver = createEmployee();
        String delegate = createEmployee();
        String secondDelegate = createEmployee();
        LocalDate today = LocalDate.now();

        // Expired delegation
        String expiredReport = createReportWithItem(owner);
        submitWithApprover(expiredReport, owner, approver);
        createDelegation(approver, delegate, today.minusDays(10), today.minusDays(1));
        mockMvc.perform(post("/api/expense-reports/{id}/approve", expiredReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(delegate, "Too late")))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/expense-reports/{id}", expiredReport))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"))
                .andExpect(jsonPath("$.approvalStages[0].status").value("PENDING"));

        // Revoked delegation
        String revokedReport = createReportWithItem(owner);
        submitWithApprover(revokedReport, owner, approver);
        String revokedDelegationId = createDelegation(approver, delegate, today, today);
        mockMvc.perform(delete("/api/approval-delegations/{id}", revokedDelegationId))
                .andExpect(status().isNoContent());
        mockMvc.perform(post("/api/expense-reports/{id}/approve", revokedReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(delegate, "Revoked")))
                .andExpect(status().isForbidden());

        // Delegation chains are not followed beyond one hop.
        String chainReport = createReportWithItem(owner);
        submitWithApprover(chainReport, owner, approver);
        createDelegation(approver, delegate, today, today);
        createDelegation(delegate, secondDelegate, today, today);
        mockMvc.perform(post("/api/expense-reports/{id}/approve", chainReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(secondDelegate, "Chained")))
                .andExpect(status().isForbidden());

        // The direct delegate is still allowed on the chain report.
        mockMvc.perform(post("/api/expense-reports/{id}/approve", chainReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(delegate, "Direct delegate")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));
    }
}
