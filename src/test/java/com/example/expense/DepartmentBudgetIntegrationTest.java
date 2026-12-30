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
class DepartmentBudgetIntegrationTest {

    private static final AtomicInteger SEQUENCE = new AtomicInteger(5000);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    private JsonNode readTree(MvcResult result) throws Exception {
        return objectMapper.readTree(result.getResponse().getContentAsString());
    }

    private String createEmployee(String department) throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String departmentField = department == null
                ? ""
                : ", \"department\": \"" + department + "\"";
        String body = """
                {
                  "employeeCode": "BUD-%d",
                  "fullName": "Budget Employee %d",
                  "email": "budget%d@example.com"%s
                }
                """.formatted(n, n, n, departmentField);
        MvcResult result = mockMvc.perform(post("/api/employees")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
    }

    private String createBudget(String department, String start, String end, String amount,
                                String warningThreshold) throws Exception {
        String thresholdField = warningThreshold == null
                ? ""
                : ", \"warningThresholdPercent\": " + warningThreshold;
        String body = """
                {
                  "department": "%s",
                  "periodStart": "%s",
                  "periodEnd": "%s",
                  "budgetAmount": %s%s
                }
                """.formatted(department, start, end, amount, thresholdField);
        MvcResult result = mockMvc.perform(post("/api/department-budgets")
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

    private String addItem(String reportId, String amount, String expenseDate) throws Exception {
        String body = """
                {
                  "category": "SUPPLIES",
                  "description": "Budgeted supply",
                  "amount": %s,
                  "expenseDate": "%s"
                }
                """.formatted(amount, expenseDate);
        MvcResult result = mockMvc.perform(post("/api/expense-reports/{id}/items", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isCreated())
                .andReturn();
        return readTree(result).get("id").asText();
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
    void budgetCrudValidationOverlapAndSoftDelete() throws Exception {
        String department = "Ops-" + SEQUENCE.incrementAndGet();
        String budgetId = createBudget(department, "2026-01-01", "2026-01-31", "1000.00", null);

        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.department").value(department))
                .andExpect(jsonPath("$.warningThresholdPercent").value(80.0))
                .andExpect(jsonPath("$.spentAmount").value(0.0))
                .andExpect(jsonPath("$.remainingAmount").value(1000.0))
                .andExpect(jsonPath("$.utilizationPercent").value(0.0))
                .andExpect(jsonPath("$.utilizationStatus").value("WITHIN_BUDGET"));

        // Same normalized department with an overlapping period is rejected.
        mockMvc.perform(post("/api/department-budgets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "department": "  %s  ",
                                  "periodStart": "2026-01-31",
                                  "periodEnd": "2026-02-28",
                                  "budgetAmount": 500.00
                                }
                                """.formatted(department.toLowerCase())))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.error").value("Conflict"));

        String secondBudgetId = createBudget(department, "2026-02-01", "2026-02-28", "500.00", "90");

        mockMvc.perform(get("/api/department-budgets")
                        .param("department", department.toLowerCase())
                        .param("activeOn", "2026-01-15"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(budgetId));

        mockMvc.perform(put("/api/department-budgets/{id}", budgetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "department": "%s",
                                  "periodStart": "2026-01-01",
                                  "periodEnd": "2026-01-31",
                                  "budgetAmount": 1200.00,
                                  "warningThresholdPercent": 75
                                }
                                """.formatted(department)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.budgetAmount").value(1200.0))
                .andExpect(jsonPath("$.warningThresholdPercent").value(75.0));

        mockMvc.perform(put("/api/department-budgets/{id}", budgetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "department": "%s",
                                  "periodStart": "2026-02-15",
                                  "periodEnd": "2026-03-15",
                                  "budgetAmount": 1200.00
                                }
                                """.formatted(department)))
                .andExpect(status().isConflict());

        mockMvc.perform(post("/api/department-budgets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "department": "%s",
                                  "periodStart": "2026-05-01",
                                  "periodEnd": "2026-04-01",
                                  "budgetAmount": 100.00
                                }
                                """.formatted(department)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(post("/api/department-budgets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "department": "",
                                  "periodStart": "2026-05-01",
                                  "periodEnd": "2026-05-31",
                                  "budgetAmount": 0,
                                  "warningThresholdPercent": 101
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.department").exists())
                .andExpect(jsonPath("$.fieldErrors.budgetAmount").exists())
                .andExpect(jsonPath("$.fieldErrors.warningThresholdPercent").exists());

        mockMvc.perform(get("/api/department-budgets/{id}", UUID.randomUUID()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isNoContent());
        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isNotFound());

        mockMvc.perform(get("/api/department-budgets")
                        .param("activeOn", "2026-01-15"))
                .andExpect(status().isOk());

        // A soft-deleted budget no longer blocks a replacement for the same period.
        String replacementId = createBudget(department, "2026-01-01", "2026-01-31", "800.00", null);
        mockMvc.perform(get("/api/department-budgets/{id}", replacementId))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/department-budgets/{id}", secondBudgetId))
                .andExpect(status().isOk());
    }

    @Test
    void liveSpendWarningHardStopAndUpdateWhenAlreadyExceeded() throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String department = "Eng-" + n;
        String owner = createEmployee(department);
        String approver = createEmployee("Finance-" + n);
        String budgetId = createBudget(department, "2026-02-01", "2026-02-28", "100.00", "80");

        String firstReport = createReport(owner, "First");
        addItem(firstReport, "60.00", "2026-02-10");

        // Drafts do not count as committed spend.
        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(0.0))
                .andExpect(jsonPath("$.utilizationStatus").value("WITHIN_BUDGET"));

        mockMvc.perform(post("/api/expense-reports/{id}/submit", firstReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(60.0))
                .andExpect(jsonPath("$.remainingAmount").value(40.0))
                .andExpect(jsonPath("$.utilizationPercent").value(60.0))
                .andExpect(jsonPath("$.utilizationStatus").value("WITHIN_BUDGET"));

        String secondReport = createReport(owner, "Second");
        addItem(secondReport, "30.00", "2026-02-28");
        mockMvc.perform(post("/api/expense-reports/{id}/submit", secondReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk());

        // 90% spend is a warning only and does not block.
        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(90.0))
                .andExpect(jsonPath("$.remainingAmount").value(10.0))
                .andExpect(jsonPath("$.utilizationPercent").value(90.0))
                .andExpect(jsonPath("$.utilizationStatus").value("WARNING"));

        String thirdReport = createReport(owner, "Third");
        mockMvc.perform(post("/api/expense-reports/{id}/items", thirdReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "SUPPLIES",
                                  "description": "Over budget",
                                  "amount": 15.00,
                                  "expenseDate": "2026-02-01"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity());
        mockMvc.perform(get("/api/expense-reports/{id}", thirdReport))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(0));

        addItem(thirdReport, "10.00", "2026-02-28");
        mockMvc.perform(post("/api/expense-reports/{id}/submit", thirdReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(100.0))
                .andExpect(jsonPath("$.remainingAmount").value(0.0))
                .andExpect(jsonPath("$.utilizationStatus").value("WARNING"));

        // Updating the budget below current spend is allowed and reports EXCEEDED.
        mockMvc.perform(put("/api/department-budgets/{id}", budgetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "department": "%s",
                                  "periodStart": "2026-02-01",
                                  "periodEnd": "2026-02-28",
                                  "budgetAmount": 50.00,
                                  "warningThresholdPercent": 80
                                }
                                """.formatted(department)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(100.0))
                .andExpect(jsonPath("$.remainingAmount").value(-50.0))
                .andExpect(jsonPath("$.utilizationStatus").value("EXCEEDED"));

        String fourthReport = createReport(owner, "Fourth");
        mockMvc.perform(post("/api/expense-reports/{id}/items", fourthReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "SUPPLIES",
                                  "description": "Any spend",
                                  "amount": 1.00,
                                  "expenseDate": "2026-02-15"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity());

        // Approver is not part of the budgeted department and can still act on reports.
        mockMvc.perform(post("/api/expense-reports/{id}/approve", firstReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approver, "Approved")))
                .andExpect(status().isOk());
    }

    @Test
    void rejectionReleasesSpendAndResubmissionIsRevalidated() throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String department = "Rej-" + n;
        String owner = createEmployee(department);
        String approver = createEmployee("Approver-" + n);
        String budgetId = createBudget(department, "2026-03-01", "2026-03-31", "100.00", "80");
        String reportId = createReport(owner, "Rejected budget report");
        String itemId = addItem(reportId, "80.00", "2026-03-15");

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, null)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(80.0))
                .andExpect(jsonPath("$.utilizationStatus").value("WARNING"));

        mockMvc.perform(post("/api/expense-reports/{id}/reject", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(approver, "Missing receipt")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));

        // Rejected report spend is released.
        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(0.0))
                .andExpect(jsonPath("$.remainingAmount").value(100.0))
                .andExpect(jsonPath("$.utilizationStatus").value("WITHIN_BUDGET"));

        // Lower budget so the rejected report can no longer be resubmitted as-is.
        mockMvc.perform(put("/api/department-budgets/{id}", budgetId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "department": "%s",
                                  "periodStart": "2026-03-01",
                                  "periodEnd": "2026-03-31",
                                  "budgetAmount": 50.00,
                                  "warningThresholdPercent": 80
                                }
                                """.formatted(department)))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, "Retry")))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(get("/api/expense-reports/{id}", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("REJECTED"));
        mockMvc.perform(get("/api/expense-reports/{id}/history", reportId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2));

        // Updating the existing item is also checked against the current budget.
        mockMvc.perform(put("/api/expense-reports/{id}/items/{itemId}", reportId, itemId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "SUPPLIES",
                                  "description": "Too large",
                                  "amount": 60.00,
                                  "expenseDate": "2026-03-15"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity());

        mockMvc.perform(put("/api/expense-reports/{id}/items/{itemId}", reportId, itemId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "SUPPLIES",
                                  "description": "Fits",
                                  "amount": 40.00,
                                  "expenseDate": "2026-03-31",
                                  "receiptReference": "R-2"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.amount").value(40.0));

        mockMvc.perform(post("/api/expense-reports/{id}/submit", reportId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(owner, "Retry")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SUBMITTED"));

        mockMvc.perform(get("/api/department-budgets/{id}", budgetId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.spentAmount").value(40.0))
                .andExpect(jsonPath("$.remainingAmount").value(10.0));
    }

    @Test
    void budgetsAreDepartmentAndPeriodScoped() throws Exception {
        int n = SEQUENCE.incrementAndGet();
        String budgetedDepartment = "Scoped-" + n;
        String otherDepartment = "Other-" + n;
        String budgetedEmployee = createEmployee(budgetedDepartment);
        String otherEmployee = createEmployee(otherDepartment);
        String noDepartmentEmployee = createEmployee(null);
        createBudget(budgetedDepartment, "2026-04-01", "2026-04-30", "10.00", "80");

        // Other department is unaffected.
        String otherReport = createReport(otherEmployee, "Other dept");
        addItem(otherReport, "100.00", "2026-04-15");
        mockMvc.perform(post("/api/expense-reports/{id}/submit", otherReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(otherEmployee, null)))
                .andExpect(status().isOk());

        // Employees without a department are unrestricted.
        String noDepartmentReport = createReport(noDepartmentEmployee, "No dept");
        addItem(noDepartmentReport, "100.00", "2026-04-15");
        mockMvc.perform(post("/api/expense-reports/{id}/submit", noDepartmentReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(noDepartmentEmployee, null)))
                .andExpect(status().isOk());

        // Expenses outside the budget period are unrestricted, including boundaries.
        String outsideReport = createReport(budgetedEmployee, "Outside period");
        addItem(outsideReport, "100.00", "2026-05-01");
        addItem(outsideReport, "100.00", "2026-03-31");
        mockMvc.perform(post("/api/expense-reports/{id}/submit", outsideReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(budgetedEmployee, null)))
                .andExpect(status().isOk());

        // Inclusive period boundaries count toward spend.
        String boundaryReport = createReport(budgetedEmployee, "Boundary dates");
        addItem(boundaryReport, "5.00", "2026-04-01");
        addItem(boundaryReport, "5.00", "2026-04-30");
        mockMvc.perform(post("/api/expense-reports/{id}/submit", boundaryReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(actionBody(budgetedEmployee, null)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/department-budgets")
                        .param("department", budgetedDepartment)
                        .param("activeOn", "2026-04-30"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].spentAmount").value(10.0))
                .andExpect(jsonPath("$[0].remainingAmount").value(0.0));

        String overReport = createReport(budgetedEmployee, "Over");
        mockMvc.perform(post("/api/expense-reports/{id}/items", overReport)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "SUPPLIES",
                                  "description": "Over budget",
                                  "amount": 1.00,
                                  "expenseDate": "2026-04-15"
                                }
                                """))
                .andExpect(status().isUnprocessableEntity());
    }
}
