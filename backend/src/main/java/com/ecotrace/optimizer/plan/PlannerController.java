package com.ecotrace.optimizer.plan;

import com.ecotrace.common.exception.ApiException;
import com.ecotrace.common.exception.ErrorResponse.FieldError;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.ExplainedPlan;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanRequest;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.StreamReadFeature;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonMappingException;
import com.fasterxml.jackson.databind.MapperFeature;
import com.fasterxml.jackson.databind.ObjectReader;
import com.fasterxml.jackson.databind.json.JsonMapper;
import jakarta.validation.Validator;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@RestController
public class PlannerController {
    private static final ObjectReader REQUEST_READER = JsonMapper.builder()
            .disable(MapperFeature.ALLOW_COERCION_OF_SCALARS)
            .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
            .enable(DeserializationFeature.FAIL_ON_NUMBERS_FOR_ENUMS,
                    DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES,
                    DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build().readerFor(PlanRequest.class);

    private final PlannerService service;
    private final PlanExplanationService explanations;
    private final Validator validator;

    public PlannerController(PlannerService service, PlanExplanationService explanations, Validator validator) {
        this.service = service;
        this.explanations = explanations;
        this.validator = validator;
    }

    @PostMapping(value = "/periods/{periodId}/optimizer/plan", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('OWNER','EDITOR')")
    public ResponseEntity<PlanResponse> plan(@PathVariable UUID periodId, @RequestBody(required = false) byte[] body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(service.plan(periodId, parse(body)));
    }

    @PostMapping(value = "/periods/{periodId}/optimizer/plan/explanation", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('OWNER','EDITOR')")
    public ResponseEntity<ExplainedPlan> explain(@PathVariable UUID periodId, @RequestBody(required = false) byte[] body) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(explanations.explain(periodId, parse(body)));
    }

    PlanRequest parse(byte[] body) {
        if (body == null || body.length == 0) {
            throw validationError(List.of(new FieldError("body", "A JSON object is required")));
        }
        PlanRequest request;
        try {
            request = REQUEST_READER.readValue(body);
        } catch (JsonProcessingException error) {
            String field = "body";
            if (error instanceof JsonMappingException mapping && !mapping.getPath().isEmpty()) {
                String name = mapping.getPath().getFirst().getFieldName();
                if (name != null && name.length() <= 64) field = name;
            }
            throw validationError(List.of(new FieldError(field, "Unexpected field or invalid JSON value")));
        } catch (IOException error) {
            throw validationError(List.of(new FieldError("body", "Malformed request body")));
        }
        if (request == null) {
            throw validationError(List.of(new FieldError("body", "A JSON object is required")));
        }
        List<FieldError> errors = new ArrayList<>();
        validator.validate(request).forEach(violation -> errors.add(
                new FieldError(violation.getPropertyPath().toString(), violation.getMessage())));
        if (request.mode() == Mode.MAX_REDUCTION) {
            if (request.budgetVnd() == null) {
                errors.add(new FieldError("budgetVnd", "Budget is required for MAX_REDUCTION"));
            }
            if (request.targetReductionPct() != null) {
                errors.add(new FieldError("targetReductionPct", "Submit a target with MIN_COST"));
            }
        }
        if (request.motorCount() != null && request.motorKwEach() != null
                && (request.motorCount() == 0) != (request.motorKwEach().signum() == 0)) {
            errors.add(new FieldError("motorKwEach", "Motor count and power must both be positive or both be zero"));
        }
        if (!errors.isEmpty()) {
            errors.sort(Comparator.comparing(FieldError::field).thenComparing(FieldError::message));
            throw validationError(errors);
        }
        return request;
    }

    private static ApiException validationError(List<FieldError> errors) {
        return new ApiException(HttpStatus.BAD_REQUEST, "VALIDATION_ERROR", "Invalid plan request", errors);
    }
}
