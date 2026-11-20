package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("orders")
public class Order {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String orderNo;
    private Long userId;
    /** 会话ID，用于定位 AI 生成的待确认订单 */
    private String sessionId;
    /** DRAFT(待确认) / PAID / SHIPPED / DELIVERED / REFUNDING / CLOSED */
    private String status;
    private BigDecimal totalAmount;
    private LocalDateTime createdAt;
}
