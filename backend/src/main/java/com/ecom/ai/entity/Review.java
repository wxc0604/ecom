package com.ecom.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

@Data
@TableName("review")
public class Review {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long orderId;
    private String orderNo;
    private Long userId;
    private String userNickname;
    private Long productId;
    private Long skuId;
    private String spec;
    /** 1-5 星 */
    private Integer score;
    private String content;
    /** 图片 URL，逗号分隔 */
    private String images;
    private String merchantReply;
    private LocalDateTime repliedAt;
    private LocalDateTime createdAt;
}
