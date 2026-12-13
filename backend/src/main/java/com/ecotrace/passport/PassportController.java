package com.ecotrace.passport;

import com.ecotrace.ai.dto.AiDtos.PassportReadinessResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@Tag(name = "Green Passports")
@RestController
public class PassportController {

    private final PassportService service;

    public PassportController(PassportService service) {
        this.service = service;
    }

    public record IssuePassportRequest(@NotNull UUID productId) {
    }

    @GetMapping("/periods/{id}/passports")
    public List<PassportService.PassportView> list(@PathVariable UUID id) {
        return service.listByPeriod(id);
    }

    /** Xét trước điều kiện cấp hộ chiếu cho sản phẩm: quyết định, điểm, điều kiện đạt và chưa đạt kèm lý do. */
    @GetMapping("/periods/{id}/passports/readiness")
    public PassportReadinessResponse readiness(@PathVariable UUID id, @RequestParam UUID productId,
                                               @RequestParam(defaultValue = "vi") String language) {
        return service.readiness(id, productId, language);
    }

    @PostMapping("/periods/{id}/passports")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasRole('OWNER')")
    public PassportService.PassportView issue(@PathVariable UUID id, @Valid @RequestBody IssuePassportRequest req) {
        return service.issue(id, req.productId());
    }

    @PostMapping("/passports/{id}/revoke")
    @PreAuthorize("hasRole('OWNER')")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void revoke(@PathVariable UUID id, @Valid @RequestBody ReasonRequest req) {
        service.revoke(id,req.reason());
    }
    public record ReasonRequest(@jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max=1000) String reason){}
    @PostMapping("/passports/{id}/replace")
    @PreAuthorize("hasRole('OWNER')")
    @ResponseStatus(HttpStatus.CREATED)
    public PassportService.PassportView replace(@PathVariable UUID id,@Valid @RequestBody ReasonRequest req){return service.replace(id,req.reason());}

}

