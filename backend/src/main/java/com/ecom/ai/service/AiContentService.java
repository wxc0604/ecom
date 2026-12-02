package com.ecom.ai.service;

import com.ecom.ai.config.AiProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 商家端 AI 助手：生成商品文案、生成商品主图。
 *
 * 出图用的是硅基流动的 Qwen-Image。它返回的是 24 小时有效的临时链接，
 * 所以这里会把图片下载到本地 uploads 目录，再对外暴露 /uploads/xxx.png，
 * 否则商品图第二天就全挂了。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiContentService {

    private final ChatModel chatModel;
    private final AiProperties props;
    private final ObjectMapper objectMapper;

    @Value("${app.upload-dir:uploads}")
    private String uploadDir;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    private static final String DESC_SYSTEM = """
            你是电商平台的资深商品运营，擅长写让人一眼看懂的详情页文案。

            要求：
            1. 严格输出四段，每段以【标题】开头，标题依次为：产品亮点、核心参数、适用场景、包装与售后。
            2. 每段 2-4 句，总字数 200-320 字。
            3. 参数要具体（数字、材质、尺寸、续航等），不确定的参数用「约」或省略，绝不允许编造夸大。
            4. 语言亲切专业，面向普通消费者，不要出现「赋能」「打造」这类空话。
            5. 只输出正文，不要 Markdown、不要解释、不要前后缀。
            """;

    private static final String DRAFT_SYSTEM = """
            你是电商平台资深商品运营。商家只提供商品名称、品牌、库存数量，
            你要补全上架所需的其他信息，只输出一个 JSON 对象，不要任何解释或 Markdown。

            JSON 字段：
            - category：必须从 [数码, 家居, 厨房, 鞋靴, 箱包, 服饰, 食品, 美妆, 其他] 中选一个
            - price：合理市场售价（数字，人民币元，不带单位）
            - spec：主要规格名，如「标准款」「500ml」「曜石黑」「42 码」
            - sellingPoints：3-4 个卖点，用英文逗号分隔，每个不超过 8 字
            - description：商品详情，严格四段，每段以【标题】开头，
              标题依次为 产品亮点、核心参数、适用场景、包装与售后，
              总字数 200-320 字，参数要具体，不确定的用「约」，禁止编造夸大

            示例：
            {"category":"数码","price":399,"spec":"标准款","sellingPoints":"主动降噪,36小时续航,双设备连接","description":"【产品亮点】…"}
            """;

    /**
     * 根据名称 + 品牌 + 库存，生成完整商品草稿。
     * 返回 category / price / spec / sellingPoints / description。
     */
    public Map<String, Object> generateProductDraft(String name, String brand, Integer stock) {
        String user = String.format(
                "商品名称：%s\n品牌：%s\n库存数量：%s 件",
                safe(name), safe(brand), stock == null ? "不限" : stock);

        String raw = chatModel.chat(List.of(
                SystemMessage.from(DRAFT_SYSTEM),
                UserMessage.from(user)
        )).aiMessage().text();

        try {
            String json = extractJson(raw);
            JsonNode node = objectMapper.readTree(json);

            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("category", node.path("category").asText("其他"));
            result.put("price", node.path("price").asDouble(99));
            result.put("spec", node.path("spec").asText("标准款"));
            result.put("sellingPoints", node.path("sellingPoints").asText(""));
            result.put("description", node.path("description").asText(""));
            log.info("AI 生成商品草稿: {}（{} 元）", name, result.get("price"));
            return result;
        } catch (Exception e) {
            log.error("解析商品草稿失败: {}", raw);
            throw new IllegalStateException("AI 返回格式异常，请重试");
        }
    }

    /** 从可能带 Markdown 包裹的文本里截出 JSON */
    private String extractJson(String text) {
        int start = text.indexOf('{');
        int end = text.lastIndexOf('}');
        if (start < 0 || end <= start) {
            throw new IllegalArgumentException("未找到 JSON");
        }
        return text.substring(start, end + 1);
    }

    private static final String AUDIT_SYSTEM = """
            你是电商平台的商品审核员，判断商品能否直接上架。

            只检查三点：
            1. 是否属于违禁商品（涉黄赌毒、枪支管制、假冒品牌、医疗夸大疗效）
            2. 基本信息是否齐全（名称、类目、价格合理、有商品描述）
            3. 是否有明显虚假宣传（绝对化用语、无依据的功效承诺）

            只输出 JSON，不要解释：
            {"pass": true, "reason": "一句话说明"}
            """;

    /** 轻量 AI 审核：返回 pass + 一句话理由 */
    public Map<String, Object> auditProduct(String name, String category, String brand,
                                            Object price, String description) {
        String user = String.format("""
                商品名称：%s
                类目：%s
                品牌：%s
                价格：%s
                描述：%s
                """,
                safe(name), safe(category), safe(brand), price,
                description == null || description.isBlank() ? "（无描述）" : description);

        String raw = chatModel.chat(List.of(
                SystemMessage.from(AUDIT_SYSTEM),
                UserMessage.from(user)
        )).aiMessage().text();

        try {
            JsonNode node = objectMapper.readTree(extractJson(raw));
            Map<String, Object> result = new java.util.LinkedHashMap<>();
            result.put("pass", node.path("pass").asBoolean(true));
            result.put("reason", node.path("reason").asText("符合上架要求"));
            log.info("AI 审核「{}」：pass={}", name, result.get("pass"));
            return result;
        } catch (Exception e) {
            log.error("解析审核结果失败: {}", raw);
            throw new IllegalStateException("AI 审核返回格式异常，请重试");
        }
    }

    /** 生成商品介绍 */
    public String generateDescription(String name, String category, String brand,
                                      String sellingPoints, String extra) {
        String user = String.format("""
                请为以下商品写详情页介绍：
                商品名称：%s
                类目：%s
                品牌：%s
                卖点：%s
                补充信息：%s
                """,
                safe(name), safe(category), safe(brand), safe(sellingPoints), safe(extra));

        String text = chatModel.chat(List.of(
                SystemMessage.from(DESC_SYSTEM),
                UserMessage.from(user)
        )).aiMessage().text();

        log.info("AI 生成商品介绍: {}（{} 字）", name, text.length());
        return text.trim();
    }

    /**
     * 生成商品主图，返回本地可访问路径 /uploads/xxx.png
     */
    public String generateImage(String prompt) {
        try {
            AiProperties.Image cfg = props.getImage();
            String apiKey = cfg.getApiKey() == null || cfg.getApiKey().isBlank()
                    ? props.getEmbedding().getApiKey()
                    : cfg.getApiKey();

            // 随机种子：同提示词多次生成也会有差异，避免"每次都是同一张图"
            long seed = java.util.concurrent.ThreadLocalRandom.current().nextLong(1, 2_000_000_000L);

            Map<String, Object> body = Map.of(
                    "model", cfg.getModel(),
                    "prompt", prompt,
                    "image_size", "1024x1024",
                    "batch_size", 1,
                    "num_inference_steps", 28,
                    "guidance_scale", 7.5,
                    "seed", seed
            );

            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create(cfg.getBaseUrl() + "/images/generations"))
                    .timeout(Duration.ofSeconds(180))
                    .header("Authorization", "Bearer " + apiKey)
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(
                            objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) {
                JsonNode err = objectMapper.readTree(res.body());
                if (err.path("code").asInt() == 30001) {
                    throw new IllegalStateException(
                            "图片生成失败：硅基流动账户余额不足，请充值后重试，或手动填写商品图地址");
                }
                throw new IllegalStateException("图片生成失败：" + res.body());
            }

            JsonNode node = objectMapper.readTree(res.body());
            String remoteUrl = node.path("images").path(0).path("url").asText(null);
            if (remoteUrl == null || remoteUrl.isBlank()) {
                throw new IllegalStateException("出图失败：未返回图片地址");
            }

            // 下载到本地，避免临时链接过期
            HttpRequest download = HttpRequest.newBuilder()
                    .uri(URI.create(remoteUrl))
                    .timeout(Duration.ofSeconds(60))
                    .GET()
                    .build();
            HttpResponse<byte[]> img = http.send(download, HttpResponse.BodyHandlers.ofByteArray());

            Path dir = Paths.get(uploadDir);
            Files.createDirectories(dir);
            String fileName = "ai-" + UUID.randomUUID().toString().substring(0, 8) + ".png";
            Files.write(dir.resolve(fileName), img.body());

            log.info("AI 生成商品图完成: {}（{} KB）", fileName, img.body().length / 1024);
            return "/uploads/" + fileName;

        } catch (Exception e) {
            log.error("生成商品图失败", e);
            throw new IllegalStateException("图片生成失败：" + e.getMessage());
        }
    }

    private String safe(String s) {
        return s == null || s.isBlank() ? "（未提供）" : s;
    }
}
