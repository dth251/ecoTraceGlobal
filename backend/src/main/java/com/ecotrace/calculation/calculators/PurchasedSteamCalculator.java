package com.ecotrace.calculation.calculators;

import com.ecotrace.activity.domain.ActivityCategory;
import com.ecotrace.activity.domain.ActivityData;
import com.ecotrace.calculation.EmissionCalculator;
import com.ecotrace.common.util.UnitConverter;
import com.ecotrace.emissionfactor.EmissionFactorResolver;
import org.springframework.stereotype.Component;

import java.math.RoundingMode;

@Component
public class PurchasedSteamCalculator implements EmissionCalculator {
    private final UnitConverter units;

    public PurchasedSteamCalculator(UnitConverter units) {
        this.units = units;
    }

    @Override
    public boolean supports(ActivityCategory category) {
        return category == ActivityCategory.PURCHASED_STEAM;
    }

    @Override
    public EmissionResult calculate(ActivityData activity, String region, EmissionFactorResolver factors) {
        var factor = factors.resolve(activity.getCategory(), activity.getSubCategory(), region, activity.getActivityDate());
        var mass = units.convert(activity.getQuantity(), activity.getUnit(), factor.getUnitDenominator());
        return new EmissionResult(factor.getId(), (short) 2, null,
                mass.multiply(factor.getValue()).setScale(6, RoundingMode.HALF_UP), "ACTIVITY_BASED");
    }
}
