package com.polar.hrms.org.service;

import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.Employee;
import com.polar.hrms.emp.repository.EmployeeRepository;
import com.polar.hrms.org.dto.OrgDepthDtos.OrgChartNode;
import com.polar.hrms.org.validation.OrgValidation;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class OrgChartService {

    private static final int MAX_CHAIN_DEPTH = 50;

    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final EmployeeRepository employeeRepository;
    private final TeamLeadLookup teamLeadLookup;

    @PersistenceContext
    private EntityManager entityManager;

    public OrgChartService(TenantAwareTransactionCallback transactionCallback,
                           AuditActor auditActor,
                           EmployeeRepository employeeRepository,
                           TeamLeadLookup teamLeadLookup) {
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.employeeRepository = employeeRepository;
        this.teamLeadLookup = teamLeadLookup;
    }

    public List<OrgChartNode> chart(UUID rootEmployeeId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () -> {
            List<Row> rows = rows(tenantId);
            // WF-ORG-003: callers without tenant-wide employee read (for example
            // MANAGER, which holds ORG_CHART_READ) see only their own subtree
            // and the members of the teams they lead.
            Set<UUID> scope = scopedEmployeeIds(tenantId, principal);
            if (scope != null) {
                rows = rows.stream()
                        .filter(row -> scope.contains(row.employeeId()))
                        .toList();
            }
            Map<UUID, MutableNode> nodes = new LinkedHashMap<>();
            for (Row row : rows) {
                nodes.put(row.employeeId(), new MutableNode(row));
            }
            List<MutableNode> roots = new ArrayList<>();
            for (Row row : rows) {
                MutableNode node = nodes.get(row.employeeId());
                UUID managerId = row.reportingManagerId();
                MutableNode manager = managerId == null ? null : nodes.get(managerId);
                if (manager == null) {
                    roots.add(node);
                } else if (!manager.children.contains(node)) {
                    manager.children.add(node);
                }
            }
            if (rootEmployeeId != null) {
                MutableNode root = nodes.get(rootEmployeeId);
                if (root == null) {
                    throw OrgValidation.notFound("Employee in the organization chart");
                }
                return List.of(toNode(root));
            }
            return roots.stream().map(this::toNode).toList();
        });
    }

    /** Null means tenant-wide scope (tenant HR read). */
    private Set<UUID> scopedEmployeeIds(UUID tenantId, AuthenticatedUser principal) {
        if (hasAuthority("EMPLOYEE_READ")) {
            return null;
        }
        Employee self = findSelf(principal).orElse(null);
        Set<UUID> ids = new HashSet<>();
        if (self == null) {
            return ids;
        }
        ids.add(self.getEmployeeId());
        collectReports(self.getEmployeeId(), ids, 0);
        ids.addAll(teamLeadLookup.ledMemberIds(tenantId, self.getEmployeeId()));
        return ids;
    }

    private void collectReports(UUID managerId, Set<UUID> collected, int depth) {
        if (depth >= MAX_CHAIN_DEPTH) {
            return;
        }
        for (Employee report : employeeRepository.findDirectReports(managerId)) {
            if (collected.add(report.getEmployeeId())) {
                collectReports(report.getEmployeeId(), collected, depth + 1);
            }
        }
    }

    private java.util.Optional<Employee> findSelf(AuthenticatedUser principal) {
        if (principal == null) {
            return java.util.Optional.empty();
        }
        java.util.Optional<Employee> linked = employeeRepository
                .findActiveByTenantUserId(principal.userId());
        if (linked.isPresent()) {
            return linked;
        }
        if (principal.email() == null || principal.email().isBlank()) {
            return java.util.Optional.empty();
        }
        return employeeRepository.findActiveByOfficialEmail(principal.email());
    }

    private boolean hasAuthority(String authority) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return false;
        }
        for (GrantedAuthority granted : authentication.getAuthorities()) {
            if (authority.equals(granted.getAuthority())) {
                return true;
            }
        }
        return false;
    }

    private List<Row> rows(UUID tenantId) {
        @SuppressWarnings("unchecked")
        List<Object[]> results = entityManager.createNativeQuery("""
                SELECT employee_id, employee_code, full_name, designation_name,
                       department_name, reporting_manager_id, employment_status,
                       level, child_count
                FROM polar_org.org_org_chart_mv
                WHERE tenant_id = ?1
                ORDER BY level ASC, full_name ASC
                """).setParameter(1, tenantId).getResultList();
        List<Row> rows = new ArrayList<>(results.size());
        for (Object[] result : results) {
            rows.add(new Row(
                    (UUID) result[0],
                    (String) result[1],
                    (String) result[2],
                    (String) result[3],
                    (String) result[4],
                    (UUID) result[5],
                    (String) result[6],
                    ((Number) result[7]).intValue(),
                    ((Number) result[8]).longValue()));
        }
        return rows;
    }

    private OrgChartNode toNode(MutableNode node) {
        return new OrgChartNode(
                node.row.employeeId(),
                node.row.employeeCode(),
                node.row.fullName(),
                node.row.designationName(),
                node.row.departmentName(),
                node.row.reportingManagerId(),
                node.row.employmentStatus(),
                node.row.level(),
                node.row.childCount(),
                node.children.stream().map(this::toNode).toList());
    }

    private record Row(
            UUID employeeId,
            String employeeCode,
            String fullName,
            String designationName,
            String departmentName,
            UUID reportingManagerId,
            String employmentStatus,
            int level,
            long childCount) {
    }

    private static final class MutableNode {
        private final Row row;
        private final List<MutableNode> children = new ArrayList<>();

        private MutableNode(Row row) {
            this.row = row;
        }
    }
}
