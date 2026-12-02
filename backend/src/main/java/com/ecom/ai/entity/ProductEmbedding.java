package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 商品的向量索引：一个上架商品一条记录。
 * 商品文案改动后靠 contentHash 判断是否需要重新向量化。
 */
@Data
@TableName("product_embedding")
public class ProductEmbedding {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long productId;

    /** 商品文本的 MD5 */
    private String contentHash;

    /** 1024 维向量的 JSON 字符串，如 [0.012,-0.03,...] */
    private String embedding;

    private LocalDateTime updatedAt;
}
