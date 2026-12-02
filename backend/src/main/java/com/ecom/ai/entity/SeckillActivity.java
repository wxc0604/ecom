package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 秒杀活动：一个 SKU 一场活动。 */
@Data
@TableName("seckill_activity")
public class SeckillActivity {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long shopId;
    private Long productId;
    private Long skuId;
    private String title;

    /** 秒杀价 */
    private BigDecimal seckillPrice;

    /** 活动总库存（应 <= SKU 库存） */
    private Integer totalStock;

    private LocalDateTime startAt;
    private LocalDateTime endAt;

    /** ACTIVE / OFFLINE */
    private String status;

    private LocalDateTime createdAt;
}
