package com.ecotrace.optimizer;

import com.ecotrace.optimizer.option.AbatementOption;
import com.ecotrace.optimizer.option.AbatementOptionController;
import com.ecotrace.optimizer.option.AbatementOptionDto;
import com.ecotrace.support.PostgresIntegrationTestSupport;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** D1: danh mục giải pháp được seed, có chỉ số hoàn vốn và chi phí trên mỗi tấn CO2e tính sẵn. */
class AbatementOptionIT extends PostgresIntegrationTestSupport {

    @Autowired
    private AbatementOptionController controller;

    @Test
    void seedsFourOptionsFlaggedAsAssumptions() {
        List<AbatementOptionDto> options = controller.list();
        assertThat(options).extracting(AbatementOptionDto::code)
                .containsExactly("BIOMASS_BOILER", "LED_LIGHTING", "SOLAR_ROOFTOP", "VFD_MOTOR");
        assertThat(options).allSatisfy(o -> {
            assertThat(o.assumption()).isTrue();
            assertThat(o.source()).contains("GIẢ ĐỊNH");
            assertThat(o.simplePaybackYears()).isPositive();
        });
    }

    @Test
    void solarHasRoofConstraintAndDerivedMetrics() {
        AbatementOptionDto solar = controller.list().stream().filter(o -> o.code().equals("SOLAR_ROOFTOP")).findFirst().orElseThrow();
        assertThat(solar.constraintType()).isEqualTo(AbatementOption.ConstraintType.ROOF_AREA_M2);
        assertThat(solar.constraintPerUnit()).isEqualByComparingTo("6");
        // 12.000.000 ÷ 2.600.000 ≈ 4,62 năm
        assertThat(solar.simplePaybackYears()).isEqualByComparingTo("4.62");
        // (12.000.000 ÷ 25 − 2.600.000) ÷ 0,857 t ≈ −2.473.746 đ/t: có lãi
        assertThat(solar.costPerTonneCo2eVnd()).isEqualByComparingTo("-2473746");
    }
}
