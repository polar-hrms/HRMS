package com.polar.hrms.org.service;

import com.polar.hrms.audit.service.AuditService;
import com.polar.hrms.common.audit.AuditActor;
import com.polar.hrms.emp.entity.EmployeeCustomValue;
import com.polar.hrms.emp.repository.EmployeeCustomValueRepository;
import com.polar.hrms.exception.BusinessException;
import com.polar.hrms.org.dto.CustomFieldDtos.CustomFieldRequest;
import com.polar.hrms.org.dto.CustomFieldDtos.CustomFieldResponse;
import com.polar.hrms.org.entity.CustomFieldDefinition;
import com.polar.hrms.org.repository.CustomFieldDefinitionRepository;
import com.polar.hrms.security.AuthenticatedUser;
import com.polar.hrms.tenant.TenantAwareTransactionCallback;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * GAP-M3-03: tenant custom field definitions and per-employee values.
 */
@Service
public class CustomFieldService {

    private static final Set<String> FIELD_TYPES =
            Set.of("TEXT", "NUMBER", "DATE", "SELECT", "BOOLEAN");
    private static final int MAX_TEXT_LENGTH = 2000;

    private final CustomFieldDefinitionRepository definitionRepository;
    private final EmployeeCustomValueRepository valueRepository;
    private final TenantAwareTransactionCallback transactionCallback;
    private final AuditActor auditActor;
    private final AuditService auditService;

    public CustomFieldService(
            CustomFieldDefinitionRepository definitionRepository,
            EmployeeCustomValueRepository valueRepository,
            TenantAwareTransactionCallback transactionCallback,
            AuditActor auditActor,
            AuditService auditService) {
        this.definitionRepository = definitionRepository;
        this.valueRepository = valueRepository;
        this.transactionCallback = transactionCallback;
        this.auditActor = auditActor;
        this.auditService = auditService;
    }

    public List<CustomFieldResponse> list(AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        return transactionCallback.executeInTenant(tenantId, () ->
                definitionRepository.findAllVisible().stream()
                        .map(this::toResponse)
                        .toList());
    }

    public CustomFieldResponse create(CustomFieldRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String fieldKey = normalizeKey(request.fieldKey());
        String fieldType = normalizeType(request.fieldType());
        List<String> options = validateOptions(fieldType, request.options());
        return transactionCallback.executeInTenant(tenantId, () -> {
            if (definitionRepository.existsFieldKey(fieldKey)) {
                throw new BusinessException(HttpStatus.CONFLICT,
                        "DUPLICATE_CUSTOM_FIELD",
                        "A custom field with this key already exists");
            }
            CustomFieldDefinition definition = new CustomFieldDefinition(
                    tenantId,
                    fieldKey,
                    normalizeLabel(request.label()),
                    fieldType,
                    storeOptions(options),
                    normalizeOptional(request.sectionName()),
                    Boolean.TRUE.equals(request.required()),
                    request.sortOrder() == null ? 0 : request.sortOrder(),
                    actorId);
            if (request.active() != null && !request.active()) {
                definition.changeActive(false, actorId);
            }
            definitionRepository.saveAndFlush(definition);
            auditService.record("CUSTOM_FIELD_CREATED", "CUSTOM_FIELD",
                    definition.getCustomFieldId(), Map.of("fieldKey", fieldKey));
            return toResponse(definition);
        });
    }

    public CustomFieldResponse update(
            UUID customFieldId, CustomFieldRequest request, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        String fieldType = normalizeType(request.fieldType());
        List<String> options = validateOptions(fieldType, request.options());
        return transactionCallback.executeInTenant(tenantId, () -> {
            CustomFieldDefinition definition = definitionRepository.findActiveById(customFieldId)
                    .orElseThrow(() -> notFound());
            String label = normalizeLabel(request.label());
            boolean active = request.active() == null
                    ? definition.isActive() : request.active();
            definition.update(
                    label,
                    fieldType,
                    storeOptions(options),
                    normalizeOptional(request.sectionName()),
                    request.required() == null ? definition.isRequired() : request.required(),
                    request.sortOrder() == null ? definition.getSortOrder() : request.sortOrder(),
                    active,
                    actorId);
            definitionRepository.saveAndFlush(definition);
            auditService.record("CUSTOM_FIELD_UPDATED", "CUSTOM_FIELD",
                    definition.getCustomFieldId(), Map.of("fieldKey", definition.getFieldKey()));
            return toResponse(definition);
        });
    }

    public void deactivate(UUID customFieldId, AuthenticatedUser principal) {
        UUID tenantId = auditActor.requireTenantId(principal);
        UUID actorId = auditActor.requireActorId();
        transactionCallback.executeInTenant(tenantId, () -> {
            CustomFieldDefinition definition = definitionRepository.findActiveById(customFieldId)
                    .orElseThrow(() -> notFound());
            definition.changeActive(false, actorId);
            definitionRepository.saveAndFlush(definition);
            auditService.record("CUSTOM_FIELD_DEACTIVATED", "CUSTOM_FIELD",
                    definition.getCustomFieldId(), Map.of("fieldKey", definition.getFieldKey()));
            return null;
        });
    }

    public Map<String, String> valuesForEmployee(UUID employeeId) {
        Map<UUID, CustomFieldDefinition> definitions = definitionRepository.findAllVisible().stream()
                .collect(Collectors.toMap(CustomFieldDefinition::getCustomFieldId, Function.identity()));
        Map<String, String> values = new LinkedHashMap<>();
        for (EmployeeCustomValue value : valueRepository.findForEmployee(employeeId)) {
            CustomFieldDefinition definition = definitions.get(value.getCustomFieldId());
            if (definition != null && value.getValue() != null) {
                values.put(definition.getFieldKey(), value.getValue());
            }
        }
        return values;
    }

    public Map<UUID, Map<String, String>> valuesForEmployees(Collection<UUID> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, CustomFieldDefinition> definitions = definitionRepository.findAllVisible().stream()
                .collect(Collectors.toMap(CustomFieldDefinition::getCustomFieldId, Function.identity()));
        Map<UUID, Map<String, String>> result = new LinkedHashMap<>();
        for (EmployeeCustomValue value : valueRepository.findForEmployees(employeeIds)) {
            CustomFieldDefinition definition = definitions.get(value.getCustomFieldId());
            if (definition != null && value.getValue() != null) {
                result.computeIfAbsent(value.getEmployeeId(), ignored -> new LinkedHashMap<>())
                        .put(definition.getFieldKey(), value.getValue());
            }
        }
        return result;
    }

    public List<CustomFieldDefinition> activeDefinitions() {
        return definitionRepository.findAllVisible().stream()
                .filter(CustomFieldDefinition::isActive)
                .toList();
    }

    /**
     * Validates the supplied values against the active definitions and stores
     * them. A null value clears an optional field. Inactive definitions keep
     * their previously stored values.
     */
    public void saveValues(
            UUID tenantId,
            UUID employeeId,
            Map<String, String> suppliedValues,
            UUID actorId) {
        Map<String, String> values = suppliedValues == null ? Map.of() : suppliedValues;
        List<CustomFieldDefinition> definitions = definitionRepository.findAllVisible();
        List<CustomFieldDefinition> active = definitions.stream()
                .filter(CustomFieldDefinition::isActive)
                .toList();
        Map<String, CustomFieldDefinition> activeByKey = active.stream()
                .collect(Collectors.toMap(CustomFieldDefinition::getFieldKey, Function.identity()));
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String key = entry.getKey() == null ? null : entry.getKey().trim();
            if (key != null && !activeByKey.containsKey(key)
                    && entry.getValue() != null && !entry.getValue().isBlank()) {
                throw new BusinessException(HttpStatus.BAD_REQUEST,
                        "CUSTOM_FIELD_UNKNOWN",
                        "Unknown custom field: " + key);
            }
        }
        for (CustomFieldDefinition definition : active) {
            String raw = values.get(definition.getFieldKey());
            String normalized = raw == null ? null : raw.trim();
            EmployeeCustomValue existing = valueRepository
                    .findForEmployeeAndField(employeeId, definition.getCustomFieldId())
                    .orElse(null);
            if (normalized == null || normalized.isEmpty()) {
                if (definition.isRequired()) {
                    throw new BusinessException(HttpStatus.BAD_REQUEST,
                            "CUSTOM_FIELD_REQUIRED",
                            "Custom field '" + definition.getLabel() + "' is required");
                }
                if (existing != null) {
                    existing.softDelete(actorId);
                    valueRepository.saveAndFlush(existing);
                }
                continue;
            }
            String stored = validateValue(definition, normalized);
            if (existing == null) {
                valueRepository.saveAndFlush(new EmployeeCustomValue(
                        tenantId, employeeId, definition.getCustomFieldId(), stored, actorId));
            } else {
                existing.updateValue(stored, actorId);
                valueRepository.saveAndFlush(existing);
            }
        }
    }

    private String validateValue(CustomFieldDefinition definition, String value) {
        String type = definition.getFieldType();
        switch (type) {
            case "TEXT" -> {
                if (value.length() > MAX_TEXT_LENGTH) {
                    throw invalid(definition, "supports up to " + MAX_TEXT_LENGTH + " characters");
                }
            }
            case "NUMBER" -> {
                try {
                    new BigDecimal(value);
                } catch (NumberFormatException exception) {
                    throw invalid(definition, "must be a number");
                }
            }
            case "DATE" -> {
                try {
                    LocalDate.parse(value);
                } catch (DateTimeParseException exception) {
                    throw invalid(definition, "must be an ISO date (yyyy-MM-dd)");
                }
            }
            case "SELECT" -> {
                List<String> options = parseOptions(definition.getOptions());
                if (!options.contains(value)) {
                    throw invalid(definition, "must be one of: " + String.join(", ", options));
                }
            }
            case "BOOLEAN" -> {
                if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
                    throw invalid(definition, "must be true or false");
                }
                return value.toLowerCase(Locale.ROOT);
            }
            default -> throw invalid(definition, "has an unsupported type");
        }
        return value;
    }

    private BusinessException invalid(CustomFieldDefinition definition, String reason) {
        return new BusinessException(HttpStatus.BAD_REQUEST,
                "CUSTOM_FIELD_INVALID",
                "Custom field '" + definition.getLabel() + "' " + reason);
    }

    private CustomFieldResponse toResponse(CustomFieldDefinition definition) {
        return new CustomFieldResponse(
                definition.getCustomFieldId(),
                definition.getFieldKey(),
                definition.getLabel(),
                definition.getFieldType(),
                parseOptions(definition.getOptions()),
                definition.getSectionName(),
                definition.isRequired(),
                definition.getSortOrder(),
                definition.isActive(),
                definition.getCreatedAt(),
                definition.getUpdatedAt());
    }

    private String normalizeKey(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Field key is required");
        }
        String key = value.trim().toUpperCase(Locale.ROOT);
        if (!key.matches("[A-Z][A-Z0-9_]{0,59}")) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Field key must start with a letter and use letters, numbers and underscores");
        }
        return key;
    }

    private String normalizeLabel(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Label is required");
        }
        return value.trim();
    }

    private String normalizeType(String value) {
        if (value == null || value.isBlank()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Field type is required");
        }
        String type = value.trim().toUpperCase(Locale.ROOT);
        if (!FIELD_TYPES.contains(type)) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Field type must be one of TEXT, NUMBER, DATE, SELECT or BOOLEAN");
        }
        return type;
    }

    private List<String> validateOptions(String fieldType, List<String> options) {
        List<String> normalized = options == null ? List.of() : options.stream()
                .filter(option -> option != null && !option.isBlank())
                .map(String::trim)
                .distinct()
                .toList();
        if ("SELECT".equals(fieldType) && normalized.isEmpty()) {
            throw new BusinessException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR",
                    "Select fields require at least one option");
        }
        if (!"SELECT".equals(fieldType)) {
            return List.of();
        }
        return normalized;
    }

    private String storeOptions(List<String> options) {
        return options == null || options.isEmpty() ? null : String.join("\n", options);
    }

    private List<String> parseOptions(String stored) {
        if (stored == null || stored.isBlank()) {
            return List.of();
        }
        List<String> options = new ArrayList<>();
        for (String line : stored.split("\n")) {
            if (!line.isBlank()) {
                options.add(line.trim());
            }
        }
        return options;
    }

    private String normalizeOptional(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private BusinessException notFound() {
        return new BusinessException(HttpStatus.NOT_FOUND, "NOT_FOUND",
                "Custom field was not found");
    }
}
