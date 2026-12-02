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

    /** 所属店铺（单店铺订单） */
    private Long shopId;

    /** 收货信息快照，不随地址簿变化 */
    private String receiver;
    private String receiverPhone;
    private String address;

    /** DRAFT / PENDING(待支付) / PAID / SHIPPED / DELIVERED / REFUNDING / CLOSED */
    private String status;
    /** 优惠券抵扣金额 */
    private BigDecimal discountAmount;
    /** 使用的积分数 */
    private Integer pointsUsed;
    /** 积分抵扣金额 */
    private BigDecimal pointsDiscount;
    /** WECHAT / ALIPAY / BALANCE */
    private String payChannel;
    /** 买家留言 */
    private String remark;

    /** 发票：NONE / PERSONAL / COMPANY */
    private String invoiceType;
    private String invoiceTitle;
    private String invoiceTaxNo;
    private BigDecimal totalAmount;
    private LocalDateTime createdAt;
    private LocalDateTime payAt;
    private LocalDateTime shipAt;
    private LocalDateTime finishAt;
}
