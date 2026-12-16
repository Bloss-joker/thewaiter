package community.guild;

import com.fasterxml.jackson.annotation.JsonInclude;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.Set;

import static org.springframework.http.HttpStatus.BAD_REQUEST;

final class Board {
    private Board() {}

    private static final Set<String> CATEGORIES = Set.of("游戏", "动漫", "影视", "小说", "原创", "其他");

    record Profile(String nickname, Integer avatar) {
        Profile checked() {
            return new Profile(text(nickname, 20, "昵称"), index(avatar, 7, "头像"));
        }
    }

    record Draft(String title, String world, String category, String location, String amount,
                 String currency, String period, String description, Integer icon, String contact,
                 String experience, String education, String duties, String requirements, String bonus) {
        Draft(String title, String world, String category, String location, String amount,
              String currency, String period, String description, Integer icon) {
            this(title, world, category, location, amount, currency, period, description, icon,
                    null, null, null, null, null, null);
        }

        Draft checked() {
            if (category == null || !CATEGORIES.contains(category)) {
                throw new ResponseStatusException(BAD_REQUEST, "请选择世界分类");
            }
            return new Draft(text(title, 60, "岗位名称"), text(world, 48, "世界观"), category,
                    text(location, 80, "工作地点"), text(amount, 24, "薪酬"),
                    text(currency, 24, "货币"), text(period, 16, "结算周期"),
                    text(description, 4000, "岗位描述"), index(icon, 11, "岗位图标"),
                    optional(contact, 30, "联系人"), optional(experience, 40, "经验"),
                    optional(education, 40, "学历"), optional(duties, 2000, "岗位职责"),
                    optional(requirements, 2000, "任职要求"), optional(bonus, 1000, "加分项"));
        }
    }

    record Reply(String body) {
        String checked() {
            return text(body, 1000, "回复");
        }
    }

    record Toggle(Boolean active) {
        boolean checked() {
            if (active == null) throw new ResponseStatusException(BAD_REQUEST, "请选择操作状态");
            return active;
        }
    }

    record Comment(long id, String body, String author, int avatar, Instant createdAt, boolean mine) {}

    @JsonInclude(JsonInclude.Include.NON_NULL)
    record Job(long id, String title, String world, String category, String location, String amount,
               String currency, String period, String description, int icon, String author, int avatar,
               Instant createdAt, long likes, long commentCount, boolean liked, boolean saved,
               boolean mine, List<Comment> comments, String contact, String experience,
               String education, String duties, String requirements, String bonus) {}

    // Older clients omit the extra fields. Explicit empty strings reset them.
    private static String optional(String value, int limit, String label) {
        if (value == null) return null;
        String stripped = value.strip();
        if (stripped.length() > limit) {
            throw new ResponseStatusException(BAD_REQUEST, label + "最多填写 " + limit + " 个字符");
        }
        return stripped;
    }

    private static String text(String value, int limit, String label) {
        String stripped = value == null ? "" : value.strip();
        if (stripped.isEmpty() || stripped.length() > limit) {
            throw new ResponseStatusException(BAD_REQUEST, label + "需填写 1 至 " + limit + " 个字符");
        }
        return stripped;
    }

    private static int index(Integer value, int max, String label) {
        if (value == null || value < 0 || value > max) {
            throw new ResponseStatusException(BAD_REQUEST, "请选择有效的" + label);
        }
        return value;
    }
}
