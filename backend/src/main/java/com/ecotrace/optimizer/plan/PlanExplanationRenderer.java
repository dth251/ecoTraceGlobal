package com.ecotrace.optimizer.plan;

import com.ecotrace.optimizer.plan.PlanExplanationDtos.ChoiceResponse;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Focus;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.Layout;
import com.ecotrace.optimizer.plan.PlanExplanationDtos.PlanExplanation;
import com.ecotrace.optimizer.plan.PlannerDtos.Basis;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccBar;
import com.ecotrace.optimizer.plan.PlannerDtos.MaccStatus;
import com.ecotrace.optimizer.plan.PlannerDtos.Mode;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanItem;
import com.ecotrace.optimizer.plan.PlannerDtos.PlanResponse;
import com.ecotrace.optimizer.plan.PlannerDtos.Status;
import com.ecotrace.optimizer.plan.PlannerDtos.Warning;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

final class PlanExplanationRenderer {
    private static final BigDecimal ONE_MILLION = BigDecimal.valueOf(1_000_000);
    private static final BigDecimal TEN_KG = BigDecimal.TEN;
    private static final BigDecimal SMALL_PERCENT = new BigDecimal("0.005");
    private static final Comparator<PlanItem> BY_REDUCTION =
            Comparator.comparing(PlanItem::annualReductionKg).reversed().thenComparing(PlanItem::code);
    private static final Comparator<MaccBar> BY_ABATEMENT_COST =
            Comparator.comparing(MaccBar::costPerTonneCo2eVnd).thenComparing(MaccBar::code);
    private static final Map<String, Measure> MEASURES = Map.of(
            "BIOMASS_BOILER", Measure.BIOMASS_BOILER,
            "LED_LIGHTING", Measure.LED_LIGHTING,
            "SOLAR_ROOFTOP", Measure.SOLAR_ROOFTOP,
            "VFD_MOTOR", Measure.VFD_MOTOR);

    private PlanExplanationRenderer() {}

    static boolean knows(String code) {
        return MEASURES.containsKey(code);
    }

    static PlanExplanation render(PlanResponse plan, ChoiceResponse choice) {
        return new PlanExplanation(choice.source(), choice.layout(), choice.focus(),
                render(plan, choice, Language.VI), render(plan, choice, Language.EN));
    }

    private static String render(PlanResponse plan, ChoiceResponse choice, Language lang) {
        var paragraphs = new ArrayList<String>(3);
        if (plan.status() == Status.INFEASIBLE) {
            paragraphs.add(infeasible(plan, lang));
        } else if (plan.items().isEmpty()) {
            paragraphs.add(emptyPlan(plan, lang));
        } else {
            paragraphs.add(summary(plan, choice.layout(), lang));
            var highlights = new ArrayList<String>(3);
            if (choice.focus() != Focus.NONE) highlights.add(highlight(plan, choice.focus(), lang));
            highlights.addAll(macc(plan, lang));
            if (!highlights.isEmpty()) paragraphs.add(String.join(" ", highlights));
        }
        var notes = notes(plan, lang);
        if (!notes.isEmpty()) paragraphs.add(String.join(" ", notes));
        return String.join("\n", paragraphs);
    }

    private static String summary(PlanResponse plan, Layout layout, Language lang) {
        var totals = plan.totals();
        String result = lang.text("Vốn đầu tư %s, dự kiến giảm %s%s.",
                        "The investment is %s, with an estimated reduction of %s%s.")
                .formatted(lang.money(totals.investmentVnd()), lang.emissions(totals.annualReductionKg()),
                        percentageSuffix(plan, lang));
        String actions = actions(plan.items(), lang);
        var sentences = new ArrayList<String>();
        sentences.add(objective(plan, lang));
        if (plan.mode() == Mode.MIN_COST && plan.budgetVnd() != null) {
            sentences.add(lang.text("Trần đầu tư là %s.", "The investment cap is %s.")
                    .formatted(lang.money(plan.budgetVnd())));
        }
        if (layout == Layout.ACTIONS_FIRST) {
            sentences.add(actions);
            sentences.add(result);
        } else {
            sentences.add(result);
            sentences.add(actions);
        }
        addTargetSentence(plan, lang, sentences);
        return String.join(" ", sentences);
    }

    private static String objective(PlanResponse plan, Language lang) {
        if (plan.mode() == Mode.MIN_COST) {
            return plan.status() == Status.OPTIMAL
                    ? lang.text("Đây là phương án có vốn đầu tư thấp nhất để đạt mục tiêu trong các giới hạn đã nhập.",
                                "This plan meets the target with the lowest initial investment within the given limits.")
                    : lang.text("Đây là phương án khả thi. Chưa chứng minh được đây là mức đầu tư thấp nhất.",
                                "This plan is feasible. The minimum investment has not been proven.");
        }
        String sentence = plan.status() == Status.OPTIMAL
                ? lang.text("Với ngân sách %s, phương án này giảm phát thải nhiều nhất trong các giới hạn đã nhập.",
                            "With a budget of %s, this plan maximizes emission reductions within the given limits.")
                : lang.text("Phương án này khả thi với ngân sách %s. Chưa chứng minh được đây là mức giảm cao nhất.",
                            "This plan fits the budget of %s. The maximum reduction has not been proven.");
        return sentence.formatted(lang.money(plan.budgetVnd()));
    }

    private static String actions(List<PlanItem> items, Language lang) {
        if (items.stream().anyMatch(item -> !knows(item.code()))) {
            return lang.text("Xem danh sách giải pháp đã chọn trong kết quả mô phỏng.",
                    "See the selected measures in the simulation results.");
        }
        List<String> actions = items.stream().map(item -> MEASURES.get(item.code()).action(item, lang)).toList();
        String list = actions.getLast();
        if (actions.size() > 1) {
            list = String.join(", ", actions.subList(0, actions.size() - 1))
                    + lang.text(" và ", " and ") + list;
        }
        return lang.text("Kế hoạch gồm %s.", "The plan is to %s.").formatted(list);
    }

    private static String percentageSuffix(PlanResponse plan, Language lang) {
        BigDecimal pct = plan.totals().reductionPct();
        if (plan.basis() == Basis.EQUIPMENT_ONLY || plan.baselineKg() == null
                || plan.baselineKg().signum() <= 0 || pct == null) return "";

        int digits = 2;
        if (pct.signum() > 0 && pct.compareTo(SMALL_PERCENT) < 0) {
            return lang.text(", tương đương < 0,01%", ", equivalent to < 0.01%");
        }
        if (Boolean.FALSE.equals(plan.targetMet()) && pct.setScale(2, RoundingMode.HALF_UP)
                .compareTo(plan.targetReductionPct()) == 0) {
            digits = 4;
            if (pct.setScale(4, RoundingMode.HALF_UP).compareTo(plan.targetReductionPct()) == 0) {
                return lang.text(", dưới %s%%", ", below %s%%")
                        .formatted(lang.number(plan.targetReductionPct(), 2));
            }
        }
        return lang.text(", tương đương %s%%", ", equivalent to %s%%").formatted(lang.number(pct, digits));
    }

    private static void addTargetSentence(PlanResponse plan, Language lang, List<String> sentences) {
        if (plan.basis() == Basis.EQUIPMENT_ONLY || plan.targetMet() == null || plan.targetReductionPct() == null) return;
        String str = plan.targetMet()
                ? lang.text("Phương án đạt mục tiêu giảm %s.", "The plan meets the reduction target of %s.")
                : lang.text("Phương án chưa đạt mục tiêu giảm %s.", "The plan falls short of the reduction target of %s.");
        sentences.add(str.formatted(target(plan, lang)));
    }

    private static String target(PlanResponse plan, Language lang) {
        String yearSuffix = plan.targetYear() == null ? ""
                : lang.text(" vào năm ", " by ") + plan.targetYear();
        return lang.number(plan.targetReductionPct(), 2) + "%" + yearSuffix;
    }

    private static String highlight(PlanResponse plan, Focus focus, Language lang) {
        var totals = plan.totals();
        return switch (focus) {
            case MAIN_REDUCTION -> {
                PlanItem main = plan.items().stream().min(BY_REDUCTION).orElseThrow();
                yield lang.text("%s đóng góp %s vào mức giảm dự kiến.",
                                "%s contributes %s to the estimated reduction.")
                        .formatted(MEASURES.get(main.code()).name(lang), lang.emissions(main.annualReductionKg()));
            }
            case PAYBACK -> lang.text("Thời gian hoàn vốn đơn giản của cả kế hoạch là %s năm.",
                            "The simple payback period for the plan is %s " + plural("year", totals.simplePaybackYears()) + ".")
                    .formatted(lang.number(totals.simplePaybackYears(), 2));
            case ROOF_USE -> lang.text("Kế hoạch sử dụng %s m² trong %s m² mái khả dụng.",
                            "The plan uses %s m² of the available %s m² of roof space.")
                    .formatted(lang.number(totals.roofUsedM2(), 2), lang.number(plan.roofAreaM2(), 2));
            case UNSPENT -> lang.text("Ngân sách còn dư %s.", "The remaining budget is %s.")
                    .formatted(lang.money(totals.unspentVnd()));
            case NONE -> "";
        };
    }

    private static List<String> macc(PlanResponse plan, Language lang) {
        var curve = plan.macc();
        if (curve == null || curve.status() != MaccStatus.READY || curve.bars() == null
                || curve.bars().isEmpty() || curve.bars().size() != plan.items().size()) return List.of();
        var codes = plan.items().stream().map(PlanItem::code).collect(Collectors.toSet());
        if (!codes.stream().allMatch(PlanExplanationRenderer::knows)) return List.of();
        MaccBar previous = null;
        for (MaccBar bar : curve.bars()) {
            if (bar == null || !codes.remove(bar.code()) || bar.costPerTonneCo2eVnd() == null
                    || bar.costPerTonneCo2eVnd().stripTrailingZeros().scale() > 0
                    || previous != null && BY_ABATEMENT_COST.compare(previous, bar) > 0) return List.of();
            previous = bar;
        }

        MaccBar least = curve.bars().getFirst();
        BigDecimal cost = least.costPerTonneCo2eVnd();
        String number = lang.number(cost, 0);
        String amount = curve.bars().size() == 1
                ? lang.text("Chi phí giảm phát thải của giải pháp này là %s đồng/tấn CO₂e.",
                            "The abatement cost of this measure is VND %s/t CO₂e.").formatted(number)
                : lang.text("Chi phí giảm phát thải thấp nhất trong các giải pháp đã chọn là %s đồng/tấn CO₂e (%s).",
                            "The lowest abatement cost among the selected measures is VND %s/t CO₂e (%s).")
                        .formatted(number, MEASURES.get(least.code()).name(lang));
        String meaning = switch (cost.signum()) {
            case -1 -> lang.text("Chi phí âm vì tiền tiết kiệm mỗi năm lớn hơn vốn đầu tư phân bổ cho một năm.",
                    "The cost is negative because annual savings exceed the investment allocated to one year.");
            case 1 -> lang.text("Vốn đầu tư phân bổ mỗi năm lớn hơn tiền tiết kiệm hằng năm.",
                    "Annualized investment exceeds annual savings.");
            default -> lang.text("Chi phí mỗi tấn sau khi làm tròn là 0 đồng.",
                    "The rounded cost per tonne is VND 0.");
        };
        return List.of(amount, meaning);
    }

    private static List<String> notes(PlanResponse plan, Language lang) {
        var sentences = new ArrayList<String>();
        var warnings = new HashSet<>(plan.warnings().stream().map(Warning::code).toList());
        if (plan.assumption() || warnings.contains("ASSUMED_DATA") || plan.items().stream().anyMatch(PlanItem::assumption)) {
            sentences.add(lang.text("Kế hoạch dùng số liệu giả định. Hãy kiểm tra báo giá trước khi quyết định.",
                    "This plan uses assumed data. Check supplier quotes before deciding."));
        }
        if (plan.basis() == Basis.PROJECT_MONTHS) {
            int months = plan.projectedFromMonths();
            sentences.add(lang.text("Ước tính năm được quy đổi từ %s tháng, chưa xét mùa vụ.",
                    "Annual estimates use %s " + plural("month", BigDecimal.valueOf(months))
                            + " of data and exclude seasonality.").formatted(months));
        }
        if (plan.basis() == Basis.EQUIPMENT_ONLY) {
            sentences.add(lang.text("Kết quả chỉ xét thiết bị, chưa đối chiếu với mức tiêu thụ thực tế.",
                    "This equipment-only estimate has not been checked against actual consumption."));
        }
        if (warnings.contains("ABOVE_SAVED_BUDGET")) {
            sentences.add(lang.text("Ngân sách thử cao hơn ngân sách đã lưu.", "The trial budget exceeds the saved budget."));
        }
        if (warnings.contains("ROOF_CAPPED")) {
            sentences.add(lang.text("Diện tích mái được giới hạn theo cấu hình đã lưu.", "The saved roof limit applies."));
        }
        if (warnings.contains("ROOF_UNKNOWN")) {
            sentences.add(lang.text("Cần diện tích mái để xét điện mặt trời.", "A roof area is needed to assess rooftop solar."));
        }
        if (warnings.contains("UNSUPPORTED_OPTION") || warnings.contains("ZERO_REDUCTION")) {
            sentences.add(lang.text("Một số giải pháp không được xét. Xem cảnh báo của bộ giải.",
                    "Some measures were excluded. See the solver warnings."));
        }
        return sentences;
    }

    private static String infeasible(PlanResponse plan, Language lang) {
        String sentence = lang.text("Không có phương án đạt mục tiêu giảm %s trong các giới hạn đã nhập.",
                "No plan meets the reduction target of %s within the given limits.")
                .formatted(target(plan, lang));
        String next = plan.budgetVnd() == null
                ? lang.text("Hãy xem lại mục tiêu hoặc giới hạn thiết bị.", "Review the target or the equipment limits.")
                : lang.text("Hãy xem lại trần đầu tư %s, mục tiêu hoặc giới hạn thiết bị.",
                            "Review the investment cap of %s, the target or the equipment limits.")
                        .formatted(lang.money(plan.budgetVnd()));
        return sentence + " " + next;
    }

    private static String emptyPlan(PlanResponse plan, Language lang) {
        var sentences = new ArrayList<String>();
        sentences.add(lang.text(
                "Chưa chọn được giải pháp trong các giới hạn hiện tại. Hãy kiểm tra ngân sách và thiết bị có thể nâng cấp.",
                "No measures were selected within the current limits. Check the budget and the equipment available for upgrades."));
        if (plan.status() == Status.FEASIBLE) {
            sentences.add(lang.text("Chưa chứng minh được tính tối ưu.", "Optimality has not been proven."));
        }
        addTargetSentence(plan, lang, sentences);
        return String.join(" ", sentences);
    }

    private static String plural(String singular, BigDecimal count) {
        return count.compareTo(BigDecimal.ONE) == 0 ? singular : singular + "s";
    }

    private enum Measure {
        BIOMASS_BOILER("Lò hơi sinh khối", "Biomass boiler"),
        LED_LIGHTING("Đèn LED", "LED lighting"),
        SOLAR_ROOFTOP("Điện mặt trời áp mái", "Rooftop solar"),
        VFD_MOTOR("Biến tần", "Variable frequency drives");

        private final String vi;
        private final String en;

        Measure(String vi, String en) {
            this.vi = vi;
            this.en = en;
        }

        String name(Language lang) {
            return lang.text(vi, en);
        }

        String action(PlanItem item, Language lang) {
            String units = lang.number(item.units(), 1);
            return switch (this) {
                case BIOMASS_BOILER -> lang.text("chuyển lò dầu sang sinh khối với công suất %s tấn hơi/giờ",
                        "convert an oil boiler to biomass at %s t/h of steam").formatted(units);
                case LED_LIGHTING -> lang.text("thay %s bộ đèn bằng đèn LED",
                        "replace %s light " + plural("fixture", item.units()) + " with LEDs").formatted(units);
                case SOLAR_ROOFTOP -> lang.text("lắp %s kWp điện mặt trời áp mái",
                        "install %s kWp of rooftop solar").formatted(units);
                case VFD_MOTOR -> {
                    BigDecimal lots = BigDecimal.valueOf(item.lots());
                    yield lang.text("lắp biến tần cho %s động cơ có tổng công suất %s kW",
                            "install variable frequency drives for %s " + plural("motor", lots) + " totalling %s kW")
                            .formatted(lang.number(lots, 0), units);
                }
            };
        }
    }

    private enum Language {
        VI(Locale.forLanguageTag("vi-VN")), EN(Locale.US);

        private final Locale locale;

        Language(Locale locale) {
            this.locale = locale;
        }

        String text(String vi, String en) {
            return this == VI ? vi : en;
        }

        String number(BigDecimal amount, int digits) {
            var symbols = DecimalFormatSymbols.getInstance(locale);
            symbols.setMinusSign('−');
            var format = new DecimalFormat("#,##0", symbols);
            format.setRoundingMode(RoundingMode.HALF_UP);
            format.setMaximumFractionDigits(digits);
            return format.format(amount);
        }

        String money(BigDecimal amount) {
            if (amount.signum() != 0 && amount.remainder(ONE_MILLION).signum() == 0) {
                return text("%s triệu đồng", "VND %s million").formatted(number(amount.movePointLeft(6), 0));
            }
            return text("%s đồng", "VND %s").formatted(number(amount, 3));
        }

        String emissions(BigDecimal kg) {
            if (kg.signum() > 0 && kg.compareTo(TEN_KG) < 0) {
                return text("%s kg CO₂e/năm", "%s kg CO₂e/year").formatted(number(kg, 6));
            }
            return text("%s tấn CO₂e/năm", "%s t CO₂e/year").formatted(number(kg.movePointLeft(3), 2));
        }
    }
}
