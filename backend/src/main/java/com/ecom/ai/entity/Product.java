package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("product")
public class Product {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 所属店铺 */
    private Long shopId;

    private String name;
    private String category;
    private String brand;
    private String description;
    private String sellingPoints;
    private BigDecimal price;
    private String coverUrl;
    private Integer status;

    /** PENDING / APPROVED / REJECTED */
    private String auditStatus;
    private String auditRemark;

    private LocalDateTime createdAt;

    // ===== 非数据库字段，列表接口计算后返回 =====

    /** 评价数 */
    @TableField(exist = false)
    private Integer reviewCount;

    /** 平均分，如 4.8 */
    @TableField(exist = false)
    private Double avgScore;

    /** 好评率（4-5 星占比，百分比整数） */
    @TableField(exist = false)
    private Integer goodRate;

    /** 累计销量（已付款订单的商品件数） */
    @TableField(exist = false)
    private Integer soldCount;

    /** 语义匹配度（百分比整数），只有语义搜索接口会返回 */
    @TableField(exist = false)
    private Integer matchScore;

    /** 推荐理由，只有推荐接口会返回 */
    @TableField(exist = false)
    private String recommendReason;
}
