package com.ecom.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 对应 application.yml 里的 ai.* 配置。
 * 这样换模型/换厂商只改配置，不用改代码。
 */
@Data
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    private Chat chat = new Chat();
    private Embedding embedding = new Embedding();
    private Image image = new Image();
    private Rag rag = new Rag();
    private Cost cost = new Cost();

    @Data
    public static class Chat {
        /** OpenAI 兼容地址，必须带 /v1 */
        private String baseUrl;
        private String apiKey;
        private String model;
        private double temperature = 0.7;
    }

    @Data
    public static class Embedding {
        private String baseUrl;
        private String apiKey;
        private String model;
    }

    @Data
    public static class Cost {
        /** 每百万 input token 的价格（元），按你的实际套餐改 */
        private double inputPerMillion = 2.0;
        /** 每百万 output token 的价格（元） */
        private double outputPerMillion = 8.0;
    }

    /** 出图模型（复用 embedding 的硅基流动 key） */
    @Data
    public static class Image {
        private String baseUrl = "https://api.siliconflow.cn/v1";
        private String model = "Qwen/Qwen-Image";
        /** 留空则复用 embedding 的 key */
        private String apiKey;
    }

    @Data
    public static class Rag {
        /** 每次检索取多少块 */
        private int topK = 4;
        /** 相似度低于此值直接兜底转人工，不调用模型 */
        private double minScore = 0.55;
    }
}
