package com.ecotrace.calculation;

import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.databind.JsonNode;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@RestController
public class Scope2PreviewController {
    private final Scope2PreviewService previews;

    public Scope2PreviewController(Scope2PreviewService previews) {
        this.previews = previews;
    }

    @Schema(additionalProperties = Schema.AdditionalPropertiesValue.FALSE)
    public record ApprovedElectricity(
            @NotNull LocalDate startDate,
            @NotNull LocalDate endDate,
            @NotNull @DecimalMin(value = "0", inclusive = false) @Digits(integer = 12, fraction = 6) BigDecimal quantity,
            @NotBlank @Pattern(regexp = "kWh|MWh") String unit,
            List<@NotNull @DecimalMin("0") @Digits(integer = 12, fraction = 6) BigDecimal> bandQuantities) {

        @JsonAnySetter
        public void rejectAdditionalField(String key, JsonNode value) {
            throw new IllegalArgumentException("Only approved electricity fields are accepted");
        }
    }

    @Operation(summary = "Preview Scope 2 from approved electricity fields",
            description = "Uses the site's grid region and the billing end date. Creates no records.")
    @PostMapping(path = "/periods/{id}/scope2/preview", consumes = MediaType.APPLICATION_JSON_VALUE)
    @PreAuthorize("hasAnyRole('OWNER','EDITOR')")
    public Scope2PreviewService.Preview preview(@PathVariable UUID id, @Valid @RequestBody ApprovedElectricity request) {
        return previews.preview(id, request);
    }
}
