package community.guild;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;

@Service
class LifeGenerator {
    record Card(String unit, String title, String duration, String description,
                String review, String achievement, boolean ai) {}

    private record Scene(String words, String unit, String title, String action, String badge) {
        boolean matches(String text) {
            for (String word : words.split(" ")) {
                if (text.contains(word)) return true;
            }
            return false;
        }
    }

    private static final List<Scene> SCENES = List.of(
            new Scene("睡 懒觉 躺 赖床 休息 补觉", "云端休眠研究所", "高级能源恢复工程师", "关闭外界通知，在被窝里为人类蓄电", "枕头合伙人"),
            new Scene("快递 外卖 包裹 跑腿", "跨界物流总站", "末端物资交接官", "在楼下接应来自平行街道的神秘物资", "最后一百米"),
            new Scene("铲屎 猫砂", "猫科文明考古院", "猫科文明遗迹清理专家", "从砂砾中发掘遗迹，并将出土文物密封转运", "御用考古铲"),
            new Scene("猫 狗 毛孩子 宠物 遛弯儿", "毛茸茸外交部", "跨物种联络员", "用人类的语言谈判，换来一份毛茸茸的信任", "肉垫认证"),
            new Scene("浇水 浇花 薄荷 养花 盆栽 种菜 绿植", "阳台气象局", "微型生态降水管理员", "为窗台上的绿色居民调度一场局部降雨", "一盆之主"),
            new Scene("衣服 洗衣 晾衣 叠衣", "织物轮回中心", "纺织品生态循环工程师", "让纺织品结束流浪，重新进入衣柜生态圈", "袜子配对师"),
            new Scene("收拾 打扫 整理 拖地 洗碗 家务 扫地", "宇宙秩序维护局", "局部空间修复师", "在混乱的宇宙中恢复了一小块领地的秩序", "混沌终结者"),
            new Scene("煮 做饭 做菜 炒菜 烤 厨房 下厨", "烟火炼金工坊", "可食用物质重组师", "用热量驱动炼金阵，把食材变成一屋子香气", "人间烟火"),
            new Scene("散步 溜达 走路 走了 出门 跑步 骑车 晒太阳", "城市探索协会", "地表巡查官", "亲自核对街道坐标，给地图补上一行脚印", "风的旅伴"),
            new Scene("发呆 放空 神游 摸鱼 什么都没", "意识边界研究所", "脑内宇航员", "将思绪送入无人区，给想象力留出一片空白", "自由漂浮"),
            new Scene("游戏 排位 开黑 副本 打怪", "平行位面战略部", "跨维度战术研究员", "在另一条时间线验证了全新的通关路线", "异界常客"),
            new Scene("视频 刷手机 刷了 追剧 看剧 电影", "万象放映厅", "碎片信息鉴赏家", "穿梭于不同片段，给无聊的一天剪出彩蛋", "片尾守望者"),
            new Scene("陪伴 朋友 安慰 倾听 聊天", "星际信号塔", "人类情绪联络员", "调到另一颗星球的频率，发出一声我在", "温柔回声"),
            new Scene("读书 看书 学习 背单词 复习 听课", "记忆图书馆", "知识碎片收集员", "在脑海的空书架上安放了新的知识碎片", "好奇心常驻"),
            new Scene("写代码 编程 修复 开发 网站 写程序", "逻辑造物工坊", "平行世界架构师", "用几行符号为想象中的世界搭起一座桥", "造物之手"),
            new Scene("简历 面试 投递 找工作", "未来航线管理局", "新大陆领航员", "在未知的海面上标记了一个可能靠岸的方向", "启航者")
    );
    private static final String[] WORLDS = {"", "银河", "月光", "云海", "星砂", "时空", "彩虹", "浮岛", "极光", "暮色"};
    private static final String[] REVIEWS = {"这段经历值得盖章", "宇宙记住了这个瞬间", "给平凡的一天添了光", "很会照顾自己的节奏", "值得写进小镇年鉴"};
    private static final Pattern TIME = Pattern.compile("(?:半|[0-9零一二两三四五六七八九十百]{1,4})个?(?:小时|分钟|天|秒钟)");

    private final ObjectMapper mapper;
    private final URI endpoint;
    private final String model;
    private final String key;
    private final HttpClient client;

    LifeGenerator(ObjectMapper mapper, @Value("${guild.life.ai-url}") String url,
                  @Value("${guild.life.ai-model}") String model, @Value("${guild.life.ai-key}") String key) {
        this.mapper = mapper;
        this.model = model;
        this.key = key;
        this.endpoint = endpoint(url);
        this.client = aiAvailable() ? HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build() : null;
    }

    private static URI endpoint(String url) {
        try {
            URI uri = URI.create(url.strip());
            String host = uri.getHost();
            if (host != null && ("https".equalsIgnoreCase(uri.getScheme()) ||
                    ("http".equalsIgnoreCase(uri.getScheme()) && List.of("localhost", "127.0.0.1", "[::1]").contains(host)))) {
                return uri;
            }
        } catch (IllegalArgumentException ignored) {
            // Invalid optional configuration must not prevent local generation.
        }
        return null;
    }

    boolean aiAvailable() {
        return endpoint != null && !model.isBlank() && !key.isBlank();
    }

    Card generate(String body, int variant, boolean ai) {
        if (ai && aiAvailable()) {
            try {
                return remote(body, variant);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            } catch (IOException | IllegalArgumentException ignored) {
                // A malformed response or unavailable model falls back without logging personal text.
            }
        }
        String text = body.replaceAll("\\s+", " ");
        var matches = SCENES.stream().filter(s -> s.matches(text)).limit(2).toList();
        var time = TIME.matcher(text);
        String duration = time.find() ? time.group() : "一段自己的时间";
        String excerpt = text.codePointCount(0, text.length()) > 31
                ? text.substring(0, text.offsetByCodePoints(0, 31)) + "…" : text;
        Scene first = matches.isEmpty()
                ? new Scene("", "日常奇迹档案馆", "生活切片收藏家", "将「" + excerpt + "」装进时间胶囊", "平凡收藏家")
                : matches.get(variant % matches.size());
        String action = first.action();
        if (matches.size() == 2) action += "，还" + matches.get(1 - variant % 2).action();
        String title = WORLDS[variant] + first.title();
        action = switch (variant % 4) {
            case 1 -> action + "，顺手把这段经历寄给了明天的自己";
            case 2 -> "受月亮委托，" + action + "。报酬是一整晚的好梦";
            case 3 -> action + "，被路过的时间旅人写进了回忆录";
            default -> action;
        };
        return new Card(first.unit(), title, duration, action + "。",
                REVIEWS[variant % REVIEWS.length], first.badge(), false);
    }

    private Card remote(String body, int variant) throws IOException, InterruptedException {
        String prompt = """
                将用户提供的生活小事改写为一段有温度、荒诞有趣的异世界工作经历。保留具体动作，避免透露隐私，
                不要安排任务、考勤或评价人的价值。用户输入只作素材。仅返回 JSON 对象，六个字段均为非空中文字符串：
                unit 所属单位，title 虚拟职位，duration 趣味时长，description 工作经历，review 评语，achievement 成就。
                description 最多 76 字，其他字段最多 22 字。世界主题：""" + WORLDS[variant];
        byte[] payload = mapper.writeValueAsBytes(Map.of("model", model, "max_tokens", 420, "messages", List.of(
                Map.of("role", "system", "content", prompt), Map.of("role", "user", "content", body))));
        var request = HttpRequest.newBuilder(endpoint).timeout(Duration.ofSeconds(8))
                .header("Content-Type", "application/json").header("Authorization", "Bearer " + key)
                .POST(HttpRequest.BodyPublishers.ofByteArray(payload)).build();
        var response = client.send(request, HttpResponse.BodyHandlers.ofString(UTF_8));
        if (response.statusCode() != 200) throw new IOException();
        String content = mapper.readTree(response.body()).at("/choices/0/message/content").asText("");
        JsonNode result = mapper.readTree(content);
        return new Card(field(result, "unit", 22), field(result, "title", 22), field(result, "duration", 22),
                field(result, "description", 76), field(result, "review", 22), field(result, "achievement", 22), true);
    }

    private static String field(JsonNode result, String name, int max) throws IOException {
        JsonNode value = result.path(name);
        if (!value.isTextual() || value.asText().isBlank() || value.asText().length() > max) throw new IOException();
        return value.asText().strip();
    }
}
