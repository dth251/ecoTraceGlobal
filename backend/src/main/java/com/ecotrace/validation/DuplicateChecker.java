package com.ecotrace.validation;

import com.ecotrace.activity.domain.ActivityData;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Kiểm tra trùng kỳ / trùng chứng từ (mục 7.4). Hai hoạt động bị coi là trùng khi cùng hạng mục, loại, ngày
 * và số lượng — thường do nhập một chứng từ hai lần. Dùng chung cho kiểm tra đối chiếu (B6) và xét cấp hộ chiếu.
 */
@Component
public class DuplicateChecker {

    /** Các nhóm hoạt động trùng nhau (mỗi nhóm có từ 2 hoạt động), giữ thứ tự xuất hiện. */
    public static List<List<ActivityData>> duplicateGroups(List<ActivityData> activities) {
        Map<String, List<ActivityData>> byKey = new LinkedHashMap<>();
        for (ActivityData a : activities) {
            byKey.computeIfAbsent(key(a), k -> new ArrayList<>()).add(a);
        }
        return byKey.values().stream().filter(g -> g.size() > 1).toList();
    }

    /** Số hoạt động thừa (nhóm 3 hoạt động trùng nhau tính là 2 hoạt động thừa). */
    public static int duplicateCount(List<ActivityData> activities) {
        return duplicateGroups(activities).stream().mapToInt(g -> g.size() - 1).sum();
    }

    static String key(ActivityData a) {
        return a.getCategory() + "|" + a.getSubCategory() + "|" + a.getActivityDate() + "|"
                + a.getQuantity().stripTrailingZeros().toPlainString();
    }
}
