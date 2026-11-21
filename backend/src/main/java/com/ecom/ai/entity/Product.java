package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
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
    private LocalDateTime createdAt;
}
