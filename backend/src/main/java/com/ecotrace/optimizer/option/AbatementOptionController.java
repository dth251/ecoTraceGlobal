package com.ecotrace.optimizer.option;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/** D1 – Danh mục giải pháp giảm phát thải dùng chung cho mọi doanh nghiệp (đầu vào cho bộ giải MILP của Hoàng). */
@Tag(name = "Optimizer")
@RestController
public class AbatementOptionController {

    private final AbatementOptionRepository options;

    public AbatementOptionController(AbatementOptionRepository options) {
        this.options = options;
    }

    @Operation(summary = "Danh mục giải pháp giảm phát thải, chi phí và mức giảm trên mỗi đơn vị đầu tư")
    @GetMapping("/optimizer/options")
    @Transactional(readOnly = true)
    public List<AbatementOptionDto> list() {
        return options.findAllByOrderByCodeAsc().stream().map(AbatementOptionDto::from).toList();
    }
}
